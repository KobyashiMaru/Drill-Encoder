# Inference

This page is about YOLO. The other models of Pure-Vision mode: [pure vision](pure_vision.md).

`YoloDetector` turns a picture into a list of `Person`: `ImagePreparer` makes the input, the model runs, and
`PoseDecoder` reads the output. Code: `YoloDetector.kt`, `ImagePreparer.kt` and `PoseDecoder.kt` in
`android_app/app/src/main/java/com/example/drillencoder/`.

## Models

Four files in `app/src/main/assets/`, about 6 MB each. The start screen passes the name through `MODEL_TYPE`, and
`yolov11n-640` is the fallback.

| Name | Input | Candidates | Good for |
| --- | --- | --- | --- |
| `yolov11n-640` | 640×640 | 8400 | People far away |
| `yolov11n-416` | 416×416 | 3552 | Speed |
| `yolov26n-640` | 640×640 | 8400 | People far away |
| `yolov26n-416` | 416×416 | 3552 | Speed |

- One class (person), 17 COCO keypoints. The weights are the official ones from Ultralytics, under AGPL-3.0.
- Input: RGB, float, 0..1.
- Output: `[1, 56, candidates]`. Any other shape throws when the detector is made.
- The 56 values: 0 to 3 are the box (`cx, cy, w, h`), 4 is the score, and 5 to 55 are 17 × (`x, y, confidence`). All
  of them are 0..1 of the picture, never pixels.

### Export

`scripts/export_models.py` makes the files. Its header says what to install and where the weights are. It compares
each file with Ultralytics on the Mac. Four things in it look odd, and each one is there because the Pixel 8 needs it:

- **Attention as `BATCH_MATMUL`, both heads at once.** As `FULLY_CONNECTED` with two computed inputs, or one head at a
  time, the GPU gives a wrong result without any error. The two models before 2026-12-23 had this fault.
- **A number of candidates that divides by 4 on every level.** With 169 on the last one, the first start of a 416
  model took 90 s, so it is filled up to 172. The fill scores 0.
- **The fill is multiplied by 0**, because the GPU ignores the fill value of a `PAD` and always takes 0.
- **YOLO26 without its built-in selection** ("end2end"), so both families share `PoseDecoder`.

The weights are stored with 16 bits. The GPU calculates with 16 bits anyway.

**After every new export, run `GpuResultTest` on a phone.** It compares the GPU with the CPU. A simulator cannot do it.

## Preparing the picture

`ImagePreparer.prepare` stretches the picture to the input size (no borders added), turns it upright, and writes RGB
from 0 to 1. The caller passes the rotation and never turns the bitmap itself. All buffers are used again.

In ToF mode the preparation runs on its own thread while the model works on the picture before
([threads](architecture.md#data-flow-and-threads)). `YoloDetector.detect` with a bitmap does both in sequence, for
tests.

`ImagePreparer.prepareCutOut` cuts out a part instead, enlarges it, and fills what lies outside of the picture with one gray value. The joint models of
[Pure-Vision mode](pure_vision.md) need that.

## Hardware

`ModelRunner` tries the GPU, and takes the CPU with 4 threads if anything fails until the interpreter is built.
`hardware` says which one it is. The log has it too, under the tag `ModelRunner` ("yolov11n-640.tflite runs on the GPU"), and so has the
message after loading.

- **First start:** the GPU driver compiles the model, which takes 3 to 8 s. The result is kept in the app's code
  cache, and later starts take less than a second. Android empties that cache with each app update.
- **Loading** runs on the thread that will use the model. The preview is there from the start, the skeleton follows.
- **NNAPI is gone.** On the Pixel 8 it ran 521 of 531 operations on the CPU, and the app did not notice.

## Post-processing

In `PoseDecoder.decode`:

- A candidate needs a score above 0.3. NMS then removes boxes that overlap a better one by more than
  0.5 IoU.
- Keypoints come out as the model gives them. They can lie slightly outside 0..1.
- Consumers apply their own keypoint confidence: 0.3 for depth, 0.5 for drawing in ToF mode, 0.3 in Pure-Vision mode.
