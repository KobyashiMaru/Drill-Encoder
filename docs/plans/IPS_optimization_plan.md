# IPS Optimization — Execution Plan

**Branch**: `IPS_improvement_dev`
**Scope**: Items 1–6 of the IPS audit (🔴 + 🟠 tiers) + 🟢 quick wins
**Out of scope**: 🟡 tier items 7–11 (NMS allocations, `findViewById` caching, console-log hot path, `ARGB_8888`→RGB, `OverlayView.invalidate` decoupling) — deferred to a follow-up branch
**Target**: Raise sustained IPS by an estimated **+60–150%** on supported devices; reduce per-frame GC pressure to near-zero on the inference hot path.

---

## Guiding Constraints (from `CLAUDE.md`)

Preserve these downstream contracts **exactly** — any deviation must be flagged before merging:

- `Person` / `Keypoint` data classes (`OverlayView.kt`)
- `Keypoint` field names: `x`, `y`, `conf`, `x3d`, `y3d`, `z3d`, `depthError`
- `BodyMeasureEngine.get3DJointPosition` returns `FloatArray {x, y, z}` in meters, `null` on failure
- `StartActivity` → `MainActivity` intent extras (`MODEL_TYPE`, `INFERENCE_METHOD`)
- Coordinate semantics passed to `OverlayView.setResults`: keypoints are normalized `0..1` relative to the **view** (screen-space), not sensor-space

Anything that changes the *meaning* of a public API gets flagged explicitly in this doc before touching code.

---

## Phase 0 — Baseline Measurement (pre-change)

Before any edit, capture a baseline so each phase can be attributed.

- [ ] On a target device (ToF + supported), record sustained IPS for **5 minutes** each, in 3 modes:
  - 2D-only (CameraX path)
  - ToF (ARCore path)
  - With console log toggled OFF (always)
- [ ] Note: phone model, Android version, room lighting, distance to subject.
- [ ] Save numbers in `exec_docs/IPS_optimization_results.md` (created by Phase 7 if not earlier).

**Checkpoint**: User confirms baseline numbers look reasonable before Phase 1 begins.

---

## Phase 1 — `YoloDetector` reuse + ByteBuffer output  *(highest impact)*

**Files**: `YoloDetector.kt`

### Goals
- Eliminate per-frame allocations of `ImageProcessor`, `TensorImage`, output `Array<Array<FloatArray>>`.
- Remove the Kotlin-level 8400×56 transpose loop.

### Changes
1. **Hoist `ImageProcessor`-equivalent state to `init`**. The current builder bakes in `rotation`, which changes per-frame — replace with:
   - Pre-allocated input `ByteBuffer` of size `1 * 640 * 640 * 3 * 4` (FP32) using `ByteBuffer.allocateDirect(...).order(ByteOrder.nativeOrder())`.
   - A reusable input `Bitmap` of size 640×640 (`ARGB_8888`) for resize target.
   - Resize step done once per frame via `Bitmap.createScaledBitmap` into the reusable bitmap, OR a manual fill of the `ByteBuffer` with bilinear resampling.
   - **Rotation moves out of the detector** (see Phase 5). The detector becomes rotation-agnostic; callers pass an already-oriented bitmap (or, preferred, the detector consumes sensor-frame bitmap and callers map keypoints via ARCore `transformCoordinates2d`).
2. **Pre-allocate output buffers** for **both** tensor layouts:
   - `outputBufferA: Array<Array<FloatArray>>` shaped `[1][56][8400]` (~1.83 MB) — allocated once at `init`.
   - `outputBufferB: Array<Array<FloatArray>>` shaped `[1][8400][56]` — allocated once at `init` only if the model returns this layout (decide at `init` from `interpreter.getOutputTensor(0).shape()`).
   - Determine layout at `init`; store as `val outputLayout: Layout` enum. `detect()` runs the correct path without a per-frame `if`.
3. **Replace nested transpose loop** with **lazy column indexing**: post-processing reads `output[anchorIdx][channelIdx]` directly when layout is `[1, 8400, 56]`. No materialized transpose.
4. **Cache `confThreshold` and `iouThreshold` as `private val`** (already so — leave).

### Contract impact
- `detect(bitmap: Bitmap, rotation: Int): List<Person>` signature change considered. Two options:
  - **A. Keep signature**, ignore `rotation` internally (call sites in `MainActivity` already do their own rotation handling in `BodyMeasureEngine` path).
  - **B. Change signature** to `detect(bitmap: Bitmap): List<Person>` and update both call sites.
- **Recommendation**: Option A for minimum blast radius. Deprecate `rotation` param via doc comment.
- **Flagged for approval**: Option A vs B.

### Expected gain
- **+15–35% IPS** on inference-bound devices; massive GC pressure reduction (~1.8 MB/frame → ~0).

**Checkpoint**: Re-measure IPS in both modes. Verify console-logged keypoints still match expected ranges.

---

## Phase 2 — Delegate selection + FP16 acceleration  *(highest impact, lowest LOC)*

**Files**: `YoloDetector.kt` (init block only)

### Goals
- Stop blindly preferring NNAPI on float models.
- Enable FP16 acceleration where supported.

### Changes
1. **Make delegate order configurable** via an intent extra plumbed from `StartActivity` (e.g. `DELEGATE_PREF` = `"auto" | "gpu" | "nnapi" | "cpu"`). Default `"auto"` keeps current fallback chain but with GPU **before** NNAPI for float models.
2. **GpuDelegate**: enable FP16 explicitly.
   ```kotlin
   val gpuOptions = GpuDelegate.Options().apply {
       setPrecisionLossAllowed(true)
       setInferencePreference(GpuDelegate.Options.INFERENCE_PREFERENCE_SUSTAINED_SPEED)
   }
   ```
3. **NnApiDelegate**: set `setAllowFp16(true)` and consider `setUseNnapiCpu(false)` to avoid the implicit CPU-fallback trap.
4. **Log selected delegate + path** to console for easier diagnosis.

### Contract impact
- New optional intent extra `DELEGATE_PREF` — backward compatible (default = "auto" matches current behavior).
- **Flagged for approval**: adding the intent extra (touches `StartActivity` UI minimally — maybe a hidden dev toggle, or just a constant for now).

### Expected gain
- **+30–80% IPS** when GPU FP16 path is hit on devices where NNAPI was previously falling back to CPU.
- Even if no UI control is added, the reorder + FP16 alone should help.

**Checkpoint**: Test on at least one device per delegate path (GPU / NNAPI / CPU). Confirm no crashes when fallback fires.

---

## Phase 3 — YUV→RGB replacement  *(removes a fixed 5–15 ms per frame)*

**Files**: `YuvToRgbConverter.kt`, `MainActivity.kt`

### Strategy choice — `RGBA_8888` via CameraX, manual YUV for ARCore

ARCore does not expose an RGBA output, so we keep two paths:

#### Path A — CameraX (2D-only mode)
1. Configure `ImageAnalysis.Builder().setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)`.
2. Replace `yuvConverter.yuvToRgb(imageProxy, bitmapBuffer)` with a direct `imageProxy.planes[0].buffer.copyTo(bitmapBuffer)` (single contiguous copy — no NV21 repack).
3. Drop the RenderScript path entirely in this branch.

#### Path B — ARCore (ToF mode)
ARCore frames come as `YUV_420_888`. Options:
- **B1. Keep RenderScript** but remove the wasted `outputAllocation?.copyFrom(outputBitmap)` line ([YuvToRgbConverter.kt:48](android_app/app/src/main/java/com/example/drillencoder/YuvToRgbConverter.kt:48)) and optimize the NV21 packing loop (see below).
- **B2. Replace with libyuv** (`io.github.crow-misia.libyuv:libyuv-android`) — fastest, JNI-backed.
- **B3. Custom JNI** — overkill for this branch.

**Recommendation**: B1 first (zero new dependency), with a `// TODO: libyuv` note. Revisit if profiling still shows YUV repack as a hotspot.

Optimization for B1's NV21 loop:
- Fast-path when `uPixelStride == 2 && vPixelStride == 2 && uRowStride == width`: a single `vBuffer.get(nv21, offset, len)` + `uBuffer.get(...)` block copy instead of per-pixel loop. Fall back to current loop only when strides are non-standard.

### Contract impact
- `YuvToRgbConverter` keeps both `yuvToRgb(ImageProxy, ...)` and `yuvToRgb(Image, ...)` overloads. **No public-API change**.
- `MainActivity.startCamera()` adds the `setOutputImageFormat` call — backward compatible.

### Expected gain
- 2D mode: **-5 to -15 ms/frame** (eliminates entire NV21 repack)
- ToF mode: **-2 to -5 ms/frame** (just from skipping the wasted copy + fast-path packing)

**Checkpoint**: Run both modes, confirm bitmap rendering is correct (no color channel swap), keypoint detection still accurate.

---

## Phase 4 — Pipeline double-buffer (GL thread / inference thread decoupling)

**Files**: `MainActivity.kt` (ToF path only — CameraX already uses `STRATEGY_KEEP_ONLY_LATEST`)

### Goals
Current behavior: GL `onDrawFrame` does `acquireCameraImage` + YUV→RGB **and** waits-via-flag (`isProcessing`) for inference to finish before submitting the next frame. Effectively serial.

Target: GL thread is never blocked; inference always works on the most recent ready bitmap.

### Changes
1. **Two-bitmap ring**: allocate `bitmapBuffer[2]` (`Bitmap` × 2) + a small object pool of "frame jobs".
2. GL thread writes into the **idle** buffer (under a lightweight lock), atomically swaps a `latestReadyIndex` pointer.
3. `processingExecutor` worker loop (a single long-lived loop, not per-frame `execute { ... }`) picks up `latestReadyIndex` when free; if no new frame is ready, it `wait()` on a condition variable until GL thread signals.
4. Drop the `isProcessing` flag — replaced by the latch.

### Contract impact
- No public API change. `pendingDetection` (volatile var consumed by GL thread) stays.
- **Concurrency change**: requires careful review — the inference worker must not touch `Frame` / `Image` (still owned by GL thread). Bitmap is already a safe handoff.

### Expected gain
- **+10–25% IPS** when YUV→RGB cost is non-trivial; lower when YUV→RGB is fast (Phase 3 already cheap).

**Checkpoint**: Stress test 5 minutes, verify no deadlock / lost frames / OOM.

---

## Phase 5 — De-duplicate rotation (3 transforms → 1)

**Files**: `MainActivity.kt`, `YoloDetector.kt` (signature touch from Phase 1)

### Goals
Currently a keypoint is rotated **three times**:
1. `ImageProcessor.Rot90Op` inside `YoloDetector.detect()` ([YoloDetector.kt:72](android_app/app/src/main/java/com/example/drillencoder/YoloDetector.kt:72)) — rotates the *image* before inference.
2. Manual Kotlin inverse rotation in `processingExecutor` worker ([MainActivity.kt:597-656](android_app/app/src/main/java/com/example/drillencoder/MainActivity.kt:597)) — rotates keypoints back to sensor space.
3. ARCore `transformCoordinates2d` on the GL thread ([MainActivity.kt:496-501](android_app/app/src/main/java/com/example/drillencoder/MainActivity.kt:496)) — sensor → view.

Net effect: model sees rotated image just to be un-rotated, then re-rotated to view. Step (1) + (2) cancel.

### Changes
1. **Remove `Rot90Op`** from the detector (already happens in Phase 1 if we drop the `rotation` param).
2. **Remove the manual inverse-rotation block** ([MainActivity.kt:597-656](android_app/app/src/main/java/com/example/drillencoder/MainActivity.kt:597)). Keypoints from detector are already in sensor-normalized space `0..1` → feed them directly to `transformCoordinates2d(IMAGE_NORMALIZED → VIEW)` for overlay, and directly to `BodyMeasureEngine` (which already takes IMAGE_NORMALIZED).
3. **Pre-rotate model expectation**: if the model was trained on portrait-oriented images and our sensor is landscape, we either:
   - **5a.** Rotate input bitmap once via OpenGL on GL thread (cheap on GPU), OR
   - **5b.** Train/export the model to accept sensor orientation, OR
   - **5c.** Keep the rotation but **only in CPU bitmap rotation once per frame** (still cheaper than 3 transforms).
- **Recommendation**: 5c first — single `Matrix`-based rotate during the bitmap fill step in `YuvToRgbConverter`/inference prep. Investigate 5a if profiling shows CPU rotation cost.

### Contract impact
- 🚩 **CRITICAL** — Keypoint coordinate space handed to OverlayView changes intermediate path. **Net behavior to OverlayView is identical** (still view-normalized `0..1`), but the code path changes substantially. **Requires explicit user approval.**
- 2D-only path (`startCamera`) also needs an analogous fix — that path calls `setResults` with detector raw output directly. Currently `OverlayView` gets sensor-space normalized coords in 2D mode and view-space in ToF mode. **This is already inconsistent.** Phase 5 should unify both modes to view-space normalized.

### Expected gain
- **+5–10% IPS** from removing the per-frame inverse-rotation Kotlin loop.
- Bigger win: code clarity, fewer bugs going forward.

**Checkpoint**: Visually verify skeleton draws correctly in all 4 device orientations, in both modes.

---

## Phase 6 — `BodyMeasureEngine` ShortBuffer reuse

**Files**: `BodyMeasureEngine.kt`, `MainActivity.kt`

### Goals
Avoid re-creating the `ShortBuffer` view + setting byte order for every keypoint.

### Changes
1. **Lift `ShortBuffer` creation to GL thread**: `MainActivity` already does `depthImage.use { depth -> ... }`. Create the `ShortBuffer` view once, pass it to `BodyMeasureEngine`.
2. **Add new internal method** `get3DJointPosition(frame, depthImage, depthShortBuffer, normX, normY, debugLog)`. Existing public method becomes a wrapper that builds the buffer once and delegates.
3. **Update `getSmoothedDepth` and `getSpiralDepth`** to accept `ShortBuffer` instead of `Image`. Width/height passed alongside.

### Contract impact
- Public `get3DJointPosition(frame, depthImage, normX, normY, debugLog)` signature **unchanged** (wrapper path). The new overload is additive.
- 🚩 Flag: per `CLAUDE.md`, downstream contract on `BodyMeasureEngine.get3DJointPosition` is `FloatArray {x, y, z}` return shape — **unchanged**. ✓

### Expected gain
- **+2–5% IPS** in ToF mode (small, but free).
- Cleaner profile flame graph.

**Checkpoint**: ToF mode keypoint Z values match prior values within rounding.

---

## Phase 7 — 🟢 Quick wins

**Files**: `YuvToRgbConverter.kt`, `MainActivity.kt`, `BodyMeasureEngine.kt`

### Changes
1. **`numPixels`** in `getYuvBuffer`: replace `(width * height * 1.5f).toInt()` with `width * height * 3 / 2` ([YuvToRgbConverter.kt:92, 142](android_app/app/src/main/java/com/example/drillencoder/YuvToRgbConverter.kt:92)).
2. **Eliminate `Pair` boxing in `checkRobustWarmup`** ([MainActivity.kt:868-873](android_app/app/src/main/java/com/example/drillencoder/MainActivity.kt:868)): replace `listOf(Pair(...))` with two parallel `IntArray(5)` for cx and cy, indexed loop. (Only runs at warmup — minor, but trivial.)
3. **Record actual `spiralOffsets` length**: the array is `IntArray(450)` but the generator may not fill all 450 slots. Add a `spiralOffsetsLen: Int` and iterate `0 until spiralOffsetsLen` instead of `spiralOffsets.size` ([BodyMeasureEngine.kt:175, 217-246](android_app/app/src/main/java/com/example/drillencoder/BodyMeasureEngine.kt:175)). Prevents reading uninitialized (0, 0) entries that would re-test the center pixel.

### Contract impact
- None.

### Expected gain
- Negligible individually; correctness improvement on (3).

**Checkpoint**: Combine with Phase 6 measurement run.

---

## Phase 8 — Results write-up

Update `exec_docs/IPS_optimization_results.md` with before/after numbers per phase, and append a one-line entry to `ROADMAP.md`'s Current Focus.

---

## Order of execution & approval gates

```
Phase 0 (baseline)
   ↓
Phase 2 (delegate FP16) ──── smallest LOC, biggest win, easy to revert
   ↓
Phase 1 (detector reuse) ─── largest LOC change in detector
   ↓
Phase 3 (YUV→RGB) ────────── separate concerns
   ↓
Phase 6 (depth buffer reuse) ─── small, low risk
   ↓
Phase 7 (quick wins) ──────── piggyback on Phase 6 commit
   ↓
Phase 5 (rotation de-dup) ── 🚩 requires explicit re-approval (contract-adjacent)
   ↓
Phase 4 (pipeline double-buffer) ── highest concurrency risk, do last
   ↓
Phase 8 (write up)
```

**Rationale for this order**: Phases 2/1/3/6/7 are isolated improvements with no observable behavior change. Phase 5 changes intermediate coordinate flow — needs visual verification before Phase 4 muddies the timing picture. Phase 4 is structural and risky; isolating it last makes regressions easy to attribute.

### Approval checkpoints

- [ ] **Before Phase 1**: confirm Option A (keep `detect(bitmap, rotation)` signature, ignore `rotation` after Phase 5) vs Option B (change signature).
- [ ] **Before Phase 2**: confirm whether to add `DELEGATE_PREF` intent extra or hardcode the new order.
- [ ] **Before Phase 5**: 🚩 confirm the unification of 2D-mode and ToF-mode keypoint coordinate space at the OverlayView boundary.
- [ ] **Before Phase 4**: confirm appetite for adding the worker-loop concurrency model.

---

## Deferred (not in this branch)

Tracked here so they're not lost:

- 🟡 7. NMS / `processOutput` short-lived objects (`Candidate`, `Keypoint` per anchor)
- 🟡 8. Cache `findViewById` results as `lateinit` fields (ViewBinding already enabled in Gradle)
- 🟡 9. Console-log hot path — short-circuit visibility check, avoid `StringBuilder` when hidden
- 🟡 10. `ARGB_8888` → direct RGB888 / FP32 `ByteBuffer` to skip alpha
- 🟡 11. Decouple `OverlayView.invalidate()` from inference cadence

---

## Risk register

| Risk | Phase | Mitigation |
|---|---|---|
| GPU FP16 produces NaN / different keypoints | 2 | Compare detection on a fixed test bitmap before/after; keep CPU fallback |
| Double-buffer race on `Bitmap` recycling | 4 | Bitmaps allocated once at session start, never recycled mid-session |
| Rotation unification breaks landscape orientation | 5 | Manual test at all 4 Surface rotations; keep `OrientationEventListener` logic |
| `ShortBuffer` view re-used across frames sees stale data | 6 | Always rebuild on each new `acquireRawDepthImage16Bits` (per GL frame), never cache across frames |
| Resource Exhausted from ARCore due to deferred frame consumption | 4 | Keep the `frame.acquireCameraImage` / `cameraImage.close()` on GL thread synchronously — only hand off the produced bitmap |
