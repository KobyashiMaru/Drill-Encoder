#!/usr/bin/env python3
"""The benchmark for every new or updated model: same tests, same marks, one verdict.

    python3 scripts/model_bench.py                    the models so far, as a table
    python3 scripts/model_bench.py NAME               files and accuracy on the Mac (2 to 6 minutes), then the verdict
    python3 scripts/model_bench.py NAME --quick       a sixth of the clips (about 1 minute). Not saved, only a first look
    python3 scripts/model_bench.py NAME --phone       on a connected Pixel 8: short check, then starts 10 minutes on battery.
                                                      With several names they share one round. Collect each one afterwards
    python3 scripts/model_bench.py NAME --collect     takes the results from the phone, then the verdict

NAME is a card in benchmark/cards/. The process, the marks and how to write a card: docs/model_benchmark.md.
Exit code 0: fits. 1: does not fit. 2: something is missing or could not run.
"""

import datetime
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CARDS, RESULTS = ROOT / "benchmark/cards", ROOT / "benchmark/results"
DOC = ROOT / "docs/model_benchmark.md"
LIBRARY = Path(os.environ.get("DRILL_LIBRARY", ROOT.parent / "Drill-Library"))
PYTHON = LIBRARY / "env/bin/python"
STORE = LIBRARY / "bench"
PHONE = LIBRARY / "phone_test"
ASSETS = ROOT / "android_app/app/src/main/assets"
SIMULATOR = os.environ.get("BENCH_DEVICE")      # name of a simulator, only to try this script. Nothing is kept then
if SIMULATOR:
    RESULTS = Path(shutil.copytree(RESULTS, tempfile.mkdtemp() + "/results"))
REFERENCE = "large-hrnet-transformer-2"     # the best one so far. Change it only when the owner chose another.

# Change VERSION when a test set, a measure or a mark changes. Then run the reference again, because results
# of two versions cannot be compared.
VERSION = 1
# The test sets by the start of their SHA-256. W01 is only for choosing which angles are sure enough to be shown.
SETS = {"W01": "6377352561a88513", "W02": "504407a6593d7fdf", "N0": "7970c3f49bb1fb1b", "Wasp": "c093373e10377d66"}

# (what, good, acceptable). The marks are those of the angle plan: 80% is enough, 60% is somewhat acceptable.
SIDE, REAL = "N0 | day, side or 45", "Wasp | all"
MARKS = [
    ("Hips and knees from the side or at 45°, new movements: right, of those shown", (SIDE, "hips, knees", "shown_good"), 80, 60),
    ("The same: how many are shown", (SIDE, "hips, knees", "shown"), 50, 30),
    ("Bent hips and knees, the same view: right, of those shown", (SIDE, "bent hips, knees", "shown_good"), 60, 50),
    ("Real athletes, all angles: right, of those shown", (REAL, "all", "shown_good"), 80, 60),
]
IPS, IPS_ROUGH, HOT, APART = 14.5, 12, 3, .01
# What decides between two models: within 10 degrees, nothing left out.
COMPARE = {"Real athletes": f"{REAL} | all", "Hips, knees": "N0 | day | hips, knees", "Bent": "N0 | day | bent hips, knees",
           "Known drill": "W02 | day | all", "Bad light": "N0 | rain, mist, night | all", "From above": "N0 | day, steep | all"}
NOT_COVERED = ["real drill with measured angles: step S0 of the angle plan, postponed until the rifle is trained too",
               "groups: every test picture is about one person",
               "speed next to ARCore: step S2 of the angle plan. The phone part runs in a test app without it"]
OK, ROUGH, BAD, MISSING = "good", "acceptable", "NOT GOOD ENOUGH", "not measured"


def stop(text):
    print(text)
    sys.exit(2)


def digest(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        while block := f.read(1 << 20):
            h.update(block)
    return h.hexdigest()


def load(folder, name):
    path = folder / f"{name}.json"
    return json.loads(path.read_text(encoding="utf-8")) if path.exists() else None


def save(name, result):
    RESULTS.mkdir(parents=True, exist_ok=True)
    (RESULTS / f"{name}.json").write_text(json.dumps(result, indent=1, ensure_ascii=False) + "\n", encoding="utf-8")


# --- card and files -------------------------------------------------------------------------------

def find(file):
    places = [PHONE / "models", PHONE / "app/src/main/assets", ASSETS]
    return next((p / file for p in places if (p / file).exists()), None)


SHAPES = """
import json, sys
from ai_edge_litert.interpreter import Interpreter
out = []
for f in sys.argv[1:]:
    i = Interpreter(f); i.allocate_tensors(); a, b = i.get_input_details(), i.get_output_details()
    out.append([[int(n) for n in a[0]["shape"]], [int(n) for n in b[0]["shape"]], a[0]["dtype"].__name__, len(a)])
print(json.dumps(out))
"""


def check_card(name):
    """-> card, {part: path}. Stops with a reason when the model does not have the form that the benchmark can run."""
    card = load(CARDS, name)
    if not card:
        stop(f"No card benchmark/cards/{name}.json. Cards: {', '.join(sorted(p.stem for p in CARDS.glob('*.json')))}")
    if not PYTHON.exists():
        stop(f"No drill library at {LIBRARY}. Set DRILL_LIBRARY to its folder.")
    wrong = [f"the card has no '{k}'" for k in ("about", "joints", "angles", "licence") if not card.get(k)]
    paths = {part: find(card[part]) for part in ("joints", "angles") if card.get(part)}
    wrong += [f"{card[p]} is not in {PHONE / 'models'}" for p, path in paths.items() if not path]
    if not wrong:
        run = subprocess.run([PYTHON, "-I", "-c", SHAPES, *paths.values()], capture_output=True, text=True)
        if run.returncode:
            stop(f"A model file does not load: {run.stderr.strip().splitlines()[-1]}")
        (into, out, kind, many), (into2, out2, kind2, many2) = json.loads(run.stdout.strip().splitlines()[-1])
        if not (len(into) == 4 and into[3] == 3 and kind == "float32" and many == 1):
            wrong.append(f"{card['joints']} reads {into} {kind}. Needed: one picture (1, height, width, 3), float, RGB from 0 to 1")
        if not (len(out) == 4 and out[1] == 17 or len(out) == 3 and out[1] == 56):
            wrong.append(f"{card['joints']} writes {out}. Needed: 17 maps (1, 17, h, w), or YOLO poses (1, 56, n)")
        if not (len(into2) == 3 and into2[1] <= 27 and into2[2] in (68, 99) and kind2 == "float32" and many2 == 1):
            wrong.append(f"{card['angles']} reads {into2} {kind2}. Needed: (1, up to 27 pictures, 68 or 99 values)")
        if out2[-1] != 16:
            wrong.append(f"{card['angles']} writes {out2}. Needed: 16 values at the end: 8 angles, then how sure in degrees")
    if wrong:
        stop(f"{name} cannot be measured:\n" + "\n".join(f"  - {w}" for w in wrong) + "\nThe form of a model: docs/model_benchmark.md")
    return card, paths


def check_sets():
    for job, start in SETS.items():
        path = LIBRARY / f"simulation/job_{job}.pkl"
        if not path.exists():
            stop(f"Test set {job} is missing: {path}")
        if not digest(path).startswith(start):
            stop(f"Test set {job} is not the one of version {VERSION}, so the numbers could not be compared. Restore {path},\n"
                 "or raise VERSION in scripts/model_bench.py, enter the new fingerprint, and run the reference again.")


# --- accuracy -------------------------------------------------------------------------------------

def measure_angles(name, paths, quick):
    folder = Path(tempfile.mkdtemp()) if quick else STORE / name
    print(f"Accuracy of {name}{', quick' if quick else ''}. This Mac runs the phone files over the test pictures.", flush=True)
    run = subprocess.Popen([PYTHON, ROOT / "scripts/model_bench_angles.py", LIBRARY, paths["joints"], paths["angles"], folder,
                            *(["quick"] if quick else [])], stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    last = []
    for line in run.stdout:
        last = [*last[-15:], line]
        if " after " in line:
            print("  " + line.strip(), flush=True)
    if run.wait():
        stop("The accuracy part failed:\n" + "".join(last))
    return json.loads((folder / "numbers.json").read_text())


AGAINST = """
import sys, json, numpy as np
a, b = (np.load(p) for p in sys.argv[1:3]); rows = json.loads(sys.argv[3]); out = {}
day = ["normal", "sun", "overcast", "low sun", "backlight", "window"]; leg = np.arange(8) >= 4
for title, key in rows.items():
    s, row, col = key.split(" | "); same = np.array_equal(a[s + "_id"], b[s + "_id"])
    if not same: sys.exit("the two runs do not hold the same pictures")
    t, (_, light, phone) = a[s + "_truth"], a[s + "_cond"].T; d, st = np.isin(light, day), phone == "steep"
    m = {"all": np.ones(len(t), bool), "day": d & ~st, "rain, mist, night": ~d & ~st, "day, steep": d & st}[row]
    c = m[:, None] & {"all": np.ones(t.shape, bool), "hips, knees": np.broadcast_to(leg, t.shape), "bent hips, knees": (t < 140) & leg}[col]
    good = lambda z: ((np.abs(z[s + "_angle"] - t) <= 10) & c).sum(1); clip = a[s + "_clip"]; n = clip.max() + 1
    x, w = np.bincount(clip, good(a) - good(b), n), np.bincount(clip, c.sum(1), n); u = np.where(w > 0)[0]
    p = np.random.default_rng(0).choice(u, (2000, len(u))); q = x[p].sum(1) / w[p].sum(1) * 100
    out[title] = [round(float(v), 1) for v in (x.sum() / w.sum() * 100, *np.percentile(q, [5, 95]))]
print(json.dumps(out))
"""


def against_reference(name):
    """Points more or less than the reference on the same clips, with the 90% range of the difference"""
    one, other = (STORE / n / "angles.npz" for n in (name, REFERENCE))
    if name == REFERENCE or not one.exists() or not other.exists():
        return None
    run = subprocess.run([PYTHON, "-I", "-c", AGAINST, one, other, json.dumps(COMPARE)], capture_output=True, text=True)
    return json.loads(run.stdout) if run.returncode == 0 else None


# --- phone ----------------------------------------------------------------------------------------

APP, WORK = "com.example.posebench", "/data/local/tmp/pb"
FILES = f"/sdcard/Android/data/{APP}/files"
APP_VERSION = 2     # of the test app that can run any model file


def adb(*args, device=None, check=True):
    sdk = os.environ.get("ANDROID_HOME", str(Path.home() / "Library/Android/sdk"))
    run = subprocess.run([f"{sdk}/platform-tools/adb", *(["-s", device] if device else []), *map(str, args)],
                         capture_output=True, text=True, stdin=subprocess.DEVNULL)
    if check and run.returncode:
        stop(f"adb {args[0]} failed: {(run.stderr or run.stdout).strip()}")
    return run.stdout.replace("\r", "")


def phone():
    found = [line.split()[0] for line in adb("devices").splitlines()[1:] if line.strip().endswith("device")]
    found = [d for d in found if d == SIMULATOR or not SIMULATOR and not d.startswith("emulator")]
    if len(found) != 1:
        stop(f"{len(found)} phones connected, needed: one. Connect the Pixel 8 with USB debugging on.")
    model = adb("shell", "getprop ro.product.model", device=found[0]).strip()
    if model != "Pixel 8" and not SIMULATOR:
        stop(f"This is a {model}. The marks are for the Pixel 8.")
    return found[0]


def solution(paths):
    """What the test app calls a pair of files: named after their content, so that an old file is never measured by mistake"""
    return "+".join(part[0] + digest(paths[part])[:10] for part in ("joints", "angles"))


def to_phone(device, paths):
    adb("shell", f"mkdir -p {FILES}/models {WORK}", device=device)
    for part, file in zip(("joints", "angles"), solution(paths).split("+")):
        if f"{file}.tflite" not in adb("shell", f"ls {FILES}/models", device=device):
            adb("push", paths[part], f"{FILES}/models/{file}.tflite", device=device)


def start_phone(names):
    device = phone()
    if "idle.sh" in adb("shell", "ps -A -o ARGS | grep idle.sh | grep -v grep; true", device=device):
        stop("The phone is still busy with a benchmark. Wait until it is done, then --collect.")
    version = re.search(r"versionCode=(\d+)", adb("shell", f"dumpsys package {APP}", device=device))
    if not version or int(version[1]) < APP_VERSION:
        print("Installs the test app (Pose Bench).", flush=True)
        adb("install", "-r", "-g", PHONE / "PoseBench.apk", device=device)
    good = [name for name in names if short_check(device, name, check_card(name)[1])]
    if not good:
        return
    first = [] if good == [REFERENCE] else [REFERENCE]      # the reference runs in the same round, so that all have the same conditions
    plan = []
    for name in first + [n for n in good if n not in first]:
        paths = check_card(name)[1]
        to_phone(device, paths)
        plan.append(f"{solution(paths)}:600")
    code = "m" + datetime.datetime.now().strftime("%m%d%H%M")
    adb("push", PHONE / "idle.sh", f"{WORK}/idle.sh", device=device)
    adb("shell", f"cd {WORK}; BATTERY=1 nohup setsid sh idle.sh {code} 32 lite30c.tflite \"{' '.join(plan)}\" 6 > /dev/null 2>&1 &", device=device)
    STORE.mkdir(exist_ok=True)
    for name in good:
        (STORE / f"round-{name}.txt").write_text(code)
    print(f"Started round {code}: {len(plan)} times 10 minutes. Now:\n  1. Switch off the hotspot, and take the cable out when the phone asks for it.\n"
          f"  2. Leave the phone on a table with the camera free, for about {20 * len(plan) + 10} minutes. If somebody uses it, the run starts again.\n"
          "  3. Plug it in again and run:")
    for name in good:
        print(f"     python3 scripts/model_bench.py {name} --collect")


def short_check(device, name, paths):
    """A minute on the phone: does it run on the graphics chip, fast enough, with the right joints? Saves the numbers."""
    to_phone(device, paths)
    mine = solution(paths)
    print(f"{name}: short check on the phone, about a minute. Leave the phone alone.", flush=True)
    adb("shell", f"input keyevent KEYCODE_WAKEUP; rm -f {FILES}/bench-check.csv; am start -S -W -n {APP}/.BenchActivity --es file check "
                 f"--es plan {mine}:20 --ez check true", device=device)
    text, end = "", time.time() + 240
    while time.time() < end and not re.search(r"# (DONE|FAILED)", text):
        time.sleep(3)
        text = adb("shell", f"cat {FILES}/bench-check.csv 2>/dev/null; true", device=device)
    adb("shell", f"am force-stop {APP}", device=device)
    quick = read_check(text, mine)
    if not quick:
        stop("The short check gave no result. Is the phone unlocked, with the camera allowed for Pose Bench?\n"
             + "\n".join(line for line in text.splitlines() if line.startswith("#")))
    result = load(RESULTS, name) or {}
    result["phone_check"] = quick
    save(name, result)
    print(f"  {quick['ips']} IPS, pose model on the {quick['hardware']}"
          + (f", its joints at most {quick['apart'] * 100:.2f}% of the picture away from those of the processor" if quick["apart"] is not None else ""))
    if quick["ips"] < IPS_ROUGH or quick["hardware"] != "GPU" or quick["apart"] is None or quick["apart"] > APART:
        print("  That is not good enough, so its 10 minutes are left out.")
        return False
    return True


def read_check(text, mine):
    joints = mine.split("+")[0]
    match = re.search(rf"# CHECK {joints}\.tflite (GPU|CPU) (\d+) ms, CPU (\d+) ms, joints differ by at most ([\d.]+)", text)
    ips = sorted(float(line.split(",")[4]) for line in text.splitlines() if f",{mine},run," in line)
    if not ips:
        return None
    hardware = re.search(r"loaded: pose \S+ (GPU|CPU)", text)
    return {"ips": round(ips[len(ips) // 2], 1), "hardware": hardware[1] if hardware else "?", "apart": float(match[4]) if match and match[1] == "GPU" else None,
            "pose_ms_gpu": int(match[2]) if match else None, "pose_ms_cpu": int(match[3]) if match else None}


READ = """
import json, sys; sys.path.insert(0, sys.argv[1]); import analyze
print(json.dumps([{k: v for k, v in r.items() if "curve" not in k} for r in analyze.runs(sys.argv[2], sys.argv[3])]))
"""


def collect(name, card, paths, rounds):
    """The 10 minutes on the phone. With names of rounds, it reads them from the library (runs from before this script)."""
    if rounds:
        found = [(f.parent, r) for r in rounds for f in PHONE.glob(f"data/**/sample-{r}.csv")]
    else:
        note = STORE / f"round-{name}.txt"
        if not note.exists():
            stop(f"No round was started for {name}. Run it with --phone first.")
        device, code, folder = phone(), note.read_text().strip(), PHONE / "data/bench"
        log = adb("shell", f"cat {WORK}/night-{code}.log", device=device)
        if "ALL DONE" not in log:
            stop("The phone is not done yet. Its log ends with:\n" + "\n".join(log.splitlines()[-3:]))
        folder.mkdir(parents=True, exist_ok=True)
        for file in adb("shell", f"ls {WORK}/out", device=device).split():
            if re.match(rf"(bench|each-run)-{code}-", file):
                adb("pull", f"{WORK}/out/{file}", folder, device=device)
        for file, to in ((f"{WORK}/sample-{code}.csv", ""), (f"{WORK}/night-{code}.log", ""),
                         (f"/data/misc/perfetto-traces/pb-rails-{code}.pftrace", f"rails-{code}.pftrace")):
            adb("pull", file, folder / to if to else folder, device=device)
        found = [(folder, code)]
    runs = []
    for folder, code in found:
        read = subprocess.run([PYTHON, "-c", READ, PHONE, folder, code], capture_output=True, text=True)
        if read.returncode:
            stop(f"The files of round {code} could not be read: {read.stderr.strip().splitlines()[-1]}")
        runs += [r for r in json.loads(read.stdout) if 540 < r.get("seconds", 0) < 700]
    mine = [r for r in runs if r["name"] in (solution(paths), card.get("phone_name"))]
    if not mine:
        stop(f"No complete run of 10 minutes for {name}. Found: {[r['name'] for r in runs]}")
    base, base_card = load(RESULTS, REFERENCE) or {}, load(CARDS, REFERENCE) or {}
    r = mine[-1]
    result = load(RESULTS, name) or {}
    result["phone"] = short(r)
    names = {base_card.get("phone_name"), base.get("solution")} - {None}
    control = [short(q) for q in runs if q["name"] in names and q["round"] == r["round"]]
    if control and name != REFERENCE:
        result["phone"]["reference_in_same_round"] = control[-1]
    save(name, result)


def short(r):
    loaded = next((n for n in r["notes"] if "loaded: pose" in n), "")
    hardware = re.search(r"pose \S+ (GPU|CPU)", loaded)
    watts = r["load_net"] if r["plugged"] else r["load"]
    return {"round": r["round"], "power_from": "cable" if r["plugged"] else "battery", "hardware": hardware[1] if hardware else "?",
            "ips_first": round(r["ips_first"], 1), "ips_mean": round(r["ips_mean"], 1), "ips_last": round(r["ips_last"], 1),
            "ips_lowest_30s": round(r["ips_min"], 1), "delay_ms": [round(v) for v in r["delay"][:2]], "watts": round(watts, 1),
            "memory_mb": round(r["pss"]), "battery_c": [r["batt"][0], r["batt"][2]], "skin_c": [round(v, 1) for v in r["skin"]],
            "thermal_status": r["status"]}


# --- verdict --------------------------------------------------------------------------------------

def judge(value, good, rough, less=False):
    if value is None:
        return MISSING
    reached = (lambda mark: value <= mark) if less else (lambda mark: value >= mark)
    return OK if reached(good) else ROUGH if reached(rough) else BAD


def verdict(card, result):
    """-> [(what, value, mark, how it did)] and the verdict in words"""
    rows, angles = [], result.get("accuracy", {})
    for what, (region, column, measure), good, rough in MARKS:
        value = (angles.get(f"{region} | {column}") or {}).get(measure)
        rows.append((what, f"{value[0]:.1f}% ({value[1]:.0f} to {value[2]:.0f})" if value else "-", f"{good}% ({rough}%)",
                     judge(value and value[0], good, rough)))
    run, quick = result.get("phone") or {}, result.get("phone_check") or {}
    lowest, hardware = run.get("ips_lowest_30s"), run.get("hardware") or quick.get("hardware")
    rows += [("Phone: slowest 30 s in 10 minutes", f"{lowest} IPS" if lowest else "-", f"{IPS} IPS ({IPS_ROUGH})", judge(lowest, IPS, IPS_ROUGH)),
             ("Phone: heat warning of Android, 0 to 6", str(run.get("thermal_status", "-")), f"below {HOT}",
              judge(run.get("thermal_status"), HOT - 1, HOT - 1, less=True)),
             ("Phone: pose model runs on the graphics chip", hardware or "-", "GPU", MISSING if not hardware else OK if hardware == "GPU" else BAD),
             ("Phone: graphics chip and processor give the same joints", f"{quick['apart'] * 100:.1f}% apart" if quick.get("apart") is not None else "-",
              f"{APART * 100:.0f}% of the picture", judge(quick.get("apart"), APART, APART, less=True)),
             ("Licence, from the card", "unclear" if "unclear" in card["licence"].lower() else "known", "known",
              ROUGH if "unclear" in card["licence"].lower() else OK)]
    how = {r[3] for r in rows}
    return rows, ("DOES NOT FIT" if BAD in how else "NOT COMPLETE" if MISSING in how else "FITS, WITH LIMITS" if ROUGH in how else "FITS")


def compared(result):
    """In words: better, the same or worse than the reference. Only a difference whose whole 90% range has one sign counts."""
    points = result.get("against_reference")
    if not points:
        return "-"
    better = [k for k, (_, low, _) in points.items() if low > 0]
    worse = [k for k, (_, _, high) in points.items() if high < 0]
    return ("better" if better and not worse else "worse" if worse and not better else "mixed" if better else "the same")


def report(name, card, result, quick=False):
    rows, words = verdict(card, result)
    print(f"\n{name}: {card['about']}\n")
    wide = max(len(r[0]) for r in rows)
    for what, value, mark, how in rows:
        between = re.match(r"[\d.]+% \((\d+) to (\d+)\)", value)      # the 90% range
        close = [m for m in map(int, re.findall(r"(\d+)%", mark)) if between and int(between[1]) < m < int(between[2])]
        print(f"  {what:{wide}}  {value:20}  mark {mark:22}  {how}{f', but {close[0]}% is within the range' if close else ''}")
    print(f"\n  Licence: {card['licence']}")
    if card.get("retired"):
        print(f"\n  RETIRED, not for the app: {card['retired']}")
    if points := result.get("against_reference"):
        print(f"\n  Against {REFERENCE}: {compared(result)}. Angles within 10°, in points (90% range):")
        for k, (v, low, high) in points.items():
            print(f"    {k:14} {v:+5.1f}  ({low:+.1f} to {high:+.1f})")
    if (base := (result.get("phone") or {}).get("reference_in_same_round")):
        run = result["phone"]
        print(f"\n  On the phone in the same round: {run['ips_mean']} IPS and {run['watts']} W, the reference {base['ips_mean']} IPS and {base['watts']} W")
    print("\n" + (f"QUICK LOOK, not saved: {words}" if quick else words))
    for line in NOT_COVERED:
        print(f"NOT COVERED  {line}")
    return words


def table():
    """The list of all models, best first and retired ones last, for the terminal and for the doc"""
    rows = []
    for path in sorted(RESULTS.glob("*.json")):
        name, result, card = path.stem, json.loads(path.read_text(encoding="utf-8")), load(CARDS, path.stem)
        if not card:
            continue
        a, run = result.get("accuracy", {}), result.get("phone") or {}
        part = lambda key, m="within10": f"{a[key][m][0]:.0f}%" if a.get(key) and a[key].get(m) else "-"
        side = f"{SIDE} | hips, knees"
        old = "" if result.get("version") == VERSION else f" (version {result.get('version')})"
        rows.append((-(a.get(COMPARE["Real athletes"], {}).get("within10") or [0])[0], [
            f"**{name}**" if name == REFERENCE else name, part(COMPARE["Real athletes"]), part(COMPARE["Hips, knees"]), part(COMPARE["Bent"]),
            f"{part(side, 'shown')} / {part(side, 'shown_good')}", f"{run['ips_lowest_30s']} ({run['power_from']})" if run else "-",
            f"{run['watts']} W" if run else "-", f"{result.get('megabytes', '-')} MB", "retired" if card.get("retired") else verdict(card, result)[1] + old,
            "reference" if name == REFERENCE else compared(result)], bool(card.get("retired"))))
    head = ["Model", "Real athletes", "Hips, knees", "Bent", "From the side: shown / right", "Slowest 30 s, IPS", "Power", "Files", "Verdict", "Against the reference"]
    return ["| " + " | ".join(r) + " |" for r in [head, ["---"] * len(head), *(r for _, r, _ in sorted(rows, key=lambda r: (r[2], r[0])))]]


def write_table():
    text = DOC.read_text(encoding="utf-8")
    new = re.sub(r"(<!-- table: written by scripts/model_bench.py -->\n).*?(<!-- end -->)",
                 lambda m: m[1] + "\n".join(["", *table(), "", ""]) + m[2], text, flags=re.S)
    if new != text and not SIMULATOR:
        DOC.write_text(new, encoding="utf-8")


def main():
    words = [a for a in sys.argv[1:] if not a.startswith("--")]
    flags = {a for a in sys.argv[1:] if a.startswith("--")}
    if flags - {"--quick", "--phone", "--collect"} or len(flags) > 1 or (flags and not words):
        sys.exit(__doc__)
    if not words:
        print("\n".join(table()))
        return
    name = words[0]
    card, paths = check_card(name)
    if "--phone" in flags:
        start_phone(words)
        return
    if "--collect" in flags:
        collect(name, card, paths, words[1:])
    else:
        check_sets()
        accuracy = measure_angles(name, paths, "--quick" in flags)
        if "--quick" in flags:
            report(name, card, {"accuracy": accuracy, **{k: v for k, v in (load(RESULTS, name) or {}).items() if "phone" in k}}, quick=True)
            return
        result = load(RESULTS, name) or {}
        result["accuracy"] = accuracy
        save(name, result)
    result = load(RESULTS, name)
    files = {p.name: digest(p) for p in paths.values()}
    if result.get("files", files) != files and "--collect" in flags:
        stop(f"The files of {name} are not those of its accuracy numbers. Run it without --collect first.")
    result = {"version": VERSION, "date": datetime.date.today().isoformat(), "files": files, "solution": solution(paths),
              "megabytes": round(sum(p.stat().st_size for p in paths.values()) / 1e6), "against_reference": against_reference(name),
              **{k: result[k] for k in ("phone_check", "phone", "accuracy") if k in result}}
    save(name, result)
    write_table()
    sys.exit({"FITS": 0, "FITS, WITH LIMITS": 0, "DOES NOT FIT": 1}.get(report(name, card, result), 2))


if __name__ == "__main__":
    main()
