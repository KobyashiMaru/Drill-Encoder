#!/usr/bin/env python3
"""Turn PipelineProfiler logcat captures into tables.

    python3 scripts/profile_summary.py <logcat file> [<logcat file> ...]

A capture is split into runs: a new process, a change of mode, or a pause of more than 5 s starts a
new run. Each number is the average of one profiler window (60 frames). The "cold" column covers the
windows of the first 30 s of a run, before the phone throttles. See docs/profiling.md.
"""

import re
import sys
from datetime import datetime
from statistics import median

LINE = re.compile(r"^(\d\d-\d\d \d\d:\d\d:\d\d\.\d+)\s+(\d+)\s+\d+ \w (\w+)\s*: (.*)")
HEADER = re.compile(r"Pipeline Stats \((\d+) frames in ([\d.]+)s, GL_fps=[\d.]+, IPS=([\d.]+)")
STAGE = re.compile(r"\s*(\w+)\s+\[[\w ]+\] avg=\s*(\d+)ms max=\s*(\d+)ms")
HARDWARE = re.compile(r"(\S+ runs on the \w+)|(Initialized using \w+)|(Falling back to CPU)")  # the last two: before IPS plan v3
COLD_SECONDS = 30
PAUSE_SECONDS = 5


def read_windows(path):
    windows, hardware = [], {}  # hardware: for each process, what ran its models. Pure-Vision mode has three
    loading = set()  # processes that logged a model since their last window
    with open(path, encoding="utf-8", errors="replace") as lines:
        for line in lines:
            match = LINE.match(line)
            if not match:
                continue
            stamp, pid, tag, text = match.groups()
            if tag in ("ModelRunner", "YoloDetector") and (found := HARDWARE.search(text)):  # YoloDetector: before v0.3.0
                hardware[pid] = f"{hardware[pid]}, {found[0]}" if pid in loading else found[0]
                loading.add(pid)
            if tag != "PipelineProfiler":
                continue
            if header := HEADER.search(text):
                loading.discard(pid)
                # Logcat has no year. A fixed leap year keeps 29 February valid.
                end = datetime.strptime(f"2024-{stamp}", "%Y-%m-%d %H:%M:%S.%f").timestamp()
                windows.append({"pid": pid, "clock": stamp[:14], "end": end, "seconds": float(header[2]),
                                "ips": float(header[3]), "stages": {}, "hardware": hardware.get(pid), "old": True})
            elif windows and (stage := STAGE.match(text)):
                windows[-1]["stages"][stage[1]] = (int(stage[2]), int(stage[3]))
            if windows and "JOINT_INFERENCE" in text:  # a stage of v0.3.0, listed in every mode
                windows[-1]["old"] = False
    return windows


def mode(window):
    if "SESSION_UPDATE" in window["stages"]:
        return "ToF"
    return "2D" if window["old"] else "Pure Vision"


def mark_idle(windows):
    """The profiler keeps its window open while the app is paused. Such a window is far longer than
    the usual one of its mode, and its IPS means nothing."""
    usual = {m: median(w["seconds"] for w in windows if mode(w) == m) for m in {mode(w) for w in windows}}
    for window in windows:
        window["idle"] = window["seconds"] > 5 * usual[mode(window)]


def split_runs(windows):
    runs = []
    for window in windows:
        last = runs[-1][-1] if runs else None
        gap = last and window["end"] - window["seconds"] - last["end"] > PAUSE_SECONDS
        if not last or gap or window["idle"] or last["pid"] != window["pid"] or mode(last) != mode(window):
            runs.append([])
        runs[-1].append(window)
    return runs


def report(path):
    windows = read_windows(path)
    print(f"## {path}\n")
    if not windows:
        print("No PipelineProfiler lines. Is it a debug build, and did the filter include PipelineProfiler:D?\n")
        return
    mark_idle(windows)
    for run in split_runs(windows):
        start = run[0]["end"]
        cold = [w for w in run if w["end"] - start <= COLD_SECONDS]
        hardware = run[0]["hardware"] or "unknown (no ModelRunner line: start the capture before the app)"
        print(f"### {mode(run[0])}, from {run[0]['clock']}, {run[-1]['end'] - start:.0f} s, {len(run)} windows")
        print(f"\nModel: {hardware}\n")
        print("| Stage | Cold median ms | Median ms | Lowest | Highest | Peak frame |")
        print("| --- | --- | --- | --- | --- | --- |")
        for stage in dict.fromkeys(name for window in run for name in window["stages"]):
            def values(group, i=0):
                return [w["stages"][stage][i] for w in group if stage in w["stages"]]
            all_, first = values(run), values(cold)
            print(f"| {stage} | {f'{median(first):.0f}' if first else '-'} | {median(all_):.0f} "
                  f"| {min(all_)} | {max(all_)} | {max(values(run, 1))} |")
        ips = [w["ips"] for w in run if not w["idle"]]
        cold_ips = [w["ips"] for w in cold if not w["idle"]]
        if ips:
            print(f"\nIPS: cold median {median(cold_ips):.1f}, " if cold_ips else "\nIPS: ", end="")
            print(f"median {median(ips):.1f}, lowest {min(ips):.1f}, highest {max(ips):.1f}")
        if len(run) < 10:
            print(f"\nOnly {len(run)} windows: too few to compare with another run.")
        print()


if __name__ == "__main__":
    if len(sys.argv) < 2 or sys.argv[1] in ("-h", "--help"):
        sys.exit(__doc__)
    for name in sys.argv[1:]:
        report(name)
