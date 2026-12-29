# Architecture

One app module, two activities, one process. `StartActivity` picks a model and a mode. `MainActivity`
runs the camera pipeline for that mode.

## Modes

| Menu choice | Pipeline | Output |
| --- | --- | --- |
| `ToF` | ARCore session with raw depth, drawn through OpenGL | 2D skeleton and 3D joints |
| `Pure Vision` | CameraX without depth, a joint model and a transformer ([pure vision](pure_vision.md)) | 2D skeleton and 8 joint angles of one person |

`MainActivity.chooseCameraMethod` starts `startARCoreSession` for `ToF` and `startPureVision` for anything
else. The model menu depends on the mode: four YOLO files for `ToF`, three solutions for `Pure Vision`.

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

In Pure-Vision mode two threads work at the same time. `PureVision` has both, and `MainActivity` only shows the result:

```text
PureVision.cameraExecutor           model thread of PureVision
  at most 15 pictures per second,
  if one of the two places is free:
  YUV to RGB
  whole picture or cut-out   ---->  PoseAngles.find or PoseAngles.measure
                                    joints back to the sensor image
                                    post to OverlayView -> main
  next cut-out  <-----------------  PoseAngles.cutOut
```

| Object | Used on |
| --- | --- |
| `BodyMeasureEngine`, ARCore `Session` and `Frame` | GL thread |
| `YoloDetector` | `processingExecutor` (ToF), model thread of `PureVision` |
| `PoseAngles` and its models | model thread of `PureVision`. Only `cutOut` is read by the camera thread |
| `YuvToRgbConverter`, its bitmap, `ImagePreparer` | `prepareExecutor` (ToF), `PureVision.cameraExecutor` |
| `OverlayView` and all other views, `IpsCounter` | main thread |

`YoloDetector`, `PoseAngles`, `ImagePreparer` and `BodyMeasureEngine` reuse buffers and have no locks. A second thread would corrupt
them. A `PreparedFrame` holds the input for the model and moves from thread to thread. `freeFrames` holds the ones that
nobody uses, so only one thread has each of them. Two are enough: one that is prepared, one in the model.

The model loads and closes on the thread that runs it. Until it is loaded, no picture is taken.

## Coordinate spaces

A keypoint passes through these spaces. Most past bugs came from mixing two of them.

| Space | Range | Where |
| --- | --- | --- |
| Model input, upright | 0..1 | Output of `YoloDetector.detect` |
| Cut-out | 0..1 of the part that the joint model sees | Pure Vision only. `CutOut` turns it into the next one |
| Upright picture | pixels | Pure Vision only: `Follow`, `JointWindow` |
| Sensor image (`IMAGE_NORMALIZED`) | 0..1 | After `Rotation.toCameraImage`. Input of `BodyMeasureEngine` |
| Intrinsics image | pixels, usually 640×480 | Unprojection |
| Depth image | pixels, 160×90 on a Pixel 8. Shows only the middle 75% of the picture's height | Depth lookup |
| View | 0..1 of the view | `OverlayView`, through `frame.transformCoordinates2d` (ToF) or `PreviewFit.toView` (Pure Vision) |
| Camera | meters | `x3d`, `y3d`, `z3d` |

## Module map

All in `android_app/app/src/main/java/com/example/drillencoder/`.

| File | Job |
| --- | --- |
| `StartActivity.kt` | Start screen: model and mode menus |
| `MainActivity.kt` | The ToF pipeline, the camera of Pure-Vision mode, loading screen, console, turning the buttons |
| `FrameLogic.kt` | Calculations of the frame loop: rotation, fit to the preview, warmup zones, IPS counter. Pure |
| `PureVision.kt` | The loop of Pure-Vision mode with its two threads and the gravity sensor ([pure vision](pure_vision.md)) |
| `PoseAngles.kt` | Models of Pure-Vision mode: finds and follows a person, joints, angles. On the model thread |
| `AngleMath.kt` | Calculations of Pure-Vision mode: cut-out, joints from heat maps, the last pictures, tilt, focal length. Pure |
| `Solution.kt` | The three solutions, their files, and which angles are sure enough to be shown. Pure |
| `YoloDetector.kt` | Runs a YOLO pose model ([inference](inference.md)) |
| `ModelRunner.kt` | One model file on the GPU or the CPU, for `YoloDetector` and `PoseAngles` |
| `ImagePreparer.kt` | Camera picture to model input: turn, stretch or cut out, 0..1 |
| `PoseDecoder.kt` | Model output to people: decoding and NMS. Pure |
| `BodyMeasureEngine.kt` | Unprojection to 3D ([depth](depth.md)) |
| `DepthSampler.kt` | Depth lookup: median and spiral search. Pure |
| `BodyDepth.kt` | Which depths of a person can be right ([depth](depth.md#which-depth-to-believe)). Pure |
| `OverlayView.kt` | Draws the skeleton and the angles. Also declares `Person` and `Keypoint` ([rendering](rendering.md)) |
| `YuvToRgbConverter.kt` | Camera YUV to RGB bitmap, with RenderScript |
| `BackgroundRenderer.kt` | Draws the ARCore camera texture |
| `DisplayRotationHelper.kt` | Tells ARCore about view size and display rotation |
| `ParticleView.kt` | Particle background of the start screen |
| `PipelineProfiler.kt` | Stage timings in debug builds ([profiling](profiling.md)) |

The engine files (`YoloDetector`, `ModelRunner`, `PoseAngles`, `PureVision`, `ImagePreparer`, `BodyMeasureEngine`, `PipelineProfiler`) do not import UI classes, so
that later features can use them without a camera screen. The pure files import nothing from Android or
ARCore, so that their tests run on the JVM. `scripts/check.py` enforces both.

## Downstream contracts

Scoring, segment analysis and video playback will build on these. A change needs the owner's approval.
`scripts/check.py` pins them.

- `Person(keypoints)` and `Keypoint(x, y, conf, x3d, y3d, z3d, depthError)`.
- `BodyMeasureEngine.get3DJointPosition` returns `{x, y, z}` in meters, or `null` when it cannot measure.
- Intent extras from `StartActivity` to `MainActivity`: `INFERENCE_METHOD` (`ToF` or `Pure Vision`) and `MODEL_TYPE` (name of a YOLO file, or title of a `Solution`).
  On 2026-12-30 the owner agreed to `Pure Vision` in place of `MiDaS`.

## Where the sections of skills.md went

`skills.md` was split on 2026-12-23. The last version: `git show eb61dba:skills.md`.

| Old section | Now |
| --- | --- |
| Domain Knowledge, ARCore Depth Pipeline, Camera / Intrinsics | [depth.md](depth.md) |
| YOLOv11-Pose Inference | [inference.md](inference.md) |
| YUV → RGB Conversion, Skeleton Rendering | [rendering.md](rendering.md) |
| Two Camera Modes, Module Layout & Threading | this file |
| Performance Patterns, Observability | [profiling.md](profiling.md) |
