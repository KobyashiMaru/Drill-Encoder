# Known gaps

Read this before you call something a new bug. Each entry gives the evidence, so that a fix can start
from it. "Suspected" means read in the code but not seen on a phone. Most fixes change app behavior, so
they start with a plan ([workflow](workflow.md)). Delete an entry in the commit that fixes it; ids are not
used again.

## Wrong results

| Id | Gap | Evidence |
| --- | --- | --- |
| TD-3 | A joint without depth shows `(0, 0, 0)`, which looks like a real position at the camera. | Each detection creates new `Keypoint` objects with zeros. Later features need a way to tell "not measured" apart, which touches a contract. |
| TD-8 | Suspected: in 2D mode the skeleton is offset from the person. | `PreviewView` crops the image to fill the screen, and the overlay does not account for it. |
| TD-9 | A skewed image on phones whose camera rows have padding. Not known whether a supported phone has it. | `YuvToRgbConverter` copies the Y plane without looking at `rowStride`. Seen on the simulator with a made-up image, 64 px wide with 80-byte rows: 38 of 48 rows were wrong. |
| TD-17 | A joint just outside the right or bottom edge jumps to the left or top edge. | `PoseDecoder` takes every value from 1.0 up as pixels and divides it by 640. Both models give 0 to 1 and go slightly over: up to 1.0027 in one run. |

## Reliability

| Id | Gap | Evidence |
| --- | --- | --- |
| TD-4 | The menu offers "MiDaS", which does not exist. It runs the 2D mode. | `MainActivity.chooseCameraMethod` checks only for `ToF`. |
| TD-5 | A delegate that cannot take the model stops detection instead of falling back to the next one. | `Interpreter(model, options)` is outside the `try` in `YoloDetector`. |
| TD-16 | Each visit to the camera screen leaks an interpreter, an ARCore session and two threads. | `MainActivity` has no `onDestroy`. |
| TD-18 | The image converter throws when the image turns but keeps its pixel count, such as 640x480 to 480x640. No current camera setup does this. | `YuvToRgbConverter` compares only `pixelCount`. Seen on the simulator: "Cannot update allocation from bitmap, sizes mismatch". |
| TD-20 | After turning the phone on the start screen, both choices still show, but "Open Camera" is off and each menu offers only the last choice. Choosing it again turns the button on. | Turning makes `StartActivity` anew. Android restores the texts, which filters the menus, and `StartActivity.validateSelection` runs only on a tap. Seen on the simulator. |
| TD-14 | Depth errors other than "not ready yet" are invisible. | The `catch` around `acquireRawDepthImage16Bits` is empty. |

## Measurement

| Id | Gap | Evidence |
| --- | --- | --- |
| TD-6 | Trace sections stay open when a stage throws, which shifts the later sections in Perfetto. | `PipelineProfiler.end` is not in a `finally` for `ACQUIRE_CAMERA` and the YOLO stages. `ACQUIRE_CAMERA` throws at every start. |
| TD-7 | The `%` column of the profiler is misleading, and the thread labels are wrong in 2D mode. | Stages that skip frames are divided by the average of all frames. Phase D of the [IPS plan](plans/IPS_optimization_plan_v2.md). |
| TD-19 | The IPS label is rounded up: at 3 inferences per second it shows 4. | `IpsCounter` answers with the first inference after a full second and does not divide by the time that passed. Use the profiler for benchmarks. |

## Upkeep

| Id | Gap | Evidence |
| --- | --- | --- |
| TD-10 | Unused code: `ImageUtils.kt`, `get3DJointPositionWithProvidedDepth`, `calculateDistance`, `DisplayRotationHelper.getRotation`. | No callers. |
| TD-11 | `Person` and `Keypoint` are declared in the overlay's file, so the engine depends on a UI file for its types. | `OverlayView.kt` |
| TD-12 | RenderScript is deprecated. | `YuvToRgbConverter.kt` |
| TD-13 | The version on the start screen is typed by hand and can differ from `versionName`. | `activity_start.xml` |
| TD-15 | `MainActivity.kt` holds both pipelines in about 810 lines. Only the calculations in `FrameLogic.kt` have unit tests. The [device check](testing.md#device-check) covers 2D on a simulator, and 3D only on a phone. | |
