"""Picks pictures of the album for a marking task and puts them into the shared folder of CVAT. It shows no picture and sends none anywhere.

Photos that were taken within a few seconds are one scene and give one picture. Each day gets its share. A person finder that runs on this
computer leaves out scenes without people, and prefers the picture of a scene in which people are large and whole.

usage: python pick_frames.py NAME --days FIRST_DAY:LAST_DAY ANOTHER_DAY ... [--count 150] [--gap 10] [--per-scene 3]
"""
import argparse
import csv
import datetime
import os
import random
import sys

os.environ['YOLO_OFFLINE'] = 'true'
os.environ['YOLO_AUTOINSTALL'] = 'false'

from paths import LIB, WORK  # noqa: E402

PEOPLE = 8  # more than that are many marks in one picture: only a few such pictures are taken


def scenes(rows, gap):
    """Groups of photos, by day, in which each was taken within `gap` seconds of the one before."""
    out, last = [], None
    for r in sorted(rows, key=lambda r: r['name']):
        t = datetime.datetime.strptime(r['name'][:17], '%Y-%m-%d_%H%M%S')
        if last is None or (t - last).total_seconds() > gap:
            out.append([])
        out[-1].append(r)
        last = t
    return out


def share(sizes, count):
    """How many each day gives: the same for all, and what a small day cannot give goes to the others."""
    give, left = dict.fromkeys(sizes, 0), count
    while left > 0 and any(give[d] < sizes[d] for d in sizes):
        for d in sorted(sizes, key=lambda d: give[d]):
            if left > 0 and give[d] < sizes[d]:
                give[d] += 1
                left -= 1
    return give


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument('name')
    ap.add_argument('--days', nargs='+', required=True, help='days, or first:last')
    ap.add_argument('--count', type=int, default=150)
    ap.add_argument('--gap', type=float, default=10)
    ap.add_argument('--per-scene', type=int, default=3, help='how many pictures of a scene the person finder looks at')
    ap.add_argument('--device', default='cpu')
    args = ap.parse_args()
    folder, listed = WORK / 'data' / 'share' / args.name, WORK / 'data' / (args.name + '.csv')
    if folder.exists():
        sys.exit('%s is there already. A new task gets a new name.' % folder)
    rows = [r for r in csv.DictReader((LIB / 'album' / 'files.csv').open()) if r['kind'] == 'photo' and any(d.split(':')[0] <= r['name'][:10] <= d.split(':')[-1] for d in args.days)]
    from ultralytics import YOLO
    finder, r, best = YOLO(str(WORK / 'weights' / 'yolo26n-pose.pt')), random.Random(args.name), {}
    all_scenes = scenes(rows, args.gap)
    looked = [(i, q) for i, s in enumerate(all_scenes) for q in r.sample(s, min(len(s), args.per_scene))]
    for i, q in looked:
        # One file per call: given a list, Ultralytics opens all of them first, and 1,900 photos filled the memory of a 16 GB Mac.
        found = finder.predict(str(LIB / 'album' / 'photos' / (q['name'] + '.jpg')), imgsz=640, conf=.4, device=args.device, verbose=False)[0]
        h, _ = found.orig_shape
        tall = [float(b[3] - b[1]) / h for b in found.boxes.xyxy.cpu().numpy()]
        large = [t for t in tall if t > .18]
        if large and (i not in best or (len(large) <= PEOPLE, max(large)) > best[i][:2]):
            best[i] = (len(large) <= PEOPLE, max(large), len(large), q['name'])
    days = {}
    for few, _, many, name in best.values():
        days.setdefault(name[:10], []).append((not few, r.random(), many, name))
    give = share({d: len(v) for d, v in days.items()}, args.count)
    chosen = sorted((name, many) for d, v in days.items() for _, _, many, name in sorted(v)[:give[d]])
    folder.mkdir(parents=True)
    with listed.open('w', newline='') as f:
        w = csv.writer(f)
        w.writerow(['name', 'people'])
        for name, many in chosen:
            os.link(LIB / 'album' / 'photos' / (name + '.jpg'), folder / (name + '.jpg'))  # the same file under a second name, takes no space
            w.writerow([name, many])
    print('%d photos, %d scenes, %d with people. %d pictures in %s' % (len(rows), len(all_scenes), len(best), len(chosen), folder))
    for d in sorted(days):
        print(' ', d, 'scenes with people', len(days[d]), 'taken', give[d])


if __name__ == '__main__':
    main()
