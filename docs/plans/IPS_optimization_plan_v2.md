# IPS Optimization — Data-Driven Plan (v2)

**Supersedes**: `IPS_optimization_plan.md` (v1 was written before profiling data existed)
**Branch**: `IPS_improvement_dev`
**Device**: Google Pixel 8 (Android 14, Tensor G3)
**Date**: 2026-05-17

---

## 1. What we now know (from profiling)

### Bottleneck — confirmed

`YOLO_INFERENCE` (the `interpreter.run` call in `YoloDetector.detect`) is **the only stage that matters** for IPS.
Every other stage is in the noise.

| Stage | Avg ms | Note |
|---|---|---|
| FRAME_TOTAL (GL thread) | 2–4 | GL thread is **idle waiting for vsync** |
| GL_fps | ~59 stable | ARCore + GL is healthy |
| SESSION_UPDATE | 1–2 | Fine |
| ACQUIRE_DEPTH | 0 | Fine |
| DEPTH_FUSE | 0–2 | Fine |
| COORD_TRANSFORM | 0 | Fine |
| OVERLAY_POST | 0 | Fine |
| ACQUIRE_CAMERA | 0 | Fine |
| YUV_TO_RGB | 5–25 | Not great, but tiny compared to inference |
| YOLO_PREPROCESS | 22–58 | ImageProcessor rebuilt each frame (known) |
| **YOLO_INFERENCE** | **250–620** | **The whole show.** |
| YOLO_POSTPROCESS | 2–5 | Fine |
| KEYPOINT_UNROTATE | 0–1 | Fine |

### Thermal — confirmed

ToF run #1 (started cold):
```
t=0s    YOLO=301ms  (IPS ≈ 3.3)   ← cold
t=30s   YOLO=370ms
t=60s   YOLO=630ms  (IPS ≈ 1.6)   ← thermal step
t=120s  YOLO=600ms                ← throttled plateau
t=150s  YOLO=620ms
```

ToF run #2 (started warm):
```
t=0s    YOLO=266ms  (still warming up briefly)
t=8s    YOLO=590ms  ← immediate jump to throttled state
... stays 550–640ms throughout
```

**Pixel 8 thermal throttling on sustained inference workload costs ~2× perf within 60–90 s.** This is a hardware reality, not a bug, but **it doubles the value of any algorithmic win** because the lower power draw delays throttling.

### Mode comparison

2D mode YOLO_INFERENCE avg = 251 ms (8 samples, ~73 s, cold).
ToF mode YOLO_INFERENCE cold-state ~ 250–300 ms.

**They're the same.** The depth pipeline / GL thread / coord transforms add ≈ 0 to inference latency. ToF mode's lower IPS in long runs is entirely thermal, not pipeline overhead.

### Mystery — UNRESOLVED

**Which delegate is being used?** None of the 4 logcat files contain any `YoloDetector` line. We have three candidates with very different expected latencies on Tensor G3 + YOLOv11n FP32 (640×640):

| Delegate | Expected on Pixel 8 | Matches observed 250–300 ms? |
|---|---|---|
| NNAPI → NPU | 30–80 ms | ❌ No, way too slow |
| NNAPI → CPU fallback | 200–400 ms | ✅ Plausible |
| GPU | 80–150 ms | ❌ A bit slow but maybe |
| CPU + XNNPACK | 200–400 ms | ✅ Plausible |

The observed 250–300 ms cold is **consistent with CPU-class execution**, not real NPU. This is the single biggest unknown left, and the single biggest potential win (5–10× if we get onto the real NPU).

---

## 2. What the original `IPS_optimization_plan.md` got wrong

Looking back at the v1 plan with this data:

| v1 Phase | Original priority | New verdict | Why |
|---|---|---|---|
| Phase 1: detector reuse + ByteBuffer | High | **Keep (medium)** | Saves 20–30 ms YOLO_PREPROCESS, reduces GC → smaller thermal load. Real win. |
| Phase 2: delegate + FP16 | High | **🔴 BLOCKING TOP PRIORITY** | This is THE win. Could be 2–10×. |
| Phase 3: YUV→RGB replacement | Medium | **Drop / defer** | YUV is 5–15 ms, not the bottleneck. Worth maybe 3% IPS. |
| Phase 4: pipeline double-buffer | Medium | **Drop** | GL thread is already idle waiting. Double-buffering adds zero IPS when inference is the limit. |
| Phase 5: rotation de-dup | Medium | **Drop / defer** | Saves 1–2 ms. Cosmetic. |
| Phase 6: ShortBuffer reuse | Low | **Drop** | DEPTH_FUSE is already 0–2 ms. |
| Phase 7: quick wins | Low | **Keep (low)** | `getSpiralDepth` redundancy + spiralOffsets length bug worth fixing. |

**New plan focuses 80% effort on Phase 2 (delegate), 20% on Phase 1 (preprocess + GC).** Everything else is noise until we hit the algorithmic ceiling.

---

## 3. New plan

### Phase A — Diagnose the delegate (BLOCKING — must finish first)

**Goal**: Concretely answer "is the model running on NPU, GPU, or CPU?"

**Approach**: Don't trust logcat capture timing. Instead, make the app **emit the delegate identity on every PipelineProfiler dump**, so it's impossible to miss.

**Changes**:
1. `YoloDetector.kt`:
   - Add a `val activeDelegate: String` field, populated in `init` to one of `"NNAPI"`, `"GPU"`, or `"CPU"`.
   - Expose it via a public getter.
2. `MainActivity.kt`:
   - On model load, call `PipelineProfiler.setDelegate(yoloDetector.activeDelegate)`.
3. `PipelineProfiler.kt`:
   - Add `private var delegateLabel: String = "?"`.
   - Include it in every dump header: `===== Pipeline Stats (..., delegate=NNAPI) =====`.

**Also** (insurance): a small `Log.i("YoloDetector", "==== ACTIVE_DELEGATE: $activeDelegate ====")` on first `detect()` call. Survives even if logcat filter drops the init message.

**Files**: 3. **Lines changed**: ~15. **Risk**: zero.

**Exit criterion**: Next logcat capture shows `delegate=XXX` in every dump.

### Phase B — Delegate matrix benchmark (depends on A)

**Goal**: Find the (model, delegate) combination with best cold-state YOLO_INFERENCE.

**Approach**: Add a runtime knob to flip delegate + model, then run a structured matrix.

**Changes**:
1. `StartActivity.kt`:
   - Already has model picker (`MODEL_TYPE`). Add a delegate picker (`DELEGATE_PREF`): "Auto" / "NNAPI" / "GPU" / "CPU".
   - 3 buttons or a dropdown. Pass via intent.
2. `MainActivity.kt`:
   - Read `DELEGATE_PREF` from intent, pass to `YoloDetector` constructor.
3. `YoloDetector.kt`:
   - Accept preferred delegate. If "Auto" → current fallback chain. Otherwise force the chosen path and **log a CRITICAL if it fails to bind** (instead of silently falling back).
   - For GPU delegate, enable FP16 explicitly: `setPrecisionLossAllowed(true)`, `INFERENCE_PREFERENCE_SUSTAINED_SPEED`.
   - For NNAPI: `setAllowFp16(true)`, `setUseNnapiCpu(false)` (this last one *forces NNAPI to refuse CPU fallback* — turns silent fallback into a visible failure).

**Test matrix** (cold runs only — 30 s each, with 5 min phone cooldown between):

| Run | Model | Delegate | Expected outcome |
|---|---|---|---|
| B1 | FP32 | Auto (current) | Baseline (~250 ms) |
| B2 | FP32 | NNAPI forced (no CPU fallback) | If crashes → NNAPI was silent-fallback. If works fast (<100 ms) → 🎉 |
| B3 | FP32 | GPU forced + FP16 ops | Tensor G3 GPU realistic test |
| B4 | FP32 | CPU forced | Lower bound |
| B5 | FP16 | Auto | FP16 model with current delegate |
| B6 | FP16 | GPU forced | Best plausible combo |
| B7 | FP16 | NNAPI forced | NPU FP16 path |

**Reporting**: One row per run in `exec_docs/IPS_optimization_results.md`:
```
Run | Model | Delegate | Cold YOLO_INFERENCE avg (ms) | Cold IPS | Notes
B1  | FP32  | Auto     | 280                          | 3.6      | Probably CPU
B6  | FP16  | GPU      | 95                           | 10.5     | Winner
...
```

**Files**: 3. **Lines changed**: ~50. **Risk**: low (additive switches).

**Exit criterion**: We know the (model, delegate) that gives best cold IPS, and ship that as default.

### Phase C — Reduce CPU on hot path (Phase 1 from v1 plan, scoped down)

**Goal**: Cut `YOLO_PREPROCESS` from 22–58 ms to <5 ms, and eliminate per-frame GC pressure.

**Why it matters**: Even after Phase B picks a winning delegate, lower CPU/GC = less heat = throttling delayed → sustained IPS gains. Also independent of delegate choice (always wins).

**Changes** (scoped to actual hotspots, not the entire v1 Phase 1):
1. `YoloDetector.kt`:
   - **Hoist `ImageProcessor`** to a `lazy val` keyed by `(inputSize, rotation)` — or build once for the most common rotation and rebuild only when rotation changes. The `Rot90Op` is the only rotation-dependent piece; everything else is constant.
   - **Pre-allocate `TensorImage`** at init, reuse via `tensorImage.load(bitmap)`.
   - **Pre-allocate the output `Array<Array<FloatArray>>`** at init (decide shape at init from `interpreter.getOutputTensor(0).shape()`).
   - **Skip the transpose loop** when output is `[1, 8400, 56]` — index directly via `output[0][anchorIdx][channelIdx]`.

**Skip from v1 Phase 1**: rotation-out-of-detector signature change. We're not refactoring rotation now; just caching what we already build.

**Files**: 1. **Lines changed**: ~40.
**Contract**: `detect(bitmap, rotation): List<Person>` signature unchanged. ✅
**Risk**: medium — needs careful testing that rotation cache invalidation works.

**Exit criterion**: `YOLO_PREPROCESS` avg < 10 ms (down from 22–58 ms).

### Phase D — Profiler improvements (small, free)

**Goal**: Cleaner data for future iterations.

**Changes**:
1. **Fix the % bug**: `YUV_TO_RGB` shows 1367% etc. — because GL stages compute % vs FRAME_TOTAL avg but YUV_TO_RGB only runs on `!isProcessing` frames. Fix: track sample-weighted average, not call-weighted. Or just drop the % column for stages that don't run every frame and use absolute ms.
2. **Add thermal indicator**: read `BatteryManager.BATTERY_PROPERTY_*` or `HardwarePropertiesManager` for device temperature, include in dump header: `temp=42°C`.
3. **Add "best window IPS" tracking**: keep the all-time-best window's IPS so we know the algorithmic ceiling vs the throttled steady state.
4. **Bump `WINDOW` to 120 frames** to smooth out noise (currently 60 → 1-second window at 60 fps GL, IPS values jump between 2/3/4 too easily).

**Files**: 1. **Lines changed**: ~30. **Risk**: zero.

### Phase E — Optional quick wins (only after A–D done)

These are nice-to-haves from v1 Phase 7. Skip if Phase B yields a 3×+ win and we want to ship.

- `getSpiralDepth` redundant `getSmoothedDepth` call removal (`BodyMeasureEngine.kt:166`)
- `spiralOffsetsLen` tracking (currently iterates `spiralOffsets.size` which may include uninitialized trailing zeros)
- `Pair` boxing in `checkRobustWarmup` → parallel `IntArray`

Net IPS impact: < 2%. Worth doing for cleanliness, not for speed.

---

## 4. Phases explicitly DROPPED from v1 (with reasoning)

| v1 Phase | Why drop |
|---|---|
| Phase 3 (YUV→RGB direct path) | YUV_TO_RGB averages 5–25 ms; even eliminating it entirely saves <5% IPS. Not worth the libyuv dependency or RenderScript rewrite. |
| Phase 4 (pipeline double-buffer) | The premise was "GL thread blocked by inference". Data shows **GL thread is idle waiting for vsync** (FRAME_TOTAL avg = 2 ms). Double-buffering helps zero. |
| Phase 5 (rotation de-dup) | The 3 transforms collectively cost 1–2 ms. Cosmetic win. Defer. |
| Phase 6 (ShortBuffer reuse) | DEPTH_FUSE is already 0–2 ms — already at the noise floor. |

These can come back when YOLO_INFERENCE is no longer the dominant cost (i.e. if Phase B gets us to <50 ms inference, then 25 ms YUV→RGB becomes a 30% concern).

---

## 5. Order of execution & approval gates

```
Phase A (delegate diagnosis)       ← do this first, no point optimizing in the dark
   ↓
Phase B (delegate + model matrix)  ← biggest potential win, 5–10×
   ↓
Phase C (preprocess hoist)         ← 20–30 ms win + thermal benefit
   ↓
Phase D (profiler cleanup)         ← polish observability
   ↓
Phase E (optional quick wins)      ← only if you want code hygiene
```

**Approval checkpoints**:
- [ ] Before Phase A: confirm plan v2 supersedes v1, agreed scope.
- [ ] After Phase A: review delegate identity. If NNAPI silently fell back to CPU → high confidence in Phase B win. If it's already using NPU → discuss why latency is still 300 ms (could be model export issue, not delegate).
- [ ] After Phase B: pick winning (model, delegate) and ship as default.
- [ ] Before Phase C: re-measure to confirm CPU/preprocess is still ≥ 10% of frame budget after Phase B. If new winning delegate cuts inference to 50 ms, then 22 ms preprocess becomes worthwhile; if delegate stays slow, preprocess hoist saves less.

---

## 6. What I still need from you

### Required before any phase

1. **Clean recapture of delegate identity**. Either:
   - **Easy**: implement Phase A (no setup needed by you), or
   - **Manual**: re-run logcat with `adb logcat -c && adb logcat -s PipelineProfiler:D YoloDetector:D YoloDetector:W` **started BEFORE launching the app**. The current 4 captures appear to have started after app launch, so the init message was already gone.

2. **Confirm `_3D_delegate.md` and `_2D_delegate.md` are intentionally duplicates** or one of them should be a real 2D capture. They're byte-identical right now.

### Optional but useful

3. **2D mode longer run** (60+ seconds). Current 2D capture is only 73 s / 8 samples — not enough to see thermal pattern in 2D mode.
4. **Phone surface temperature** observation. If you can feel the back of the phone after a 2-min run, that's data. Or use a temperature app.
5. **Power source**: are you running on USB cable (which charges + heats more) or battery only? Affects thermal behavior.

### Open questions for your judgment

Q1. **If Phase B reveals we're already on the best delegate** and the absolute inference time is the algorithmic ceiling for YOLOv11n on Tensor G3 — are you open to **YOLOv11n at reduced input resolution** (e.g. 416×416 instead of 640×640) as a separate optimization track? That would be a different model export but typically 2× faster with modest accuracy loss.

Q2. **Thermal mitigation appetite**: are you OK with **active throttling** in software (e.g. cap target IPS at 3 to maintain consistent latency rather than letting it climb and crash)? Pose analysis often prefers steady cadence over peak performance.

Q3. **Release-build measurement**: all our profiling so far is debug builds. Want me to also run a release-mode comparison? Release usually 10–20% faster. Worth ~3 min of work.

---

## 7. Files changed in this plan

| Phase | File | Change scope |
|---|---|---|
| A | `YoloDetector.kt` | +1 field, expose getter, 1 log line |
| A | `MainActivity.kt` | 1 call to `PipelineProfiler.setDelegate` |
| A | `PipelineProfiler.kt` | +1 field, +1 setter, dump header tweak |
| B | `StartActivity.kt` | delegate picker UI (3 buttons or spinner) |
| B | `MainActivity.kt` | read `DELEGATE_PREF` intent extra |
| B | `YoloDetector.kt` | accept preferred delegate; force-mode with hard fail; enable FP16 explicitly |
| C | `YoloDetector.kt` | hoist `ImageProcessor`/`TensorImage`/output buffers; remove transpose loop |
| D | `PipelineProfiler.kt` | fix % calc; add thermal; add best-IPS; bump WINDOW |
| E | `BodyMeasureEngine.kt` | drop redundant `getSmoothedDepth`, track `spiralOffsetsLen` |
| E | `MainActivity.kt` | de-box `checkRobustWarmup` |

All changes preserve the downstream contracts listed in `CLAUDE.md`:
- `Person` / `Keypoint` data classes ✅
- `BodyMeasureEngine.get3DJointPosition` return shape ✅
- `OverlayView` field names ✅
- `StartActivity` → `MainActivity` intent contract: **adds** new optional extra `DELEGATE_PREF`, existing extras unchanged ✅
