# Unit and device tests: execution plan v1

> **Status (2026-12-23):** approved by the owner on 2026-12-23. All steps are done. **Three checks by eye on a
> real Pixel 8 are open** (§8).
> **Branch:** `IPS_improvement_dev` at `635defa`.

## 1. Goal

Asked for by the owner on 2026-12-23: unit tests for each component, with at least 8 normal and 8 edge cases,
checked against `main`; and a check that everything runs on a device, for now a Pixel 8.

Done when every component in §4 has its 16 tests, and the simulator and a real Pixel 8 agree.

## 2. Evidence

From a prototype in a scratch copy, run on the simulated Pixel 8 on 2026-12-23:

- Every remaining component can be tested with JUnit alone. ARCore's classes can be subclassed, `ImageReader`
  makes real YUV and depth images, and OpenGL draws into memory. No mocking library is needed.
- Both models load and run on the simulator. On a drawn figure the best score was 0.03, so a drawing cannot
  stand in for a person.
- A test that opens `StartActivity` from inside hangs, because its particles never stop.
- The prototype found TD-18 and confirmed TD-9 in [tech debt](../tech_debt.md).
- Robolectric, the usual way to run such tests without a device, needs about 300 MB of downloads and runs neither
  the models nor RenderScript. Not used.

## 3. Done without a build change

- `PoseDecoder`, `DepthSampler`, `BodyMeasureEngine`, `PipelineProfiler`: 87 tests on the JVM.
- `scripts/device_check.py`: the integration check, on the simulator or a phone, as part of `pre-pr`.

## 4. Steps that need the go

Each step is one local commit and passes the gate.

| Step | Change | Tests |
| --- | --- | --- |
| S1 | Move the rotation of keypoints, the choice of rotation, the warmup zones and the IPS counter from `MainActivity` into a pure file. No change in behavior; compared with a copy of `main`. | 8 + 8 for each of the four, on the JVM |
| S2 | Build: add JUnit and `androidx.test:runner:1.6.2` for device tests only. Neither goes into the app. The device check runs these tests too. | |
| S3 | | 8 + 8 each for `YoloDetector`, `YuvToRgbConverter`, `OverlayView`, `BackgroundRenderer` |
| S4 | | 8 + 8 each for `DisplayRotationHelper`, `ParticleView`, and the choices of `StartActivity` |
| S5 | Delete `ImageUtils.kt`. Nothing calls it (TD-10). | |
| S6 | Run everything on a real Pixel 8 and record the result. | Needs the owner's phone |

Tests for TD-9, TD-17 and TD-18 describe today's behavior. Fixing them is not part of this plan.

## 5. Downloads

`androidx.test:runner:1.6.2` from Google's Maven repository: 0.3 MB, plus its own small dependencies, whose size
was not measured. JUnit is already here.

## 6. Open questions

| Id | Question | Recommendation |
| --- | --- | --- |
| OQ-1 | Which photo shows that a person is found? | One from the owner, of a person in a drill. Until then the tests cover images without people and the agreement of both models. |
| OQ-2 | Test `ImageUtils.kt` or delete it? | Delete. Tests would keep unused code alive. |

## 7. Risks

- **S1 touches the frame loop.** The comparison with `main` covers the calculations, and the device check covers
  the 2D loop. The 3D loop needs the phone, so S1 counts as open until S6.
- **The runner was not part of the prototype**, which used a small one of its own. If it does not fit, that one
  replaces it, without a download.

## 8. Result

2026-12-23, on the simulated Pixel 8:

- 167 tests on the JVM and 132 on the device, at least 8 normal and 8 edge cases for each part in §3 and §4.
- S1 gives the same results as `main` on random input. All 9 device checks that need no ARCore pass.
- To test the tests, one line at a time was broken: 12 changes in `FrameLogic.kt` and 3 in each of the seven
  components of S3 and S4. Every change made at least one test fail.
- The runner fitted. It and what it needs are 0.4 MB of downloads.
- New gaps found: TD-19 (the IPS label is rounded up) and TD-20 (turning the start screen).

2026-12-23, on a real Pixel 8 with Android 16 (S6):

- All 132 component tests pass, and 8 more checks agree with the simulator. The 3D mode runs with both models, so
  the 3D loop with the code moved in S1 works.
- "3D, depth of a person" failed in the full run, because the phone stood still and then
  [has no depth](../depth.md#the-phone-has-to-move). It passed when run alone with the phone moving. The camera
  then saw photos of people on a laptop, so this shows that lookups work, not that distances are right.
- From the screenshots: in ToF mode the skeleton is on the person with the phone sideways. In 2D mode it is not,
  upright (TD-8) or sideways (TD-24).
- New gaps: TD-21 to TD-24. The 2D ones are in `main` too.

Open:

- By eye on a phone: whether the distances of a real person are right, the person at a measured 10 m, and the
  second landscape position.
- OQ-1. No test shows that a real model finds a person. On the phone it did, in both modes.
