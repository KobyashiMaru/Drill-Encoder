# IPS Profiling Instrumentation — Execution Plan

**Branch**: `IPS_improvement_dev`
**Device**: Google Pixel 8 (Android 14)
**Date**: 2026-05-16
**Scope**: Instrument-only. Zero runtime-behavior change. No optimization code in this plan.
**Relationship to existing plan**: This plan runs **before** `IPS_optimization_plan.md` Phase 0.
Its output feeds Phase 0 baseline numbers and determines which of Phases 1–8 to prioritize.

**Pre-instrumentation baseline (user-observed, Pixel 8)**:

- ToF mode: ~3–4 IPS (stable, post-warmup)
- 2D mode: TBD (measure in Phase 0)

**Deferred decisions**:

- `getSpiralDepth` redundant `getSmoothedDepth` call (`BodyMeasureEngine.kt:166`): tracked,
  deferred to `IPS_optimization_plan.md` Phase 7 (quick wins). No fix in this plan.
- `profiling_guide.md` baseline template: will be filled in after Phase 0 measurement runs.

---

## Architectural findings from code review

Reading the actual code revealed several facts that change how we interpret "thread stuck":

### ToF mode — two-thread design (already exists)

```
GL Thread (onDrawFrame)
├── session.update()                            ← ARCore acquires camera+depth from hardware
├── backgroundRenderer.draw()                   ← render camera texture
├── [consume pendingDetection from prev frame]
│   ├── acquireRawDepthImage16Bits()            ← ToF image acquisition
│   ├── depth fuse loop (17 kpts × N persons)  ← BodyMeasureEngine.get3DJointPosition
│   ├── coord transform loop                   ← frame.transformCoordinates2d
│   └── runOnUiThread { overlayView.setResults + IPS++ }
└── [if new frame AND isProcessing == false]
    ├── acquireCameraImage()                    ← YUV camera frame
    ├── yuvConverter.yuvToRgb(...)              ← ** GL THREAD BLOCKED HERE **
    ├── cameraImage.close()
    └── processingExecutor.execute { ... }      ← kick off YOLO

processingExecutor (background, 1 thread)
├── yoloDetector.detect(bitmap, rotation)
│   ├── ImageProcessor.Builder().build()        ← ** REBUILT EVERY FRAME (allocation) **
│   ├── imageProcessor.process(tensorImage)     ← resize + rot90 + normalize
│   ├── interpreter.run(...)                    ← YOLO inference (NNAPI / GPU / CPU)
│   └── processOutput()                         ← anchor decode + NMS
├── inverse-rotation loop (17 kpts × N persons)
└── pendingDetection = unrotatedPersons         ← volatile handoff back to GL thread
```

### 2D mode — fully serial (single cameraExecutor thread)

```
cameraExecutor (ImageAnalysis callback)
├── yuvConverter.yuvToRgb(imageProxy, bitmapBuffer)
├── yoloDetector.detect(bitmapToProcess, rotationDegrees)
│   ├── ImageProcessor.Builder().build()        ← ** REBUILT EVERY FRAME **
│   ├── imageProcessor.process(tensorImage)
│   ├── interpreter.run(...)
│   └── processOutput()
└── runOnUiThread { overlayView.setResults + IPS++ }
```

### Critical observations (IPS-relevant)

1. **`isProcessing` flag is the IPS rate-limiter in ToF mode**: If YOLO on
   `processingExecutor` is still running when the next GL frame arrives, the GL thread
   skips submitting that frame (`MainActivity.kt:563`). `IPS = 1 / YOLO_latency`.
   The IPS counter increments when a completed detection is dispatched to UI — exactly
   what we want to measure.

2. **YUV→RGB runs on the GL thread** (`MainActivity.kt:574`), not the background thread.
   This blocks `backgroundRenderer.draw()` for the *next* frame during conversion.
   Estimated cost on Pixel 8: 5–15 ms.

3. **`ImageProcessor` is rebuilt every frame** in `YoloDetector.detect` (`YoloDetector.kt:70-73`).
   This allocates a new object chain on every inference call. `IPS_optimization_plan.md`
   Phase 1 already targets this.

4. **`getSpiralDepth` redundantly calls `getSmoothedDepth` again** at the top
   (`BodyMeasureEngine.kt:166`) — the parent `get3DJointPosition` already called it at
   `BodyMeasureEngine.kt:68`. Every spiral search does at least one extra 3×3 median scan.

5. **Frame timing in ToF mode is NOT a simple sum of stages**: the GL thread and
   `processingExecutor` run in parallel. Frame-to-frame wall time ≈ `max(GL_work, YOLO_latency)`.
   If `YOLO_latency > GL_work`, the pipeline is YOLO-bound and IPS ≈ 1/YOLO_latency.

---

## Implementation steps

### Step 1 — Add `buildConfig = true` to `app/build.gradle.kts`

**File**: [android_app/app/build.gradle.kts](../android_app/app/build.gradle.kts)

AGP 8.10.1 disables `BuildConfig` generation by default. Adding one line:

```kotlin
buildFeatures {
    viewBinding = true
    buildConfig = true    // ← add this
}
```

This gives us `BuildConfig.DEBUG` for automatic profiling on/off.

### Step 2 — Add `androidx.tracing` dependency

**File**: [android_app/app/build.gradle.kts](../android_app/app/build.gradle.kts)

```kotlin
implementation("androidx.tracing:tracing:1.2.0")
```

Used by Perfetto trace markers. `Trace.isEnabled()` returns `false` when no profiler is
attached — overhead is negligible (single native check).

### Step 3 — Create `PipelineProfiler.kt`

**New file**: `android_app/app/src/main/java/com/example/drillencoder/PipelineProfiler.kt`

Design constraints:
- **Zero GC on hot path**: all buffers pre-allocated (`LongArray`, no boxing).
- **Thread-safe reads**: GL thread and processingExecutor write to *separate* stage slots.
  No cross-thread contention except the print cycle.
- **Self-disabling**: `ENABLED = BuildConfig.DEBUG`. When false, `begin/end` return
  immediately (the JIT will optimize them out after a few frames).
- **Dual output**: same `begin/end` calls also invoke `Trace.beginSection/endSection`
  for Perfetto. No extra instrumentation points needed.

Stage enum:

| Stage | Owner thread | Description |
|---|---|---|
| `FRAME_TOTAL` | GL | Entire `onDrawFrame` |
| `SESSION_UPDATE` | GL | `session?.update()` |
| `ACQUIRE_DEPTH` | GL | `frame.acquireRawDepthImage16Bits()` |
| `DEPTH_FUSE` | GL | All `get3DJointPosition` calls for one frame |
| `COORD_TRANSFORM` | GL | `frame.transformCoordinates2d` loop |
| `OVERLAY_POST` | GL | `runOnUiThread { overlayView.setResults }` |
| `ACQUIRE_CAMERA` | GL | `frame.acquireCameraImage()` |
| `YUV_TO_RGB` | GL | `yuvConverter.yuvToRgb(...)` |
| `INFERENCE_TOTAL` | bgExec | Entire `processingExecutor.execute { }` block |
| `YOLO_PREPROCESS` | bgExec | `ImageProcessor.build() + process()` |
| `YOLO_INFERENCE` | bgExec | `interpreter.run(...)` |
| `YOLO_POSTPROCESS` | bgExec | `processOutput()` including NMS |
| `KEYPOINT_UNROTATE` | bgExec | Manual inverse-rotation loop |

Counters (not timers):

| Counter | Description |
|---|---|
| `DEPTH_MEDIAN_HIT` | `getSmoothedDepth` returned valid depth |
| `DEPTH_SPIRAL_HIT` | Fell through to `getSpiralDepth` and succeeded |
| `DEPTH_FAIL` | Both strategies failed (null returned) |

Ring buffer: `LongArray(WINDOW = 60)` per timed stage (stores elapsed nanoseconds).
Print cycle: every 60 calls to `frameComplete()` (GL thread only), print one summary
line per stage to `android.util.Log.d("PipelineProfiler", ...)`.

Summary format example:
```
===== Pipeline Stats (60 frames, IPS=8.3, Pixel 8) =====
FRAME_TOTAL          avg=120ms  max=185ms  [GL thread]
  SESSION_UPDATE       avg= 12ms  max= 25ms  ( 10%)
  ACQUIRE_DEPTH        avg= 28ms  max= 68ms  ( 23%)  ← watch for high max
  DEPTH_FUSE           avg=  4ms  max=  8ms  (  3%)
  COORD_TRANSFORM      avg=  1ms  max=  2ms  (  1%)
  OVERLAY_POST         avg=  1ms  max=  3ms  (  1%)
  ACQUIRE_CAMERA       avg=  3ms  max=  6ms  (  3%)
  YUV_TO_RGB           avg= 14ms  max= 22ms  ( 12%)  ← on GL thread!
INFERENCE_TOTAL      avg=118ms  max=172ms  [bgExec thread]
  YOLO_PREPROCESS      avg=  7ms  max= 12ms  (  6%)
  YOLO_INFERENCE       avg= 98ms  max=145ms  ( 83%)  ← primary suspect
  YOLO_POSTPROCESS     avg=  5ms  max=  9ms  (  4%)
  KEYPOINT_UNROTATE    avg=  1ms  max=  2ms  (  1%)
Depth: median=76%  spiral=20%  fail=4% (per keypoint lookup)
NOTE: GL and bgExec overlap — IPS bound = max(FRAME_TOTAL, INFERENCE_TOTAL)
```

### Step 4 — Instrument `MainActivity.kt`

Instrumentation points (line numbers reference the current `main` HEAD):

| Lines | Stage | Note |
|---|---|---|
| L407 (onDrawFrame start) | `begin(FRAME_TOTAL)` | In try/finally wrapper |
| L415 around `session?.update()` | `begin/end(SESSION_UPDATE)` | |
| L441 around `acquireRawDepthImage16Bits()` | `begin/end(ACQUIRE_DEPTH)` | In existing try/catch |
| L452 start of `detectionResults.forEach` | `begin(DEPTH_FUSE)` | |
| L468 end of forEach block | `end(DEPTH_FUSE)` | |
| L490 start of `.map { person ->` | `begin(COORD_TRANSFORM)` | |
| L521 end of map block | `end(COORD_TRANSFORM)` | |
| L523 `runOnUiThread { overlayView.setResults }` | `begin/end(OVERLAY_POST)` | Wraps the post call, not the lambda |
| L568 around `frame.acquireCameraImage()` | `begin/end(ACQUIRE_CAMERA)` | |
| L574 around `yuvConverter.yuvToRgb(...)` | `begin/end(YUV_TO_RGB)` | |
| L580 top of `processingExecutor.execute { }` | `begin(INFERENCE_TOTAL)` | |
| L689 (isProcessing = false) | `end(INFERENCE_TOTAL)` in finally | |
| End of onDrawFrame | `frameComplete()` | After the outermost try/catch closes |

### Step 5 — Instrument `YoloDetector.kt`

| Lines | Stage |
|---|---|
| L70 before `ImageProcessor.Builder()` | `begin(YOLO_PREPROCESS)` |
| L77 after `imageProcessor.process(tensorImage)` | `end(YOLO_PREPROCESS)` |
| L85/L90 around `interpreter.run(...)` | `begin/end(YOLO_INFERENCE)` |
| L109 around `processOutput(output)` | `begin/end(YOLO_POSTPROCESS)` |

Note: `YoloDetector.detect` is called from the `processingExecutor` thread in ToF mode
and from `cameraExecutor` in 2D mode. The same markers work for both.

### Step 6 — Instrument `BodyMeasureEngine.kt`

Counter increments only (no timing — depth fuse total is timed from `MainActivity`):

| Location | Action |
|---|---|
| `getSmoothedDepth` L152: just before `return medianMm / 1000.0f` | `DEPTH_MEDIAN_HIT++` |
| `getSpiralDepth` L190: just before `return depthMm / 1000.0f` | `DEPTH_SPIRAL_HIT++` |
| `get3DJointPosition` L76: just before `return null` (both stages failed) | `DEPTH_FAIL++` |

Print these counters in `frameComplete()` alongside the timing summary (reset each window).

### Step 7 — Instrument `MainActivity.kt` for KEYPOINT_UNROTATE (processingExecutor block)

| Lines | Stage |
|---|---|
| L597 start of `persons.map { person ->` | `begin(KEYPOINT_UNROTATE)` |
| L656 end of map block | `end(KEYPOINT_UNROTATE)` |

---

## Downstream contract checklist

| Contract | Status after this plan |
|---|---|
| `Person` / `Keypoint` data classes | Unchanged |
| `Keypoint` field names `x/y/conf/x3d/y3d/z3d/depthError` | Unchanged |
| `BodyMeasureEngine.get3DJointPosition` returns `FloatArray{x,y,z}` / null | Unchanged |
| `StartActivity` → `MainActivity` intent extras | Unchanged |
| `OverlayView.setResults` keypoint coordinate semantics | Unchanged |
| `PipelineProfiler` fields | Not exposed to any downstream component |

---

## Exit criteria

- [ ] App builds (`./gradlew assembleDebug`) with no new warnings.
- [ ] On Pixel 8 ToF mode: logcat shows `PipelineProfiler` lines every ~7s with all 13 stages.
- [ ] On Pixel 8 2D mode: same lines appear (depth stages show `N/A`, inference stages present).
- [ ] `PROFILING_ENABLED = false` (release build): zero logcat output from `PipelineProfiler`,
      IPS delta from baseline < 2%.
- [ ] Android Studio Profiler System Trace shows custom stage markers for a 10-second capture.

---

## Files changed by this plan

| File | Change type |
|---|---|
| `android_app/app/build.gradle.kts` | Add 2 lines (buildConfig=true, tracing dep) |
| `android_app/app/src/main/java/.../PipelineProfiler.kt` | New file |
| `android_app/app/src/main/java/.../MainActivity.kt` | Instrumentation only (begin/end/frameComplete calls) |
| `android_app/app/src/main/java/.../YoloDetector.kt` | Instrumentation only |
| `android_app/app/src/main/java/.../BodyMeasureEngine.kt` | Counter increments only |

No other files touched.
