# Pipeline Profiling Guide

**Device**: Google Pixel 8 (Android 14)
**App version**: v0.1.1 (IPS_improvement_dev branch)
**Last updated**: 2026-05-16

This guide covers how to run the profiling instrumentation added in
`profiling_instrumentation_plan.md` and how to interpret the results.
It is the reference for every IPS-related analysis session.

---

## 1. Prerequisites

- `PROFILING_ENABLED = BuildConfig.DEBUG` → always active on debug builds.
- `adb` connected (`adb devices` shows the Pixel 8 as `device`).
- Android Studio 2023.1+ for Perfetto trace (optional, Phase 2).

---

## 2. Standard test scenarios

Run **each scenario** separately. The output file name encodes the scenario.

| ID | Mode | Subject | Duration | What it tells you |
|---|---|---|---|---|
| S1 | ToF | Empty room (no person) | 60 s | Baseline GL overhead, depth acquisition cost |
| S2 | ToF | 1 person, static, 1.5 m | 60 s | Full pipeline under normal load |
| S3 | ToF | 1 person, walking | 30 s | Spiral hit rate, jitter in ACQUIRE_DEPTH |
| S4 | 2D | 1 person, static, 1.5 m | 60 s | Compare YOLO_INFERENCE latency without depth fuse |
| S5 | ToF | Console log panel **open** | 30 s | Quantify console-log overhead on IPS |

Always run with:
- Screen brightness at 50% (consistent thermal).
- App just launched (allow 10 s warmup before logging).
- Background apps cleared.

---

## 3. Logcat capture

### Minimal (just the profiler)

```bash
# Clear previous log, then stream only profiler output
adb logcat -c
adb logcat -s PipelineProfiler:D YoloDetector:W MainActivity:W
```

### Full capture to file (recommended)

```bash
# Terminal 1: stream to screen for live monitoring
adb logcat -s PipelineProfiler:D

# Terminal 2: capture everything to file for later review
adb logcat > logs/pixel8_s2_tof_static_$(date +%Y%m%d_%H%M).log
```

Stop with `Ctrl-C` when scenario ends.

---

## 4. Reading the logcat summary

The profiler prints one block every 60 frames (~7 s at 8 IPS, ~2 s at 30 IPS).

```
===== Pipeline Stats (60 frames, IPS=8.3, Pixel 8) =====
FRAME_TOTAL          avg=120ms  max=185ms  [GL thread]
  SESSION_UPDATE       avg= 12ms  max= 25ms  ( 10%)
  ACQUIRE_DEPTH        avg= 28ms  max= 68ms  ( 23%)
  DEPTH_FUSE           avg=  4ms  max=  8ms  (  3%)
  COORD_TRANSFORM      avg=  1ms  max=  2ms  (  1%)
  OVERLAY_POST         avg=  1ms  max=  3ms  (  1%)
  ACQUIRE_CAMERA       avg=  3ms  max=  6ms  (  3%)
  YUV_TO_RGB           avg= 14ms  max= 22ms  ( 12%)
INFERENCE_TOTAL      avg=118ms  max=172ms  [bgExec thread]
  YOLO_PREPROCESS      avg=  7ms  max= 12ms  (  6%)
  YOLO_INFERENCE       avg= 98ms  max=145ms  ( 83%)
  YOLO_POSTPROCESS     avg=  5ms  max=  9ms  (  4%)
  KEYPOINT_UNROTATE    avg=  1ms  max=  2ms  (  1%)
Depth: median=76%  spiral=20%  fail=4%
NOTE: GL and bgExec overlap — IPS ≈ 1 / max(FRAME_TOTAL, INFERENCE_TOTAL)
```

**Key relationships:**

- `%` values are each stage's avg / FRAME_TOTAL or INFERENCE_TOTAL avg respectively.
- The GL thread and bgExec thread run **concurrently**. The IPS upper bound is
  `1000 / max(avg FRAME_TOTAL, avg INFERENCE_TOTAL)` ms.
- If `max > 3× avg` for any stage, there is a spike source (e.g. GC pause, ToF sensor
  miss, NNAPI scheduling jitter).

---

## 5. Diagnosis decision tree

### 5.1 — Who is the bottleneck?

```
Is INFERENCE_TOTAL > FRAME_TOTAL by > 20%?
├── YES → YOLO is the rate-limiter. IPS = 1 / YOLO_latency.
│         Go to §5.2.
└── NO  → GL thread is pacing the pipeline.
          Look at which GL stage dominates. Go to §5.3.
```

### 5.2 — YOLO-bound

```
YOLO_INFERENCE avg > 80 ms (on Pixel 8)?
├── YES + delegate log says "NNAPI" → Check NNAPI op coverage.
│         Run: adb logcat -s YoloDetector:D | grep "delegate\|fallback"
│         If "fallback to CPU" appears, GPU is a better choice here.
│         → Optimization: IPS_optimization_plan.md Phase 2 (delegate order + FP16).
│
├── YES + delegate log says "GPU" → Try FP16 model (best_float16.tflite).
│         → Optimization: IPS_optimization_plan.md Phase 2 (FP16) + Phase 1 (buffer reuse).
│
└── YOLO_INFERENCE avg < 50 ms → YOLO is fast but YOLO_PREPROCESS is high?
          YOLO_PREPROCESS > 10 ms → ImageProcessor rebuilt every frame (known issue).
          → Optimization: IPS_optimization_plan.md Phase 1 (hoist ImageProcessor).
```

### 5.3 — GL-bound

```
ACQUIRE_DEPTH high (avg > 20 ms) or max spikes > 60 ms?
├── YES → ToF sensor frame rate is pacing the GL thread (~5–15 Hz on Pixel 8).
│         Depth acquisition is synchronous — it blocks until ToF hardware delivers.
│         If avg > 30 ms, consider decoupling: acquire depth on a separate producer
│         thread. → Optimization: new sub-track (depth pipeline decoupling).
│
YUV_TO_RGB avg > 10 ms?
├── YES → RenderScript on GL thread is hurting frame pacing.
│         → Optimization: IPS_optimization_plan.md Phase 3 (YUV-direct path).
│         Also consider: move YUV→RGB into processingExecutor (off GL thread).
│
FRAME_TOTAL ≫ sum-of-stages (gap > 10 ms)?
└── YES → The GL thread is blocked on something NOT instrumented.
          Most likely: vsync wait inside backgroundRenderer.draw(), or
          the EGL swap. → Go to §6 (Perfetto trace) to see GL thread state.
```

### 5.4 — Depth quality

```
spiral > 30%?
└── YES → Keypoint pixels frequently fall on invalid depth pixels.
          Could be: reflective surfaces, rapid motion blur, keypoint at edge.
          Not directly an IPS problem but inflates DEPTH_FUSE time.

fail > 15%?
└── YES → Many keypoints completely missing depth.
          Check scene lighting and distance to subject (optimal: 0.5–3 m for Pixel 8 ToF).
```

---

## 6. Perfetto trace (Phase 2 — Android Studio)

Use when logcat shows a large unexplained gap (§5.3, last branch) or when you want
to confirm thread state (Running vs Blocked on driver).

### Capture steps

1. Open Android Studio → **View → Tool Windows → App Inspection** (or **Profiler**).
2. Select the connected Pixel 8 and the `com.example.drillencoder` process.
3. Click **CPU** → **Record** → choose **System Trace (Perfetto)**.
4. In the app: run scenario S2 for 10 seconds.
5. Click **Stop**. Wait for trace to load.

### What to look at

- **Find the GL thread** (named `GLThread` or similar in the trace).
- Expand it → you will see the custom stage bars: `FRAME_TOTAL`, `YOLO_INFERENCE`, etc.
- **Thread state colours**:
  - Green = Running on CPU
  - Yellow = Runnable (wants CPU, waiting for scheduler)
  - Grey = Sleeping (voluntarily, e.g. waiting on `wait()`)
  - Orange = Uninterruptible Sleep (blocked on kernel I/O or driver — this is the tell-tale for "stuck in NNAPI driver" or "stuck waiting for ToF frame")

- **YOLO_INFERENCE is orange** → NNAPI/GPU driver is doing real work but GL thread sees it
  as blocking. The inference is not truly on CPU — check if delegate correctly offloads.
- **ACQUIRE_DEPTH is orange** → The GL thread is blocked in a kernel ToF driver call.
  This confirms ToF sensor pacing the pipeline, not a software bug.

### Binder transactions

In the Perfetto trace, enable "Binder" rows. A binder call during `SESSION_UPDATE` or
`ACQUIRE_DEPTH` lasting > 20 ms indicates ARCore IPC latency. Not fixable in app code.

---

## 7. Baseline recording template

Fill this in after each measurement run and commit to `exec_docs/`:

```
Device:          Google Pixel 8
Android version: 14 (API 34)
App version:     0.1.1
Branch:          IPS_improvement_dev
Date:            YYYY-MM-DD
Build:           debug / release
Console log:     open / closed

Scenario S1 — ToF, empty:
  IPS (stable avg):
  FRAME_TOTAL avg/max:
  INFERENCE_TOTAL avg/max:
  Dominant stage:

Scenario S2 — ToF, 1 person static 1.5 m:
  IPS (stable avg):
  FRAME_TOTAL avg/max:
  ACQUIRE_DEPTH avg/max:
  YUV_TO_RGB avg/max:
  INFERENCE_TOTAL avg/max:
  YOLO_INFERENCE avg/max:
  YOLO_PREPROCESS avg/max:
  Depth: median% / spiral% / fail%:
  Primary bottleneck:

Scenario S3 — ToF, 1 person walking:
  IPS (stable avg):
  Spiral hit rate change vs S2:
  ACQUIRE_DEPTH max spike:

Scenario S4 — 2D, 1 person static 1.5 m:
  IPS (stable avg):
  YOLO_INFERENCE avg/max:
  YUV_TO_RGB avg/max:
  Bottleneck:

Scenario S5 — ToF, console open:
  IPS vs S2 delta:
```

---

## 8. After baseline — recommended next steps

| If you observe | Recommended IPS_optimization_plan.md phase to run next |
|---|---|
| YOLO_INFERENCE > 80 ms, delegate = NNAPI | Phase 2 (reorder delegate, FP16) |
| YOLO_PREPROCESS > 8 ms | Phase 1 (hoist ImageProcessor, pre-alloc buffers) |
| YUV_TO_RGB > 10 ms | Phase 3 (YUV-direct path) |
| ACQUIRE_DEPTH avg > 25 ms | New sub-track: depth decoupled producer thread |
| FRAME_TOTAL ≈ INFERENCE_TOTAL (no gap) | Phase 4 (double-buffer pipeline) — reduces YUV blocking GL |
| spiral > 30% consistently | Scene/distance tuning or spiral radius reduction |
| YOLO_INFERENCE < 30 ms, IPS still low | Profile OVERLAY_POST or check UI thread contention |
