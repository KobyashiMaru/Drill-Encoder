"""The 3 rifle points of the drawn pictures, calculated from the job files, as a YOLO pose data set.

Points, in this order: muzzle (end of the barrel), bolt (where the handle leaves the stock), butt.
Camera and rifle are placed as simulation/wrender.py places them.
Which point is hidden behind something is not known here: a point inside the picture counts as seen.

usage: python drawn_points.py ROUND OUTPUT [--train N] [--val N]
"""
import argparse
import math
import pathlib
import pickle
import random
import shutil

import numpy as np

from paths import LIB

SIM = LIB / 'simulation'  # the drawn pictures and their job files
# in the frame of the rifle, as rifle_mesh of wrender.py builds it: z from butt to muzzle
MUZZLE, BOLT, BUTT = (0.0, 0.012, 1.10), (0.021, -0.0093, 0.3647), (0.0, 0.0, 0.0)


def nrm(v):
    return v / np.linalg.norm(v)


def rifle_points(person, cam):
    """Pixel positions of the 3 points of one person's rifle, or None where a point is behind the camera."""
    joints = person['J']
    z = nrm(joints['muzzle'] - joints['butt'])
    x = nrm(np.cross([0, 0, 1.0] if abs(z[2]) < 0.9 else [0, 1.0, 0], z))
    basis = np.stack([x, np.cross(z, x), z], 1)
    heading, scale = math.radians(person['heading']), person.get('scale', 1.0)
    turn = np.array([[math.cos(heading), -math.sin(heading), 0], [math.sin(heading), math.cos(heading), 0], [0, 0, 1]])
    at = np.array([*person['at'], 0.0])
    width, height = cam['size']
    out = []
    for point in (MUZZLE, BOLT, BUTT):
        world = at + scale * turn @ (basis @ np.array(point) + joints['butt'])
        seen = np.array(cam['R']).T @ (world - np.array(cam['eye'])) * [1, -1, -1]
        if seen[2] <= 0.05:
            out.append(None)
            continue
        out.append((width / 2 + cam['f'] * seen[0] / seen[2], height / 2 + cam['f'] * seen[1] / seen[2]))
    return out


def label(frame):
    """One YOLO pose line for each rifle of which muzzle or bolt is inside the picture."""
    width, height = frame['cam']['size']
    lines = []
    for person in frame['people']:
        if 'butt' not in person['J'] or person.get('gun') is None:
            continue
        points = rifle_points(person, frame['cam'])
        inside = [p is not None and 0 <= p[0] < width and 0 <= p[1] < height for p in points]
        if not (inside[0] or inside[1]):
            continue
        known = [p for p in points if p is not None]
        pad = 0.03 * max(width, height)
        x0 = max(min(p[0] for p in known) - pad, 0)
        x1 = min(max(p[0] for p in known) + pad, width)
        y0 = max(min(p[1] for p in known) - pad, 0)
        y1 = min(max(p[1] for p in known) + pad, height)
        row = [0, (x0 + x1) / 2 / width, (y0 + y1) / 2 / height, (x1 - x0) / width, (y1 - y0) / height]
        for p, ok in zip(points, inside):
            row += [p[0] / width, p[1] / height, 2] if ok else [0, 0, 0]
        lines.append(' '.join('%d' % v if isinstance(v, int) else '%.6f' % v for v in row))
    return lines


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('round')
    ap.add_argument('output')
    ap.add_argument('--train', type=int, default=200)
    ap.add_argument('--val', type=int, default=50)
    args = ap.parse_args()
    frames = pickle.load(open(SIM / ('job_%s.pkl' % args.round), 'rb'))['frames']
    pictures = SIM / ('out_%s' % args.round)
    random.Random(1).shuffle(frames)
    out = pathlib.Path(args.output)
    counts = {}
    todo = iter(frames)
    for part, wanted in (('train', args.train), ('val', args.val)):
        (out / 'images' / part).mkdir(parents=True, exist_ok=True)
        (out / 'labels' / part).mkdir(parents=True, exist_ok=True)
        n = rifles = 0
        for frame in todo:
            lines = label(frame)
            source = pictures / (frame['id'] + '.jpg')
            if not lines or not source.exists():
                continue
            shutil.copy(source, out / 'images' / part / source.name)
            (out / 'labels' / part / (frame['id'] + '.txt')).write_text('\n'.join(lines) + '\n')
            n, rifles = n + 1, rifles + len(lines)
            if n == wanted:
                break
        counts[part] = (n, rifles)
    # flip_idx keeps the order: a mirrored muzzle is still the muzzle
    (out / 'data.yaml').write_text('path: %s\ntrain: images/train\nval: images/val\nkpt_shape: [3, 3]\nflip_idx: [0, 1, 2]\n'
                                   'names:\n  0: rifle\n' % out.resolve())
    print({part: '%d pictures, %d rifles' % c for part, c in counts.items()})


if __name__ == '__main__':
    main()
