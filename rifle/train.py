"""Trains a pose model for rifles and sabers, and writes the time of each epoch and the score of the plan to result.json.

The run goes to rifle/runs/NAME in the drill library.

usage: python train.py NAME --weights W --data DATA_FOLDER --device mps|cpu|0 [--epochs N] [--batch N] [--size N]
"""
import argparse
import csv
import json
import os
import pathlib
import sys
import time

# nothing is sent out and nothing is installed by itself
os.environ['YOLO_OFFLINE'] = 'true'
os.environ['YOLO_AUTOINSTALL'] = 'false'

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))

from ultralytics import YOLO  # noqa: E402

from paths import WORK  # noqa: E402
from score import score  # noqa: E402


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('name')
    ap.add_argument('--weights', required=True)
    ap.add_argument('--data', required=True)
    ap.add_argument('--device', required=True)
    ap.add_argument('--epochs', type=int, default=20)
    ap.add_argument('--batch', type=int, default=8)
    ap.add_argument('--size', type=int, default=640)  # longest side the model sees
    args = ap.parse_args()
    data = pathlib.Path(args.data).resolve()
    start = time.time()
    YOLO(args.weights).train(data=str(data / 'data.yaml'), epochs=args.epochs, imgsz=args.size, batch=args.batch, device=args.device,
                             seed=1, deterministic=True, degrees=180, amp=False, plots=False, workers=4, verbose=False,
                             project=str(WORK / 'runs'), name=args.name, exist_ok=True)
    seconds = time.time() - start
    run = WORK / 'runs' / args.name
    rows = [{k.strip(): v for k, v in r.items()} for r in csv.DictReader((run / 'results.csv').open())]
    done = [float(r['time']) for r in rows]
    steps = [b - a for a, b in zip(done, done[1:])]
    result = dict(name=args.name, device=args.device, weights=pathlib.Path(args.weights).name, epochs=args.epochs,
                  batch=args.batch, size=args.size, total_seconds=round(seconds), seconds_per_epoch=round(sorted(steps)[len(steps) // 2], 1) if steps else round(done[0], 1),
                  last={k: round(float(v), 4) for k, v in rows[-1].items() if 'mAP' in k or 'pose_loss' in k},
                  score=score(YOLO(str(run / 'weights' / 'last.pt')), data, 'val', args.device, args.size))
    (run / 'result.json').write_text(json.dumps(result, indent=1))
    print('RESULT', json.dumps(result))


if __name__ == '__main__':
    main()
