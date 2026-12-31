# Drill Encoder

Android app that improves the posture of athletic drills with 3D pose estimation. YOLOv11-Pose finds
17 keypoints in each camera frame, and ARCore raw depth turns them into 3D joints in meters. Pure-Vision mode gives the angles of 8 joints from
the camera alone. Today the app detects, measures and draws. Scoring, segment analysis and video playback come later and will read
the same `Person` / `Keypoint` stream.

This file is a map. Open the doc that the task needs.

## What holds everywhere

- **The goal decides**: the camera watches people drill, and the app tells them about their pose and angles. Good information in 80%
  of the cases is enough, 60% is somewhat acceptable ([goal and quality bar](ROADMAP.md#goal-and-quality-bar)). A plan names
  the information it makes better, and measures it against this bar.
- **Downstream contracts stay stable**: `Person` / `Keypoint`, the `{x, y, z}` array or `null` from
  `BodyMeasureEngine.get3DJointPosition`, `x3d` / `y3d` / `z3d`, and the intent extras from
  `StartActivity` to `MainActivity`. Later features build on them, so a change needs the owner's
  approval first.
- **Nothing throws out of the frame loop.** A failed measurement returns `null` and the frame goes on.
  Camera and depth images are often unavailable during startup, and that is normal.
- **Avoid new allocations per frame** in the frame loop, `YoloDetector` and `BodyMeasureEngine`. Garbage
  collection pauses show up as dropped frames.
- **Each engine object belongs to one thread.** See the thread table in [docs/architecture.md](docs/architecture.md).
- **A speed claim needs a measurement on a phone**, recorded in [docs/benchmarks.md](docs/benchmarks.md). The phone
  throttles within 60 to 90 s, so compare only cold runs that started at the same battery temperature. The numbers to
  beat, ToF mode on a Pixel 8: 24 to 30 IPS from a cool start, about 17 after 10 minutes.
- **Docs change in the same commit as the code they describe.**

## Working with the owner

- A change to app behavior, a contract, the build or a dependency starts with a plan in [docs/plans/](docs/plans/README.md)
  and waits for an explicit go. If the plan changes on the way, ask again. Doc fixes and tests can go
  ahead.
- Commit and push only when asked.

## Commands

- `python3 scripts/check.py`: the gate. Finds the JDK, then runs the docs, contract, build, lint and
  unit test checks, and lists what it could not run.
- `python3 scripts/device_check.py`: runs the component tests and the app on a simulated Pixel 8. With `--phone`, on a connected one.
- `python3 scripts/profile_summary.py <logcat file>`: stage timings as a table.
- `python3 scripts/model_bench.py NAME`: the benchmark that every new or updated model goes through first.
- In `android_app/`, `./gradlew installDebug` installs on a phone. It needs `JAVA_HOME`; without one, use
  `/Applications/Android Studio.app/Contents/jbr/Contents/Home`.

## What to read

| Task | Read |
| --- | --- |
| Find a file, a thread or a coordinate space | [docs/architecture.md](docs/architecture.md) |
| Model, delegates, keypoint decoding | [docs/inference.md](docs/inference.md) |
| A new or updated model: does it fit? | [docs/model_benchmark.md](docs/model_benchmark.md) |
| 3D positions, depth gaps, warmup | [docs/depth.md](docs/depth.md) |
| Joint angles in the app: Pure-Vision mode, what it shows | [docs/pure_vision.md](docs/pure_vision.md) |
| Joint angles: how exact, and what helps | [docs/joint_angles.md](docs/joint_angles.md) |
| Preview, skeleton, rotation | [docs/rendering.md](docs/rendering.md) |
| Speed (IPS) | [docs/profiling.md](docs/profiling.md), [docs/benchmarks.md](docs/benchmarks.md) |
| Tests, and what needs a phone | [docs/testing.md](docs/testing.md) |
| Real drills to test with (a small set for now, more as the project matures) | [docs/testing.md](docs/testing.md#drill-test-set) |
| Drill rifles and sabers: kinds, sizes, parts, colors, tassels, how they go together | [docs/rifle_reference.md](docs/rifle_reference.md) |
| Plans and commits | [docs/workflow.md](docs/workflow.md) |
| Known gaps, before you call something a new bug | [docs/tech_debt.md](docs/tech_debt.md) |
| Current status and next step | [ROADMAP.md](ROADMAP.md) |

## Done means

The gate passes, the docs match the code, and the report says what was not checked. A change to the app
also passes the device check. If it affects camera, depth or speed and no phone was connected, say so.
