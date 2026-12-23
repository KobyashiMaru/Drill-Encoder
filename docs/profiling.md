# Profiling

`PipelineProfiler` times each stage and logs a summary every 60 frames. It runs in debug builds only
(`PipelineProfiler.ENABLED`). It also writes trace sections for Perfetto.

## Measure a run

Conditions change the numbers more than most code changes do. The Pixel 8 slows down about 2× within 60 to
90 s of inference, so:

- Start cold: 5 minutes of rest between runs. A 30 s run is enough to compare variants.
- Same scene, screen at 50% brightness, other apps closed, on-screen console closed.
- Note the model, the mode, and whether the phone was charging.

Start the capture **before** the app. The delegate is logged once, at startup.

```bash
adb logcat -c && adb logcat -s PipelineProfiler:D YoloDetector:D DrillEncoder:W > capture.log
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
| S4 | 2D | One person standing at 1.5 m | 60 s | Inference without depth |
| S5 | ToF | S2 with the on-screen console open | 30 s | Cost of the console |

## Read the result

- In ToF mode `FRAME_TOTAL` (GL thread) and `INFERENCE_TOTAL` run in parallel. IPS is about
  1000 / `INFERENCE_TOTAL`. In 2D mode everything is in sequence.
- Ignore the `%` column of the raw log ([TD-7](tech_debt.md)).
- A peak of more than 3× the average points to garbage collection, a sensor gap or driver scheduling.

| You see | Likely cause | Next |
| --- | --- | --- |
| `YOLO_INFERENCE` dominates (today: 230 to 600 ms) | The model probably runs on the CPU | IPS plan v2, phases A and B |
| `YOLO_PREPROCESS` above 10 ms (today: 25 to 55 ms) | `ImageProcessor` is rebuilt for each frame | IPS plan v2, phase C |
| `ACQUIRE_DEPTH` above 20 ms | The GL thread waits for the depth sensor | Acquire depth on another thread |
| `YUV_TO_RGB` above 10 ms | RenderScript on the GL thread | Matters only once inference is fast |
| `FRAME_TOTAL` is more than 10 ms above the sum of its stages | Something without a stage, often the wait for vsync | Perfetto |
| Depth `spiral` above 30% | Reflective surface, motion blur, keypoints at the body's edge | Scene and distance |
| Depth `fail` above 15% | No depth near the keypoint | Light, distance (0.5 to 3 m works best). Normal in the first seconds. [Search radius](depth.md) |

The plan: [IPS optimization v2](plans/IPS_optimization_plan_v2.md).

## Perfetto

Use it when the stages do not explain the time. In Android Studio: Profiler, the app's process, CPU,
System Trace, then 10 s of S2. Look at the GL thread and the inference thread:

- Running (green): work on the CPU. If `YOLO_INFERENCE` is green, the model is not on an accelerator.
- Uninterruptible sleep (orange): waiting for a driver, such as NNAPI, the GPU or the depth sensor.
- Runnable (yellow): waiting for a free core.

A binder call of more than 20 ms in `SESSION_UPDATE` is ARCore itself. The app cannot fix it.

## Rules for the frame loop

- Reuse buffers. New objects per frame lead to garbage collection pauses.
- Return early in fallback paths.
- Log a delegate change with its reason.
