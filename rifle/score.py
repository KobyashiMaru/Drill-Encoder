"""The measure of the plan, for a YOLO pose model on a folder of pictures with marks.

Points are muzzle, bolt, butt. The direction is from bolt to muzzle, in the picture.
A rifle counts as shown if the model finds it and is sure of muzzle and bolt.

usage: python score.py MODEL DATA_FOLDER [--part val] [--device mps] [--size 640]
"""
import argparse
import math
import pathlib

import numpy as np
from PIL import Image

SURE = 0.5


def marks(path, width, height):
    """Box and points of each rifle of one label file, in pixels."""
    for line in path.read_text().split('\n'):
        if line:
            v = np.array(line.split()[1:], float)
            cx, cy, w, h = v[:4] * [width, height, width, height]
            yield np.array([cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2]), v[4:].reshape(3, 3) * [width, height, 1]


def overlap(a, b):
    w = max(0, min(a[2], b[2]) - max(a[0], b[0]))
    h = max(0, min(a[3], b[3]) - max(a[1], b[1]))
    both = w * h
    return both / ((a[2] - a[0]) * (a[3] - a[1]) + (b[2] - b[0]) * (b[3] - b[1]) - both + 1e-9)


def direction(points):
    return math.degrees(math.atan2(points[0][1] - points[1][1], points[0][0] - points[1][0]))


def score(model, data, part='val', device=None, size=640):
    data = pathlib.Path(data)
    rifles = 0
    angles, offs = [], []
    for picture in sorted((data / 'images' / part).glob('*.jpg')):
        with Image.open(picture) as im:
            width, height = im.size
        truth = [(box, p) for box, p in marks(data / 'labels' / part / (picture.stem + '.txt'), width, height)
                 if p[0, 2] and p[1, 2]]
        rifles += len(truth)
        found = model.predict(str(picture), imgsz=size, conf=0.25, device=device, verbose=False)[0]
        if not len(found.boxes):
            continue
        boxes = found.boxes.xyxy.cpu().numpy()
        points = found.keypoints.xy.cpu().numpy()
        sure = found.keypoints.conf.cpu().numpy()
        taken = set()
        for box, p in truth:
            best = max((i for i in range(len(boxes)) if i not in taken), key=lambda i: overlap(box, boxes[i]), default=None)
            if best is None or overlap(box, boxes[best]) < 0.3 or min(sure[best][:2]) < SURE:
                continue
            taken.add(best)
            angles.append(abs((direction(points[best]) - direction(p[:, :2]) + 180) % 360 - 180))
            length = math.dist(p[0, :2], p[1, :2])
            offs.append(np.linalg.norm(points[best][:2] - p[:2, :2], axis=1).mean() / max(length, 1) * 100)
    n = len(angles)
    return dict(rifles=rifles, shown_percent=round(100 * n / max(rifles, 1), 1),
                within_10_percent=round(100 * sum(a <= 10 for a in angles) / max(n, 1), 1),
                median_angle=round(float(np.median(angles)), 1) if n else None,
                median_point_off_percent=round(float(np.median(offs)), 1) if n else None)


if __name__ == '__main__':
    from ultralytics import YOLO

    ap = argparse.ArgumentParser()
    ap.add_argument('model')
    ap.add_argument('data')
    ap.add_argument('--part', default='val')
    ap.add_argument('--size', type=int, default=640)  # longest side the model sees
    ap.add_argument('--device')  # mps, cpu, or 0 for the first NVIDIA card; left out, Ultralytics picks
    args = ap.parse_args()
    print(score(YOLO(args.model), args.data, args.part, args.device, args.size))
