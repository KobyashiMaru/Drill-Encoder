# Pure-Vision mode in the app: execution plan for v0.3.0

> **Status (2026-12-30): approved, with all three solutions.** The owner locked in the large HRNet, the small HRNet and YOLO, each with its new transformer, and asked for the release ([§2](#2-what-the-owner-decides)).
> **Released on 2026-12-30 without step 3's measurement on a phone,** which the owner decided because no phone was at hand ([TD-32](../tech_debt.md)). 15 IPS for 10 minutes is still open.
> How it works today: [pure vision](../pure_vision.md).
> **Branch:** `IPS_improvement_dev`.
> **Evidence:** [model benchmark](../model_benchmark.md), [the new training](../reports/RETRAIN_2026-12-28.md), [the phone](../reports/BENCHMARK_2026-12-27.md).
> **Comes from:** S2 to S4 of the [angle plan](EXECUTION_PLAN_ANGLES.md#3-the-change), in the [order of 2026-12-28](EXECUTION_PLAN_ANGLES.md#the-order-since-the-evening-of-2026-12-28).

## 1. Goal

A user puts the phone on a stand, picks "Pure Vision", and sees the angles of hips, knees, elbows and shoulders of one person next to the joints, while the
person moves. An angle that is not sure enough shows a dash.

This is the first time that the app itself gives the information of the [goal](../../ROADMAP.md#goal-and-quality-bar): the pose and its angles.

## 2. What the owner decides

**Decided on 2026-12-30** with "lock in all 3, push the branch and merge back to main. Then release the app":

| | Decision |
| --- | --- |
| D1 | **All three solutions.** The recommendation was two. The large HRNet is the default |
| D2 | As recommended: "Pure Vision" takes the place of "MiDaS", and the model menu lists the solutions |
| D3 | As recommended: without ARCore |
| D4 | **(a) Publish all three, and name the sources and licences** in the [app](../../THIRD_PARTY.md) and the repository. The recommendation was (b) if others may use the app |
| D5 | As recommended: "Test version: side view works best", and a dash for what is not sure |

What was known before the decision:

### D1. Which solutions go into the app

All went through the [same benchmark](../model_benchmark.md#results). The shares are angles within 10° of the true one:

| | Large HRNet | Small HRNet | YOLO |
| --- | --- | --- | --- |
| Real athletes | **63%** | 62% | 60% |
| Hips and knees by day | **63%** | 58% | 58% |
| Bent hips and knees by day | **50%** | 42% | 42% |
| Rain, mist, night | **51%** | 46% | 41% |
| Side view: hips and knees shown, right of those | **51%, 84%** | 40%, 80% | 46%, 81% |
| Side view: right of the bent ones shown | **67%** | 34% | 43% |
| Slowest 30 s in 10 minutes | 22.5 IPS | 22.7 IPS, with the old transformer | not measured. YOLO + CNN: 20.8 |
| Whole phone, plugged in, with a hotspot | 5.5 W | **4.4 W** | not measured. YOLO + CNN: 5.2 W |
| After 30 minutes | Android's heat level "severe" | **stays below** | not measured |
| Bigger app | 62 MB | 9 MB | **4 MB** |
| Licence of the joint model | unclear (D4) | unclear (D4) | AGPL-3.0, already in the app |
| Verdict | **Fits, with limits** | Does not fit: bent joints | Does not fit: bent joints |

**Recommendation: two solutions.**

1. **"Precise": large HRNet + its transformer.** The default, and the only one that fits.
2. **"Cool": small HRNet + its transformer,** for long practice and when the phone gets hot. It is the coolest, and better than YOLO in bad light, from above and on real people. It has to hide bent
   joints more strictly. Before it goes into the app, it needs its own 10 minutes on the phone, because the gate asks for them.

**Left out:** YOLO + transformer, unless D4 rules out both HRNets. YOLO + CNN and the old transformer are worse at everything that counts. YOLO itself stays, because it finds the person.

### D2. What the menu shows

The menu "MiDaS" has never done anything of its own ([TD-4](../tech_debt.md)). **Recommendation:** "Pure Vision" takes its place. This changes one value of the intent extra
`INFERENCE_METHOD`, which is a [contract](../architecture.md#downstream-contracts). With "Pure Vision", the model menu lists the solutions of D1 instead of the YOLO files.

### D3. With or without ARCore

| | Without ARCore (recommended) | With ARCore, as the angle plan said |
| --- | --- | --- |
| Speed | Measured: this is how the test app ran | Not measured, lower |
| Phone on a stand | Works | ARCore needs movement to start, and reports no depth on a stand |
| Tilt of the phone | Gravity sensor | ARCore |
| Focal length | Camera data of Android | ARCore |
| Height of the phone | A usual height of 1.3 m, later a choice in the menu. A height that is 30% wrong costs about 1 point | Only when ARCore finds the floor |

### D4. The licence of the joint model

The repository and its releases are **public**, so v0.3.0 publishes the weights. The project behind the large HRNet has the MIT licence and the one behind the small HRNet Apache-2.0, but neither
says anything about the weights themselves. Both were trained on COCO pictures. YOLO is AGPL-3.0, and has been in the app since v0.1.0.

| Option | What it means |
| --- | --- |
| (a) Publish, and name the source and its licence in the app and the README | Common for research projects. A risk remains, because nobody has said yes for the weights. What is published once cannot be taken back |
| (b) Ask the authors first | Clean, but the public release waits for an answer. Until then, v0.3.0 can run on the owner's phone, with the model files outside the repository |
| (c) Publish only YOLO + transformer | Nothing unclear is published, but this solution does not fit |

This is no legal advice. **Recommendation: (b)** if the app may ever be sold or used by others, **(a)** if it stays a private research project and the owner accepts the risk.

### D5. What the app says about its own limits

**Recommendation:** a fixed line in this mode, "Test version: side view works best", and a dash for bent hips from in front or behind. Real drill with measured angles is not tested yet (S0).

## 3. The change

| Step | What | Done when |
| --- | --- | --- |
| **1. Engine** | `PoseAngles.kt`: cut-out, joint model on the graphics chip, the last 27 pictures, transformer on the processor. Its own output type with 8 angles and how sure each is. No import of UI classes. The calculations go into a pure file with unit tests | The same recorded joints give the same angles as on the Mac, to 1° |
| **2. Follow the person** | YOLO finds the person at the start and when lost, then the cut-out follows the joints of the picture before. The largest person counts | Unit tests for lost and found again. Found again within 1 s on the phone |
| **3. Camera** | CameraX in two steps on two threads, as ToF mode does it, at most 15 pictures per second for the transformer | **15 IPS for 10 minutes on a Pixel 8**, slowest 30 s at least 14.5, recorded in [benchmarks](../benchmarks.md) |
| **4. Display** | Angles next to the joints, a dash when not sure | The device check passes, and the owner has looked at it on the phone |
| **5. Release** | Version 0.3.0, version history, APK | After the owner's yes to the APK |

Steps 1 to 3 have no effect on the other modes. If step 3 misses its mark, the smaller solution of D1 takes the place of the large one, and the owner hears of it before the release.

## 4. Blast radius

- **Contracts:** `Person`, `Keypoint`, `get3DJointPosition` and `x3d`, `y3d`, `z3d` stay. The angles get their own type. Only D2 changes a contract.
- **Files:** `PoseAngles.kt`, a pure file for its calculations and their tests are new. `MainActivity.kt`, `StartActivity.kt`, `OverlayView.kt` and the docs change.
- **Dependencies:** none new. The test app uses the same LiteRT libraries as Drill Encoder.
- **Size:** the APK of v0.2.0 has 44 MB. The two recommended solutions add about 71 MB. The largest file has 58 MB: GitHub warns above 50 MB and refuses above 100 MB.
- **ToF mode** stays as it is.
- **v0.3.1** replaces the model files again, after the rifle is trained. The engine reads how many joints a model has from the file, so that added joints need no second change here.

## 5. Not covered

- The rifle: v0.3.1
- More than one person, judging a drill, scores
- Real drill with measured angles (S0), which waits until the rifle is trained
