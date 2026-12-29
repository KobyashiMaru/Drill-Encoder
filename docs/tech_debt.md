# Known gaps

Read this before you call something a new bug. Each entry gives the evidence, so that a fix can start
from it. "Suspected" means read in the code but not seen on a phone. Most fixes change app behavior, so
they start with a plan ([workflow](workflow.md)). Delete an entry in the commit that fixes it; ids are not
used again.

## Wrong results

| Id | Gap | Evidence |
| --- | --- | --- |
| TD-3 | A joint without depth shows `(0, 0, 0)`, which looks like a real position at the camera. | Each detection creates new `Keypoint` objects with zeros. More common since the app drops depth that it does not trust ([depth](depth.md#which-depth-to-believe)). Later features need a way to tell "not measured" apart, which touches a contract. |
| TD-9 | A skewed image on phones whose camera rows have padding. Not known whether a supported phone has it. | `YuvToRgbConverter` copies the Y plane without looking at `rowStride`. Seen on the simulator with a made-up image, 64 px wide with 80-byte rows: 38 of 48 rows were wrong. |
| TD-21 | 3D gives no depth while the phone stands still, for example on a tripod. About 1 s after it stops, every joint is `(0, 0, 0)`, and the app does not say why. | A Pixel 8 gets its depth from movement, see [depth](depth.md#the-phone-has-to-move). Seen on a Pixel 8: 100% of the lookups failed for 60 s, and on a stand ARCore repeated one depth image for 30 s. Moved fast, it gives depth that it does not trust, and 4% of the joints kept theirs. Drills filmed from a stand need a phone with a depth sensor, or [Pure-Vision mode](pure_vision.md). |
| TD-27 | While the phone moves, the skeleton is 10 to 20 px (of 640) away from where the body is in the depth image. | It comes from a picture that is about 100 ms older. In a test a skeleton of the same age did not lower the large errors. In a later recording (2026-12-24) it did matter: while the phone turned, some skeletons landed on a shelf beside the person and got its distance, 0.9 m instead of about 6 m. The app now [drops these](depth.md#which-depth-to-believe), but not a skeleton that lands on something at a similar distance. |
| TD-28 | A person who sits or stands behind another one sometimes gets the distance of the one in front. | Joints of the hidden parts land on the person in front. In a recording from 2026-12-24 the person behind was 2.6 to 4.1 m away, and 42 of 325 distances were more than 0.5 m off. Of the 30 that could be compared, 21 were the distance of the person in front. The check by [size](depth.md#which-depth-to-believe) cannot notice it, because 2.9 m instead of 3.7 m is within its limits. |
| TD-29 | ARCore can lose its motion at the start and still report `TRACKING`. Then there is no 3D, and the app does not say why. | Seen once on a Pixel 8 on 2026-12-24: it placed a phone that stayed in one place up to 39 m away for 18 s, and the first trusted depth came after 42 s. The depth was 18 m for a person at about 2.3 m, but rated near 0, so the app [dropped it](depth.md#which-depth-to-believe). The cause is not known. Moving to another place helped. |
| TD-30 | In a group, Pure-Vision mode follows one person, and can change to another when two cross. | The cut-out follows the joints of the picture before. Nothing compares the people. |
| TD-31 | Pure-Vision mode assumes that the phone is 1.3 m high, and does not ask. | `PoseAngles.PHONE_HEIGHT`. In the [new training](reports/RETRAIN_2026-12-28.md) a height that was 30% wrong cost about 1 point. |

## Reliability

| Id | Gap | Evidence |
| --- | --- | --- |
| TD-16 | Each visit to the camera screen leaks an ARCore session. | `MainActivity.onDestroy` closes the model and the threads, but not the session. The `GLSurfaceView` still draws from it ([TD-23](#reliability)), so closing it needs that fixed first. |
| TD-18 | The image converter throws when the image turns but keeps its pixel count, such as 640x480 to 480x640. No current camera setup does this. | `YuvToRgbConverter` compares only `pixelCount`. Seen on the simulator: "Cannot update allocation from bitmap, sizes mismatch". |
| TD-22 | In ToF mode the screen turns off during a drill, and the camera stops. | Only Pure-Vision mode sets `FLAG_KEEP_SCREEN_ON`. Seen on a Pixel 8 with a timeout of 60 s. |
| TD-23 | Leaving 3D mode (home, screen lock) writes `SessionPausedException` to the log. 3D works again on return. | `MainActivity.onPause` pauses the ARCore session but not the `GLSurfaceView`, which goes on drawing. Seen on a Pixel 8. |
| TD-14 | Depth errors other than "not ready yet" are invisible. | The `catch` around `acquireRawDepthImage16Bits` is empty. |
| TD-33 | The start screen does not fit in landscape: the Open Camera button covers the menus. | `StartActivity` turns with the phone, but `activity_start.xml` is made for portrait. Seen on 2026-12-30, and v0.2.0 has it too. Hold the phone upright on this screen. |

## Measurement

| Id | Gap | Evidence |
| --- | --- | --- |
| TD-6 | Trace sections stay open when a stage throws, which shifts the later sections in Perfetto. | `PipelineProfiler.end` is not in a `finally` for `SESSION_UPDATE` and the depth and overlay stages. `SESSION_UPDATE` throws when the app is left ([TD-23](#reliability)). |
| TD-7 | The `%` column of the profiler is misleading, and the thread labels are those of ToF mode. | Stages that skip frames are divided by the average of all frames. Phase D of the [IPS plan](plans/IPS_optimization_plan_v2.md). |
| TD-19 | The IPS label is rounded up: at 3 inferences per second it shows 4. | `IpsCounter` answers with the first inference after a full second and does not divide by the time that passed. Use the profiler for benchmarks. |
| TD-32 | Pure-Vision mode of v0.3.0 was never measured on a phone: speed, heat and battery in the app. Small HRNet and YOLO also lack the phone part of the [model benchmark](model_benchmark.md) with their new transformers. | No phone was at hand, and the owner decided on 2026-12-30 to release after the tests on the simulator. What is known: the same three joint model files ran on the GPU of a Pixel 8 in the [test app](benchmarks.md#joint-angles-in-a-test-app) with 20 IPS or more over 10 minutes, and the app needs 15. Next: `python3 scripts/model_bench.py small-hrnet-transformer-2 yolo-transformer-2 --phone`, then 10 minutes in the app. |

## Upkeep

| Id | Gap | Evidence |
| --- | --- | --- |
| TD-10 | Unused code: `get3DJointPositionWithProvidedDepth`, `calculateDistance`, `DisplayRotationHelper.getRotation`. | No callers. |
| TD-11 | `Person` and `Keypoint` are declared in the overlay's file, so the engine depends on a UI file for its types. | `OverlayView.kt` |
| TD-12 | RenderScript is deprecated. | `YuvToRgbConverter.kt` |
| TD-13 | The version on the start screen is typed by hand and can differ from `versionName`. | `activity_start.xml` |
| TD-15 | `MainActivity.kt` holds the whole ToF pipeline in about 870 lines. Only the calculations in `FrameLogic.kt` have unit tests. The [device check](testing.md#device-check) covers ToF mode only on a phone. | Pure-Vision mode shows the other way: its loop is in `PureVision.kt` and has tests. |
