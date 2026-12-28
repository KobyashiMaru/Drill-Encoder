# Testing

```bash
python3 scripts/check.py
```

This is the completion gate. It does not start the app; the [device check](#device-check) does. It runs its checks at the same time and prints how long each took. A run
takes about 10 to 40 s, depending on what Gradle can reuse. `python3 scripts/check.py docs contracts` takes
about a second and is enough for a change to docs only.

| Check | Proves | Does not prove |
| --- | --- | --- |
| `docs` | Links, file names and `Class.member` names in the docs exist. The module map is complete. Every doc can be reached from `CLAUDE.md`. | That a description is true |
| `contracts` | The [downstream contracts](architecture.md#downstream-contracts), the menu options, the model files and the import rules hold. Every model file in the app went through the [model benchmark](model_benchmark.md) | Behavior |
| `gradle` | The debug app and the component tests build, lint finds no new errors, unit tests pass | Anything that needs a camera, ARCore or a real model run |

It ends with what did not run. Say the same in your report.

- **JDK:** the script uses `JAVA_HOME`, or Android Studio's own JDK if that is not set.
- **SDK:** it uses `android_app/local.properties` or `ANDROID_HOME`, then the usual install folder.
- **Known gaps** are listed in `KNOWN_GAPS` in the script with their [tech debt](tech_debt.md) id. When a
  gap is fixed, the check asks for the entry to be removed.
- **Roadmap age** is a warning. It never fails the gate.

## Unit tests

Each component has a class for normal cases and one for edge cases, with at least 8 tests each.

### On the JVM

In `android_app/app/src/test/`. The gate runs them.

| Component | Normal | Edge |
| --- | --- | --- |
| `PoseDecoder` | 11 | 14 |
| `DepthSampler` | 14 | 14 |
| `BodyDepth` | 19 | 25 |
| `BodyMeasureEngine` | 29 | 23 |
| `PipelineProfiler` | 12 | 10 |
| `Rotation`: choice of rotation | 10 | 9 |
| `Rotation`: keypoints back to the camera image | 10 | 10 |
| `Warmup` | 10 | 12 |
| `IpsCounter` | 9 | 10 |

- **Same results as `main`:** `MainReference.kt` is a copy of the decoding, depth and frame loop calculations of `main` at `873e827`.
  Tests compare it with the current code on random input. If a change is meant to alter results, limit the
  comparison to what stays the same and say why.
- **Android classes on the JVM:** `Log` and `Image` in `src/test/java/android/` replace the real ones, which only
  throw there. ARCore's `Frame` and `Camera` can be subclassed. Trace sections do nothing on the JVM.
- **Known gaps:** a test named after a tech debt id describes today's wrong behavior, so that a fix shows up.
  Change it in the commit with the fix.

### On a device

In `android_app/app/src/androidTest/`, for components that need Android itself. The gate only compiles them. The
[device check](#device-check) runs them first, as "component tests", in 2 to 3 minutes. They do not open the camera.

| Component | Normal | Edge |
| --- | --- | --- |
| `YoloDetector` | 12 | 13 |
| `ImagePreparer` | 9 | 10 |
| `YuvToRgbConverter` | 8 | 10 |
| `OverlayView` | 9 | 10 |
| `BackgroundRenderer` | 9 | 9 |
| `DisplayRotationHelper` | 8 | 9 |
| `ParticleView` | 9 | 9 |
| `StartActivity` | 9 | 11 |

- **`YoloDetector` and people:** each model has to find a person that the test draws, in all four positions of the
  phone, and nobody in an empty room. A drawing says nothing about the quality on real people. For everything around
  the model, tests use small models that copy the image to the output, so a test can write a person into the pixels.
  `scripts/make_test_models.py` makes them.
- **`GpuResultTest`** compares the GPU with the CPU for each model: the same people, sure joints within 3 pixels. It is
  skipped on a simulator, which has no such GPU. Run it on a phone after each [export](inference.md#export).
- **Same results as `main`:** apart from `YoloDetector`, whose parts are now `ImagePreparer` and `PoseDecoder`, these
  components are unchanged since `main`.
- **Start screen:** use `StartScreen` to open it. Espresso and `startActivitySync` wait for a still screen, and its
  particles never stop, so they hang.
- **Test names** have no spaces here. Android allows them only from API 30 on.

`MainActivity` has no unit tests. The device check covers it as a whole.

## Device check

```bash
python3 scripts/device_check.py            # a simulated Pixel 8
python3 scripts/device_check.py --window   # the same, visible
python3 scripts/device_check.py --phone    # a connected Pixel 8, compared with the last simulator run
```

It runs the [component tests](#on-a-device), then uses the app as a user does: menus, the four models, console, focus, turning, home and return, back, camera
permission, 3D. It fails on a crash, a freeze or an error in the log, and saves a screenshot for each check.
A run on the simulator takes about 6 minutes.

- **Simulator:** it needs an Android Studio virtual device with the Pixel 8 profile. The script boots a copy that
  forgets everything afterwards, and shuts it down.
- **Phone:** it installs the app and resets its camera permission. Unlock the phone first, and hold it with a person
  in view. In the 3D part move it slowly from side to side, because
  [without movement there is no depth](depth.md#the-phone-has-to-move). The script keeps the screen on.
- **Console:** the check opens and closes it but does not read it, because its text changes too often while a person
  is in view. The errors that it shows are in the log too.
- **A busy Mac** can starve the simulator. The script says so when other apps on it freeze too.
- **Other phones:** add the model to `PHONES` in the script.
- **New functions:** add a check to `CHECKS` in the same commit.
- **"3D, depth of a person"** needs three reports in which at least half of the joints have a depth. It fails at once when the
  joints of one person are more than 2 m apart, because the app has to drop such depth ([depth](depth.md#which-depth-to-believe)).

The simulator has no ARCore and its camera shows a made-up room without people. It proves that the app runs,
not that a result is right. Its speed says nothing about a phone.

## Drill test set

A small set of real drills, for tests of poses, depth and joint angles: about 150 images with different body
movements and 15 videos, mainly of marching and moving. It is in the folder `Drill-Library`, next to this repository, and its
`README.md` lists what each file shows.

- **Small on purpose.** The project is at an early stage. Take more from the owner's album as it matures: when a new
  feature needs a movement that the set does not have, or when a result depends on too few examples. Ask the
  owner before taking much more, and never copy the whole album.
- **Not only this data.** Squats, lunges and other general movements count too, also where the album has none. The set
  has pictures of a virtual person for these, with exact angles.
- **Test moving and standing drills.** Marching and spinning a rifle while moving are a large part of exhibition drill.
- **Private.** The files show other people. Never commit or publish them.
- **Drawn drills.** `simulation/` in the same folder draws moving and group drill with exact angles, and measures
  [how exact the joint angles are](joint_angles.md).
- **Real people with known joints.** `real/aspset/` in the same folder has the test part of ASPset-510, a public dataset (CC0): 60 clips of two athletes by day, without a rifle.
  Try a new angle solution on both, the drawings and these clips.

## What needs a phone

3D, depth, overlay position, warmup, speed, and the results of the GPU. After a change to one of these, connect a
[supported phone](../android_app/README.md), run `python3 scripts/device_check.py --phone`, and then look:

1. ToF mode, one person at 1.5 to 3 m, phone moving slowly: the skeleton follows the body, and the console shows
   plausible distances.
2. One person at a measured 10 m: the third number of each joint is near 10, or all three are 0.00.
3. In ToF mode, turn the phone to both landscape positions: the skeleton still follows.

In the 2D mode (menu choice "MiDaS") the skeleton is known to be [in the wrong place](tech_debt.md#the-2d-mode).

For speed, follow [profiling](profiling.md). If no phone is connected, report these as not checked.
