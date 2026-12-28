"""The accuracy part of the model benchmark. scripts/model_bench.py starts it with the Python of the drill library.

    model_bench_angles.py LIBRARY JOINTS.tflite ANGLES.tflite OUT_FOLDER [quick]

It runs the files that go on the phone, not the networks they were made from. Every picture passes through
the same chain as on the phone: YOLO finds the person at the start or when lost, the joint model looks at a
cut-out around the joints of the picture before, and the angle model reads the last 27 pictures.

Writes OUT_FOLDER/angles.npz (each angle of each picture, for comparing two models later) and numbers.json.
"""

import fcntl
import hashlib
import json
import pickle
import sys
import time
import warnings
from multiprocessing import get_context
from pathlib import Path

import numpy as np

warnings.filterwarnings("ignore")
WORKERS = 5         # more is hardly faster on 10 cores, and two runs of 7 made a Mac with 16 GB swap until nothing moved
# W01 is only for choosing what is sure enough to be shown. The other three are only for testing.
CHOOSE, TESTS = "W01", ["N0", "W02", "Wasp"]
DAY = ["normal", "sun", "overcast", "low sun", "backlight", "window"]
SIDE = ["45", "90", "135"]          # 0 is from in front, 180 from behind
ATHLETES = ["1e28", "8a59"]
GOOD, BENT, GOAL = 10, 140, 80      # degrees, degrees, percent
PARTS, BEGIN = 20, time.time()


def interpreter(path):
    from ai_edge_litert.interpreter import Interpreter
    net = Interpreter(str(path), num_threads=1)
    net.allocate_tensors()
    into, out = net.get_input_details()[0], net.get_output_details()[0]

    def run(x):
        net.set_tensor(into["index"], x)
        net.invoke()
        return net.get_tensor(out["index"])[0]
    return run, tuple(int(n) for n in into["shape"]), tuple(int(n) for n in out["shape"])


# --- joints ---------------------------------------------------------------------------------------

def heatmap_joints(maps):
    """(17, h, w) -> 17 joints as x, y (0..1 of the cut-out) and how sure. The same as Decode in the test app."""
    n, h, w = maps.shape
    flat = maps.reshape(n, -1)
    best = flat.argmax(1)
    y, x, j = best // w, best % w, np.arange(n)
    at = lambda a, b: maps[j, np.clip(a, 0, h - 1), np.clip(b, 0, w - 1)]
    dx = np.sign(at(y, x + 1) - at(y, x - 1)) * .25 * ((x > 0) & (x < w - 1))
    dy = np.sign(at(y + 1, x) - at(y - 1, x)) * .25 * ((y > 0) & (y < h - 1))
    return np.stack([(x + dx) / w, (y + dy) / h, np.clip(flat.max(1), 0, 1)], 1)


def yolo_joints(found):
    """(56, n) -> the 17 joints of the person nearest to the middle of the cut-out, or None"""
    ok = np.where(found[4] > .3)[0]
    if not len(ok):
        return None
    away = np.abs(found[:2, ok] - .5).sum(0)
    near = ok[away < away.min() + .1]
    return found[5:, near[found[4, near].argmax()]].reshape(17, 3)


def follow(args):
    """The joints of whole clips, one picture after the other."""
    import cv2
    cv2.setNumThreads(1)
    model, pictures, clips, start, to = args
    run, (_, high, wide, _), out = interpreter(model)
    yolo, done = len(out) == 3, {}
    nobody = (np.zeros((0, 17, 3), np.float32), np.zeros((0, 6)))
    for clip in clips:
        box = None
        for name in clip:
            if box is None:
                boxes = start[name]
                if not len(boxes):
                    done[name] = nobody
                    continue
                box = boxes[(boxes[:, 3] - boxes[:, 1]).argmax()][:4]
            tall = max(box[3] - box[1], (box[2] - box[0]) * high / wide) * (1.5 if yolo else 1.25)
            zoom, middle = high / tall, (box[:2] + box[2:4]) / 2
            cut = cv2.warpAffine(cv2.imread(f"{pictures}/{name}.jpg"),
                                 np.array([[zoom, 0, wide / 2 - middle[0] * zoom], [0, zoom, high / 2 - middle[1] * zoom]]),
                                 (wide, high), flags=cv2.INTER_LINEAR, borderValue=(114,) * 3 if yolo else 0)
            seen = run(cut[None, ..., ::-1].astype(np.float32) / 255)
            joints = yolo_joints(seen) if yolo else heatmap_joints(seen)
            sure = joints is not None and joints[5:, 2].mean() >= .3 and (joints[5:, 2] > .2).sum() >= 6
            if not sure:
                box, done[name] = None, nobody
                continue
            joints = joints.astype(np.float32)
            joints[:, :2] = (joints[:, :2] * [wide, high] - [wide / 2, high / 2]) / zoom + middle
            points = joints[joints[:, 2] > .2, :2]
            low, top = points.min(0), points.max(0)
            edge = (top - low) * [.10, .06] + 4
            box = np.r_[low - edge, top + edge]
            done[name] = (joints[None], np.r_[box, 1, 0][None])
    pickle.dump(done, open(to + ".new", "wb"))
    Path(to + ".new").rename(to)


def wanted(job, frames, quick):
    """The clips of a test set that count. Limits and drill movements: by day, phone low or at chest height."""
    clips = {}
    for f in frames:
        place, light, phone = f["cond"].split("|")
        if job in (CHOOSE, "W02") and (light not in DAY or phone == "steep"):
            continue
        clips.setdefault(f["id"].rsplit("_", 1)[0], []).append((f["k"], f["id"]))
    names = sorted(clips)
    if quick:  # the same clips every time, spread over all conditions
        names = sorted(names, key=lambda n: hashlib.sha256(n.encode()).hexdigest())[:max(len(names) // 6, 12)]
    return [[name for _, name in sorted(clips[n])] for n in names]


def find_joints(library, model, job, tag, quick, pool):
    """Runs the joint model over a test set, or takes what an earlier run of the same file left."""
    folder = library / f"simulation/det_{tag}"
    path = folder / f"out_{job}.pkl"
    if path.exists():
        return
    frames = pickle.load(open(library / f"simulation/job_{job}.pkl", "rb"))["frames"]
    start = {n: b for n, (_, b) in pickle.load(open(library / f"simulation/det_yolo26n_640/out_{job}.pkl", "rb")).items()}
    clips = wanted(job, frames, quick)
    # Each part is saved, so a run that was stopped goes on where it was.
    folder.mkdir(exist_ok=True)
    parts = {folder / f"part_{job}_{i:02}.pkl": clips[i::PARTS] for i in range(PARTS) if clips[i::PARTS]}
    todo = [(str(model), str(library / f"simulation/out_{job}"), p, {n: start[n] for c in p for n in c}, str(to))
            for to, p in parts.items() if not to.exists()]
    del frames, start
    for i, _ in enumerate(pool.imap_unordered(follow, todo), len(parts) - len(todo) + 1):
        if i % 5 == 0:
            print(f"{job}: {i} of {len(parts)} parts after {time.time() - BEGIN:.0f} s", flush=True)
    done = {}
    for part in parts:
        done.update(pickle.load(open(part, "rb")))
    if len(done) != sum(map(len, clips)):
        sys.exit(f"{job}: {len(done)} pictures instead of {sum(map(len, clips))}")
    pickle.dump(done, open(path, "wb"))
    for part in parts:
        part.unlink()


# --- angles ---------------------------------------------------------------------------------------

def read_angles(args):
    model, x = args
    run, _, out = interpreter(model)
    return np.array([run(row[None]).reshape(-1, 16)[-1] for row in x]).reshape(-1, 16)


def find_angles(model, seen, pool):
    """-> angles (n, 8) and how sure (n, 8) in degrees. Nothing found stays empty."""
    import torch
    from train2 import feats
    _, (_, length, values), _ = interpreter(model)
    window, version = seen["W"][:, -length:], {68: 1, 99: 2}[values]
    parts = [feats(seen["uv"][w], seen["cf"][w], up, h, version).numpy().astype(np.float32)
             for w, up, h in zip(*(torch.split(t, 512) for t in (window, seen["up"], seen["h"])))]
    out = np.concatenate(pool.map(read_angles, [(str(model), p) for p in parts])).astype(float)
    out[~np.asarray(seen["known"])] = np.nan
    return out[:, :8], np.where(np.isfinite(out[:, 8:]), out[:, 8:], 99)


# --- numbers --------------------------------------------------------------------------------------

def share(part, whole, clip, seed=0):
    """100 * part / whole with its 90% range, from drawing whole clips again and again"""
    n = clip.max() + 1
    a, b = np.bincount(clip, part.sum(1), n), np.bincount(clip, whole.sum(1), n)
    used = np.where(b > 0)[0]
    if not len(used):
        return None
    pick = np.random.default_rng(seed).choice(used, (1000, len(used)))
    many = a[pick].sum(1) / b[pick].sum(1) * 100
    return [round(float(v), 1) for v in (a.sum() / b.sum() * 100, *np.percentile(many, [5, 95]))]


def kinds(angle):
    """Number of the group of each angle: joint (elbow, shoulder, hip, knee) and how far it is bent"""
    from sure3 import group
    return group(angle, np.zeros(len(angle)))


def choose_limits(sets, others):
    """How sure an angle has to be, so that 80% of those shown are good. Each set counts the same."""
    from sure3 import limits
    use = [(s, m) for s, m in others if m.any()]
    join = lambda key: np.concatenate([sets[s][key][m] for s, m in use])
    weight = np.concatenate([np.full(m.sum(), 1 / m.sum()) for _, m in use])
    return limits(join("miss"), join("sure"), join("kind"), weight, GOAL)


def numbers(sets):
    leg = np.arange(8) >= 4
    for s in sets.values():
        s["miss"], s["kind"] = np.abs(s["angle"] - s["truth"]), kinds(s["angle"])
    known = lambda s: np.isfinite(sets[s]["angle"])
    all_of = lambda s: np.ones(len(sets[s]["truth"]), bool)
    limit = choose_limits(sets, [(CHOOSE, all_of(CHOOSE))])
    out = {}
    for name in TESTS:
        s = sets[name]
        good, count = s["miss"] <= GOOD, np.ones_like(s["truth"], bool)
        bent = s["truth"] < BENT
        place, light, phone = s["cond"].T
        if name == "Wasp":  # limits from the drawings and the other athlete, never from the one that is tested
            shown = np.zeros_like(good)
            for one, other in (ATHLETES, ATHLETES[::-1]):
                l = choose_limits(sets, [(CHOOSE, all_of(CHOOSE)), (name, phone == other)])
                shown[phone == one] = (known(name) & (s["sure"] <= l[s["kind"]]))[phone == one]
            rows = {"all": all_of(name)}
        else:
            shown = known(name) & (s["sure"] <= limit[s["kind"]])
            day, steep = np.isin(light, DAY), phone == "steep"
            side = np.isin(s["dir"].astype(str), SIDE)
            rows = {"day": day & ~steep, "day, side or 45": day & ~steep & side, "day, front or back": day & ~steep & ~side,
                    "rain, mist, night": ~day & ~steep, "day, steep": day & steep, "rain, mist, night, steep": ~day & steep}
            if name == "N0":
                rows |= {f"light: {v}": (light == v) & ~steep for v in sorted(set(light))}
        for row, m in rows.items():
            if not m.any():
                continue
            for column, c in {"all": count, "hips, knees": count & leg, "bent hips, knees": bent & leg}.items():
                c = c & m[:, None]
                if c.any():
                    out[f"{name} | {row} | {column}"] = {
                        "within10": share(good & c, c, s["clip"]), "shown": share(shown & c, c, s["clip"]),
                        "shown_good": share(shown & good & c, shown & c, s["clip"]), "clips": len(np.unique(s["clip"][m]))}
        out[f"{name} | found"] = round(float(known(name).any(1).mean() * 100), 1)
        out[f"{name} | miss, typical and 9 of 10"] = [round(float(v), 1) for v in np.nanpercentile(s["miss"], [50, 90])]
        for i, joint in enumerate(("elbow", "shoulder", "hip", "knee")):
            c = np.zeros_like(count)
            c[:, 2 * i:2 * i + 2] = True
            if name == "N0":
                c &= rows["day"][:, None]
            out[f"{name} | joint: {joint}"] = share(good & c, c, s["clip"])
    return out


def main():
    library, joints, angles, folder = (Path(a) for a in sys.argv[1:5])
    quick = "quick" in sys.argv[5:]
    sys.path[:0] = [str(library / "simulation/s1"), str(library / "simulation")]
    tag = "bench_" + hashlib.sha256(joints.read_bytes()).hexdigest()[:8] + ("_quick" if quick else "")
    (library / "bench").mkdir(exist_ok=True)
    lock = open(library / "bench/lock", "w")
    try:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
    except OSError:
        sys.exit("Another accuracy run is still going. Two at once are slower than one after the other.")
    sets = {}
    with get_context("spawn").Pool(WORKERS) as pool:
        for job in [CHOOSE, *TESTS]:
            find_joints(library, joints, job, tag, quick, pool)
            print(f"{job}: joints after {time.time() - BEGIN:.0f} s", flush=True)
        from eval2 import prepare
        for job in [CHOOSE, *TESTS]:
            seen = prepare(job, tag)
            angle, sure = find_angles(angles, seen, pool)
            clips = [i.rsplit("_", 1)[0] for i in seen["id"]]
            sets[job] = dict(angle=angle, sure=sure, truth=np.asarray(seen["T"], float), cond=np.asarray(seen["cond"]).astype(str),
                             dir=np.asarray(seen["dir"]).astype(str), clip=np.unique(clips, return_inverse=True)[1],
                             id=np.array(seen["id"]))
    folder.mkdir(parents=True, exist_ok=True)
    result = numbers(sets)
    keep = {f"{j}_{k}": sets[j][k].astype(np.float32) if k in ("angle", "sure", "truth") else sets[j][k]
            for j in TESTS for k in ("angle", "truth", "cond", "dir", "clip", "id")}
    np.savez_compressed(folder / "angles.npz", **keep)
    json.dump(result, open(folder / "numbers.json", "w"), indent=1)
    print(f"angles after {time.time() - BEGIN:.0f} s", flush=True)


if __name__ == "__main__":
    main()
