# Project Roadmap & Progress

## 📍 Current Focus (Last Update: 2026-12-24)

- **Goal reached: at least 15 inferences per second (IPS) on a Pixel 8.** ToF mode gives 24 to 30 from a cool start and about 17
  after 10 minutes, up from about 3. The model runs on the GPU, and the next picture is prepared meanwhile
  ([plan](docs/plans/EXECUTION_PLAN_IPS_V3.md), [benchmarks](docs/benchmarks.md)).
- **New on the start screen:** YOLO11n and YOLO26n, each with an input of 640 or 416.
- **Below the goal:** the 2D mode, with 11 to 14 on a hot phone. It works in sequence and waits for its rebuild as Pure-Vision.
- **3D distances that were far off are no longer shown.** The app drops depth that does not fit the body or is more than 1 s old
  ([plan](docs/plans/EXECUTION_PLAN_DEPTH_TRUST.md)).
- **More distances at 4 to 5 m, and none from objects close to the phone.** The app accepts depth that ARCore rates lower, but
  it has to match the size of the person ([plan](docs/plans/EXECUTION_PLAN_BODY_SIZE.md)). A test on a phone confirmed the
  distances at 2 to 4.4 m, also for people partly hidden by a chair, and the speed
  stays at 24.5 to 25 IPS.
- **Hardly any 3D on a Pixel 8 in normal use.** ARCore needs a phone that moves slowly. On a stand there is none. Drills
  filmed from a stand need a phone with a depth sensor, or Pure-Vision ([TD-21](docs/tech_debt.md)).
- **Open on a phone:** the [checks of the depth range](docs/plans/EXECUTION_PLAN_DEPTH_FIXES.md), and which of the four models is
  best for drills, which needs pictures with known joints.

Earlier fixes: skeleton and preview mismatch (`194ed1f`), focus and exposure at startup (`002fa89`), camera
intrinsics (`70b98ee`), device rotation (`c9db00a`).

## Version History

| Version | Status | Highlights |
| :--- | :--- | :--- |
| **v0.1.0** | ✅ Shipped | Initial YOLOv11-Pose + ARCore ToF pipeline; spec docs; startup animation; in-menu version display; touch-to-focus circle removed (ARCore limitation). |
| **v0.1.1** | ✅ Shipped 2026-01-29 | AE/AF init hardened (spiral depth + robust warmup); adaptive device position; 3D intrinsics fix; skeleton render fix; IPS counter for benchmarking. |
| **v0.2.0** | ✅ Shipped 2026-12-24 | YOLO on the GPU with overlapping frames, 24 to 30 IPS in ToF mode on a Pixel 8; YOLO11n and YOLO26n with an input of 640 or 416, chosen on the start screen; 3D distances that do not fit the body or are too old are dropped; unit and device tests. |

## Implemented Features

| Feature | Module | Status |
| :--- | :--- | :--- |
| **YOLOv11n and YOLO26n pose inference** | `YoloDetector.kt` | ✅ Completed (640 or 416 input, chosen on the start screen) |
| **GPU inference with CPU fallback** | `YoloDetector.kt` | ✅ Completed |
| **Overlapping frames** (prepare one while the model runs another) | `MainActivity.kt` | ✅ Completed (ToF mode) |
| **ARCore RAW_DEPTH ToF mode** | `MainActivity.kt` | ✅ Completed |
| **CameraX 2D-only mode** | `MainActivity.kt` | ✅ Completed |
| **Pinhole 3D unprojection** | `BodyMeasureEngine.get3DJointPosition` | ✅ Completed |
| **3×3 median depth filter** | `DepthSampler.getSmoothedDepth` | ✅ Completed |
| **Depth has to fit the body, match its size and be fresh** | `BodyDepth` | ✅ Completed, checked at 2 to 5.6 m against the floor |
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

### Short-term (after v0.2.0)
- [x] **Improve IPS** — done for ToF mode, see Current Focus.
- [ ] **Pure-Vision mode** — replaces the 2D mode (menu choice "MiDaS") with one that estimates depth from the camera
  picture alone. The owner decided on 2026-12-23 to rebuild it, so the bugs of the 2D mode are not fixed. It would also
  give depth on a phone that stands still, which ToF mode [does not](docs/depth.md#the-phone-has-to-move) on a Pixel 8.
  Not yet scoped. Candidates, checked 2026-12-23:
  - **Depth Anything 3**: only `DA3METRIC-LARGE` is listed as metric (0.35 billion parameters, Apache 2.0, needs the
    focal length). The smaller Apache models give relative depth, not meters
    ([README](https://github.com/ByteDance-Seed/Depth-Anything-3)). Speed is the risk: the small one takes 0.9 s to
    several seconds per picture on a Pixel 8a, depending on the runtime
    ([model card](https://huggingface.co/litert-community/Depth-Anything-3-Small)).
  - **Apple Depth Pro 2**, if Apple devices are needed: gives meters, from 24 million parameters up, but the weights are
    for non-commercial research only ([model card](https://huggingface.co/apple/DepthPro2)).
  - **If both are too slow:** a learned 2D to 3D lift on top of the 17 keypoints, from the earlier version of this entry.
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
