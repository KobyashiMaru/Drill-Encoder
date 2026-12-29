# Profiling

`PipelineProfiler` times each stage and logs a summary every 60 frames. It runs in debug builds only
(`PipelineProfiler.ENABLED`). It also writes trace sections for Perfetto.

## Measure a run

Conditions change the numbers more than most code changes do. The Pixel 8 slows down about 2× within 60 to
90 s of inference, so:

- Start every run at the same temperature: the battery within 0.3 °C of the first run, the skin sensor within 0.4 °C, and
  thermal status 0. A fixed rest does not ensure that. The battery alone is not enough, because it lags: in one run of
  40 s the skin sensor rose from 36.9 to 41.4 °C while the battery fell from 36.8 to 36.4 °C.
- A 30 s run is enough to compare variants.
- Same scene, screen at 50% brightness, other apps closed, on-screen console closed.
- Note the model, the mode, both temperatures at the start, and whether the phone was charging.

```bash
adb shell dumpsys battery | grep temperature                                  # 365 is 36.5 °C
adb shell dumpsys thermalservice | grep -E "Thermal Status|VIRTUAL-SKIN,"      # below "Current temperatures"
```

Start the capture **before** the app. The model and its hardware are logged once, at startup.

```bash
adb logcat -c && adb logcat -s PipelineProfiler:D ModelRunner:D DrillEncoder:W > capture.log
```

The tag of `MainActivity` is `DrillEncoder`. Then:

```bash
python3 scripts/profile_summary.py capture.log
```

Add the result to [benchmarks](benchmarks.md).

| Scenario | Mode | Scene | Length | Shows |
| --- | --- | --- | --- | --- |
| S1 | ToF | Empty room | 60 s | Cost of the GL thread and depth |
| S2 | ToF | One person standing at 1.5 m | 60 s | Normal load |
| S3 | ToF | One person walking | 30 s | Depth misses |
| S4 | Pure Vision | One person moving, in full view | 10 min | Speed and heat of a whole practice |
| S5 | ToF | S2 with the on-screen console open | 30 s | Cost of the console |

## Read the result

- In ToF mode `FRAME_TOTAL`, `YUV_TO_RGB` + `YOLO_PREPROCESS`, and `INFERENCE_TOTAL` run at the same time. IPS is about
  1000 / the longest of the three, and at most 30, the rate of the ARCore camera. In Pure-Vision mode
  `FRAME_TOTAL` (conversion and cut-out) and `INFERENCE_TOTAL` run at the same time, and the app takes at most 15 pictures per second.
- Ignore the `%` column of the raw log ([TD-7](tech_debt.md)).
- A peak of more than 3× the average points to garbage collection, a sensor gap or driver scheduling.

| You see | Likely cause | Next |
| --- | --- | --- |
| `YOLO_INFERENCE` above 100 ms | The model runs on the CPU | The log line of `ModelRunner` with the reason |
| `JOINT_INFERENCE` above 60 ms | The joint model runs on the CPU, or the phone is hot | The log line of `ModelRunner` |
| `YOLO_PREPROCESS` above 15 ms | A slow core, or something in `ImagePreparer` that is made anew for each picture | Perfetto |
| `ACQUIRE_DEPTH` above 20 ms | The GL thread waits for the depth sensor | Acquire depth on another thread |
| `YUV_TO_RGB` + `YOLO_PREPROCESS` above `INFERENCE_TOTAL` | Preparing the picture holds the model up | A faster conversion ([TD-12](tech_debt.md)) |
| `FRAME_TOTAL` is more than 10 ms above the sum of its stages | Something without a stage, often the wait for vsync | Perfetto |
| Depth `kept` far below 100% although `fail` is low | ARCore does not trust its depth: the phone started to move just now or moves fast | Movement of the phone, [depth](depth.md#which-depth-to-believe) |
| Depth `old` above 0% | The share of people whose depth was measured more than 1 s ago, so they got none. The phone is still, or ARCore lost track | Movement of the phone, [depth](depth.md#the-phone-has-to-move) |
| Depth `size` above 0% | The share of people whose distance did not match their size in the picture, so they got none. Something close covers the joints, the phone turns, or no part of the body is visible that can be measured | The scene, [depth](depth.md#which-depth-to-believe) |
| Depth `spread` above 2 m | Joints of one person got depth from somewhere else. `BodyDepth` should prevent it | A bug, not the scene |
| Depth `spiral` above 30% | Reflective surface, motion blur, keypoints at the body's edge | Scene and distance |
| Depth `fail` above 15% | No depth near the keypoint | Light, distance (0.5 to 3 m works best). Normal in the first seconds. [Search radius](depth.md) |

The plan: [IPS v3](plans/EXECUTION_PLAN_IPS_V3.md).

## Perfetto

Use it when the stages do not explain the time. In Android Studio: Profiler, the app's process, CPU,
System Trace, then 10 s of S2. Look at the GL thread and the two worker threads:

- Running (green): work on the CPU. If `YOLO_INFERENCE` is green, the model is not on the GPU.
- Uninterruptible sleep (orange): waiting for a driver, such as the GPU or the depth sensor.
- Runnable (yellow): waiting for a free core.

A binder call of more than 20 ms in `SESSION_UPDATE` is ARCore itself. The app cannot fix it.

## Rules for the frame loop

- Reuse buffers. New objects per frame lead to garbage collection pauses.
- Return early in fallback paths.
- Log it with the reason when the model moves to other hardware.
