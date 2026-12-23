# Inference

`YoloDetector` turns a bitmap into a list of `Person`, with `PoseDecoder` for the last step. Code:
`YoloDetector.kt` and `PoseDecoder.kt` in `android_app/app/src/main/java/com/example/drillencoder/`.

## Model

- YOLOv11n-Pose, one class (person), 17 COCO keypoints. Two exports in `app/src/main/assets/`:
  `best_float32.tflite` and `best_float16.tflite`. The start screen picks one through `MODEL_TYPE`, and
  FP32 is the fallback.
- Input: 640×640 RGB, float, 0..1.
- Output: `[1, 56, 8400]`, or `[1, 8400, 56]` depending on the export. `detect` transposes the second
  form. Any other shape throws.
- Each of the 8,400 candidates has 56 values: 0 to 3 are the box (`cx, cy, w, h`), 4 is the score, and 5
  to 55 are 17 × (`x, y, confidence`).

## Preprocessing

Resize to 640×640, rotate by `Rot90Op(-rotation / 90)`, then divide by 255. The resize stretches the
image; it does not add borders. The caller passes the rotation and never rotates the bitmap itself.

The `ImageProcessor` and the output arrays are built again for each frame. Phase C of the
[IPS plan](plans/IPS_optimization_plan_v2.md) removes that.

## Delegates

The order is NNAPI on Android 10 or newer, then GPU if `CompatibilityList` allows it, then CPU with 4
threads.

The fallback covers only the creation of the delegate object. The interpreter is built after it, outside
the `try`, so a delegate that cannot take the model fails the whole detector ([TD-5](tech_debt.md)). The
log line "Initialized using NNAPI" comes before that point too. It does not prove which hardware runs the
model, and the measured times suggest that it is the CPU.

## Post-processing

In `PoseDecoder.decode`:

- A candidate needs a score above 0.3. NMS then removes boxes that overlap a better one by more than
  0.5 IoU.
- Keypoints come out as 0..1. A raw value between 0 and 1 is taken as already normalized, and any other
  value is divided by 640. This covers both export variants.
- Consumers apply their own keypoint confidence: 0.3 for depth, 0.5 for drawing.
