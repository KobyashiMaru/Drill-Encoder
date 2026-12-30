# Project Roadmap & Progress

## Goal and quality bar

Stated by the owner on 2026-12-26.

- **Goal:** the camera watches people drill, and the app gives them information about their pose and angles. Different modes and ways to show it
  come on top.
- **The foundation comes first:** spatial information that is precise enough. A mode is only as good as the angles under it.
- **The bar:** good information in 80% of the cases is enough, 60% is somewhat acceptable. Statistics may help to get there.
- **How it is measured:** the share of the shown information that is right, always together with how much is shown. What "right" means for an angle,
  10° or 15°, is open in the [plan](docs/plans/EXECUTION_PLAN_ANGLES.md).

Every plan says which information it makes better, and where that stands against the bar.

## 📍 Current Focus (Last Update: 2026-12-30)

- **Goal reached: at least 15 inferences per second (IPS) on a Pixel 8.** ToF mode gives 24 to 30 from a cool start and about 17
  after 10 minutes, up from about 3. The model runs on the GPU, and the next picture is prepared meanwhile
  ([plan](docs/plans/EXECUTION_PLAN_IPS_V3.md), [benchmarks](docs/benchmarks.md)).
- **New on the start screen:** YOLO11n and YOLO26n, each with an input of 640 or 416.
- **3D distances that were far off are no longer shown.** The app drops depth that does not fit the body or is more than 1 s old
  ([plan](docs/plans/EXECUTION_PLAN_DEPTH_TRUST.md)).
- **More distances at 4 to 5 m, and none from objects close to the phone.** The app accepts depth that ARCore rates lower, but
  it has to match the size of the person ([plan](docs/plans/EXECUTION_PLAN_BODY_SIZE.md)). A test on a phone confirmed the
  distances at 2 to 4.4 m, also for people partly hidden by a chair, and the speed
  stays at 24.5 to 25 IPS.
- **Hardly any 3D on a Pixel 8 in normal use.** ARCore needs a phone that moves slowly. On a stand there is none. Drills
  filmed from a stand need a phone with a depth sensor, or Pure-Vision mode ([TD-21](docs/tech_debt.md)).
- **New in v0.3.0: Pure-Vision mode.** It was tested on a simulator. **Its speed and heat on a phone are not measured yet** ([TD-32](docs/tech_debt.md)). It shows the angles of elbows, shoulders, hips and knees of one person live, from the camera alone, so the phone can stand on a stand. The owner chose
  three solutions on 2026-12-30: large HRNet, small HRNet and YOLO, each with its own transformer ([how it works](docs/pure_vision.md), [plan](docs/plans/EXECUTION_PLAN_PURE_VISION.md)).
- **Where it stands against the bar:** with the large HRNet, on new drawn movements by day seen from the side or at 45°, the app shows 50% of the hips and knees, and 86% of these are within 10°. On two real
  athletes it shows 44% of all angles, and 76% are right. **Below the bar:** bent hips and knees from in front or behind, night, thick mist. Only the large HRNet passes the
  [model benchmark](docs/model_benchmark.md), with limits. The other two are wrong more often at bent joints, so the app hides more.
- **Next, v0.3.1:** the rifle becomes additional joints in all training data, all models are trained again and go through the benchmark. It starts with marks of the rifle in real pictures
  ([plan](docs/plans/EXECUTION_PLAN_RIFLE.md), in progress). After that, pictures of a real person with measured angles
  (step S0 of the [angle plan](docs/plans/EXECUTION_PLAN_ANGLES.md)).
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
| **v0.3.0** | ✅ Shipped 2026-12-30 | Pure-Vision mode: live angles of 8 joints of one person from the camera alone, with three solutions to choose from; it replaces the 2D mode ("MiDaS"), and the skeleton lies on the person in all positions of the phone; choices on the start screen survive turning the phone. |

## Implemented Features

| Feature | Module | Status |
| :--- | :--- | :--- |
| **YOLOv11n and YOLO26n pose inference** | `YoloDetector.kt` | ✅ Completed (640 or 416 input, chosen on the start screen) |
| **GPU inference with CPU fallback** | `ModelRunner.kt` | ✅ Completed |
| **Overlapping frames** (prepare one while the model runs another) | `MainActivity.kt` | ✅ Completed (ToF mode) |
| **ARCore RAW_DEPTH ToF mode** | `MainActivity.kt` | ✅ Completed |
| **Pure-Vision mode: joint angles without depth** | `PureVision.kt`, `PoseAngles.kt` | ✅ Completed (one person, three solutions) |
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

### Short-term (after v0.3.0)
- [x] **Improve IPS** — done for ToF mode, see Current Focus.
- [x] **Pure-Vision mode** — done in v0.3.0, with a transformer on top of the joints instead of a depth model. In the [simulated test](docs/joint_angles.md) the pose model was the limit, not depth.
- [ ] **The rifle as additional joints (v0.3.1)** — mark it in all training data, train all models again, benchmark, release.
- [ ] **Bent hips and knees from in front or behind** — the weakest part of Pure-Vision mode: at most 24% of the ones shown are right.
- [ ] **More than one person** in Pure-Vision mode, for group drill ([TD-30](docs/tech_debt.md)).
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
