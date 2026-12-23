# Project Roadmap & Progress

## 📍 Current Focus (Last Update: 2026-12-23)

- **Goal: v0.1.1, more inferences per second (IPS).** Inference is the bottleneck: 230 to 300 ms per frame
  on a cold Pixel 8, about 600 ms once it is warm. Every other stage is small. Numbers:
  [benchmarks](docs/benchmarks.md).
- **Done:** per-stage profiling (`d2d43c5`). The start screen can switch between FP32 and FP16. The agent
  harness: topic docs, a completion gate and the first unit tests
  ([plan](docs/plans/EXECUTION_PLAN_HARNESS.md)).
- **Blocked on a phone:** which hardware runs the model is unknown. The times look like the CPU. The depth range
  fix needs its [phone checks](docs/plans/EXECUTION_PLAN_DEPTH_FIXES.md).
- **Next:** phase A of the [v2 IPS plan](docs/plans/IPS_optimization_plan_v2.md), which shows the active
  delegate in each profiler summary, then phase B, the comparison of models and delegates. The plan waits for
  the owner's go. Read its [corrections](docs/plans/README.md) first.

Earlier fixes: skeleton and preview mismatch (`194ed1f`), focus and exposure at startup (`002fa89`), camera
intrinsics (`70b98ee`), device rotation (`c9db00a`).

## Version History

| Version | Status | Highlights |
| :--- | :--- | :--- |
| **v0.1.0** | ✅ Shipped | Initial YOLOv11-Pose + ARCore ToF pipeline; spec docs; startup animation; in-menu version display; touch-to-focus circle removed (ARCore limitation). |
| **v0.1.1** | 🚧 In progress | AE/AF init hardened (spiral depth + robust warmup); adaptive device position; 3D intrinsics fix; skeleton render fix; IPS counter for benchmarking; **IPS optimization across inference modes (current focus)**; pure-visual solution (not yet started). |

## Implemented Features

| Feature | Module | Status |
| :--- | :--- | :--- |
| **YOLOv11-Pose inference** | `YoloDetector.kt` | ✅ Completed (FP32 or FP16, chosen on the start screen) |
| **NNAPI / GPU / CPU delegate fallback** | `YoloDetector.kt` | 🚧 Partial ([TD-5](docs/tech_debt.md)) |
| **ARCore RAW_DEPTH ToF mode** | `MainActivity.kt` | ✅ Completed |
| **CameraX 2D-only mode** | `MainActivity.kt` | ✅ Completed |
| **Pinhole 3D unprojection** | `BodyMeasureEngine.get3DJointPosition` | ✅ Completed |
| **3×3 median depth filter** | `DepthSampler.getSmoothedDepth` | ✅ Completed |
| **Spiral-search depth fallback** | `DepthSampler.getSpiralDepth` | ✅ Completed (7 px radius) |
| **Robust 5-zone warmup detection** | `Warmup.isDone` | ✅ Completed |
| **YUV → RGB conversion** | `YuvToRgbConverter.kt` | ✅ Completed (RenderScript; optimization pending) |
| **Skeleton overlay rendering** | `OverlayView.kt` | ✅ Completed |
| **Startup wormhole animation** | `MainActivity.kt` | ✅ Completed |
| **IPS counter** | `FrameLogic.kt` | ✅ Completed |
| **Per-stage profiling** | `PipelineProfiler.kt` | ✅ Completed |
| **Adaptive device-position intrinsics** | `MainActivity.kt`, `BodyMeasureEngine.kt` | ✅ Completed |
| **Version display in menu** | `activity_start.xml` | ✅ Completed |

## Future Tasks

Known gaps in the current code are in [tech debt](docs/tech_debt.md).

### Short-term (v0.1.1)
- [ ] **Improve IPS** — see Current Focus.
- [ ] **Pure-visual (RGB-only 3D) solution** — for devices without ToF/LiDAR, and for a phone that stands still ([depth](docs/depth.md#the-phone-has-to-move)). Likely candidates: MiDaS monocular depth, or a learned 2D→3D lift on top of the existing 17 keypoints. Not yet scoped.
- [ ] **AE/AF further testing** — the v0.1.1 fix landed but the To-Do flags "test more" on real-world variation (low light, fast motion, off-axis subjects).

### Long-term
- [ ] **Video playback module** — load a recorded drill clip and run the same pipeline offline for review.
- [ ] **Segment analysis** — slice a drill into phases (setup / execution / follow-through) and compute per-segment metrics from the 3D keypoint stream.
- [ ] **Drill scoring / feedback UI** — turn 3D pose deltas into actionable posture corrections (the project's stated end-goal).
- [ ] **More tests** — every component except `MainActivity` has [tests](docs/testing.md), and `scripts/device_check.py`
  runs the app on a simulated or a real Pixel 8. Open: three
  [checks by eye](docs/plans/EXECUTION_PLAN_TESTS.md#8-result), and a photo so that a test can show that a person is found.
- [ ] **CI build** — run `scripts/check.py` in GitHub Actions once it has proved itself locally.
- [ ] **Replace RenderScript** — deprecated upstream. Migration target likely `androidx.camera:camera-effects` or a CameraX-native ImageAnalysis pipeline that produces RGBA directly.
- [ ] **Model retraining / domain adaptation** — current YOLOv11-Pose is COCO-trained; drill-specific poses (extreme angles, occluded joints behind sports equipment) may need fine-tuning.
- [ ] **File-based log dumping** — currently logs only to logcat. A session log written to app storage would help when debugging on user devices.
