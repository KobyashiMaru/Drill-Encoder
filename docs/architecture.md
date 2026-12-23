# Architecture

One app module, two activities, one process. `StartActivity` picks a model and a mode. `MainActivity`
runs the camera pipeline for that mode.

## Modes

| Menu choice | Pipeline | Output |
| --- | --- | --- |
| `ToF` | ARCore session with raw depth, drawn through OpenGL | 2D skeleton and 3D joints |
| `MiDaS` | None yet. It falls through to the 2D pipeline: CameraX, no depth ([TD-4](tech_debt.md)) | 2D skeleton only |

`MainActivity.chooseCameraMethod` starts `startARCoreSession` for `ToF` and `startCamera` for anything
else.

## Data flow and threads

In ToF mode three threads work at the same time, each on another picture. So the number of inferences per second (IPS)
is about 1 / the slowest of the three, and never more than the 30 pictures per second that ARCore gives.

```text
GL thread, each frame                prepareExecutor               processingExecutor
  session.update, draw the image
  if a detection is ready:
    acquire depth and its confidence
    BodyMeasureEngine: 2D to 3D
    keypoints to view coordinates
    post to OverlayView -> main
  if the picture is new and one of
  the two PreparedFrames is free:
    acquire the camera image  ---->  YUV to RGB
                                     ImagePreparer.prepare  ---->  YoloDetector.detect
                                                                   keypoints back to the sensor image
  pendingDetection  <------------------------------------------    hand over, free the PreparedFrame
```

In 2D mode the CameraX `cameraExecutor` runs every step in sequence, then posts to the main thread.

| Object | Used on |
| --- | --- |
| `BodyMeasureEngine`, ARCore `Session` and `Frame` | GL thread |
| `YoloDetector` | `processingExecutor` (ToF), `cameraExecutor` (2D) |
| `YuvToRgbConverter`, `bitmapBuffer`, `ImagePreparer` | `prepareExecutor` (ToF), `cameraExecutor` (2D) |
| `OverlayView` and all other views, `IpsCounter` | main thread |

`YoloDetector`, `ImagePreparer` and `BodyMeasureEngine` reuse buffers and have no locks. A second thread would corrupt
them. A `PreparedFrame` holds the input for the model and moves from thread to thread. `freeFrames` holds the ones that
nobody uses, so only one thread has each of them. Two are enough: one that is prepared, one in the model.

The model loads and closes on the thread that runs it. Until it is loaded, no picture is taken.

## Coordinate spaces

A keypoint passes through these spaces. Most past bugs came from mixing two of them.

| Space | Range | Where |
| --- | --- | --- |
| Model input, upright | 0..1 | Output of `YoloDetector.detect` |
| Sensor image (`IMAGE_NORMALIZED`) | 0..1 | After `Rotation.toCameraImage`. Input of `BodyMeasureEngine` |
| Intrinsics image | pixels, usually 640×480 | Unprojection |
| Depth image | pixels, 160×90 on a Pixel 8. Shows only the middle 75% of the picture's height | Depth lookup |
| View | 0..1 of the view | `OverlayView`, through `frame.transformCoordinates2d` |
| Camera | meters | `x3d`, `y3d`, `z3d` |

## Module map

All in `android_app/app/src/main/java/com/example/drillencoder/`.

| File | Job |
| --- | --- |
| `StartActivity.kt` | Start screen: model and mode menus |
| `MainActivity.kt` | Both camera pipelines, loading screen, console, turning the buttons |
| `FrameLogic.kt` | Calculations of the frame loop: rotation, warmup zones, IPS counter. Pure |
| `YoloDetector.kt` | Runs the model on the GPU or the CPU ([inference](inference.md)) |
| `ImagePreparer.kt` | Camera picture to model input: turn, stretch, 0..1 |
| `PoseDecoder.kt` | Model output to people: decoding and NMS. Pure |
| `BodyMeasureEngine.kt` | Unprojection to 3D ([depth](depth.md)) |
| `DepthSampler.kt` | Depth lookup: median and spiral search. Pure |
| `BodyDepth.kt` | Which depths of a person can be right ([depth](depth.md#which-depth-to-believe)). Pure |
| `OverlayView.kt` | Draws the skeleton. Also declares `Person` and `Keypoint` ([rendering](rendering.md)) |
| `YuvToRgbConverter.kt` | Camera YUV to RGB bitmap, with RenderScript |
| `BackgroundRenderer.kt` | Draws the ARCore camera texture |
| `DisplayRotationHelper.kt` | Tells ARCore about view size and display rotation |
| `ParticleView.kt` | Particle background of the start screen |
| `PipelineProfiler.kt` | Stage timings in debug builds ([profiling](profiling.md)) |

The engine files (`YoloDetector`, `ImagePreparer`, `BodyMeasureEngine`, `PipelineProfiler`) do not import UI classes, so
that later features can use them without a camera screen. The pure files import nothing from Android or
ARCore, so that their tests run on the JVM. `scripts/check.py` enforces both.

## Downstream contracts

Scoring, segment analysis and video playback will build on these. A change needs the owner's approval.
`scripts/check.py` pins them.

- `Person(keypoints)` and `Keypoint(x, y, conf, x3d, y3d, z3d, depthError)`.
- `BodyMeasureEngine.get3DJointPosition` returns `{x, y, z}` in meters, or `null` when it cannot measure.
- Intent extras from `StartActivity` to `MainActivity`: `INFERENCE_METHOD` and `MODEL_TYPE`.

## Where the sections of skills.md went

`skills.md` was split on 2026-12-23. The last version: `git show eb61dba:skills.md`.

| Old section | Now |
| --- | --- |
| Domain Knowledge, ARCore Depth Pipeline, Camera / Intrinsics | [depth.md](depth.md) |
| YOLOv11-Pose Inference | [inference.md](inference.md) |
| YUV → RGB Conversion, Skeleton Rendering | [rendering.md](rendering.md) |
| Two Camera Modes, Module Layout & Threading | this file |
| Performance Patterns, Observability | [profiling.md](profiling.md) |
