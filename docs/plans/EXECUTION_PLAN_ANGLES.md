# Trusted joint angles: execution plan v2

> **Status (2026-12-28): approved by the owner,** with the app unchanged for now. **S1 is done and reached its marks partly** ([result](#result-of-s1-2026-12-28)). **The owner set new steps in the evening** ([order](#the-order-since-the-evening-of-2026-12-28)): S0 waits until the training is done, and models go into the app in v0.3.0 and v0.3.1.
> **v1 (2026-12-26):** no app code was changed. Corrected on the same day: bent joints are much worse than the first
> draft said, so S0, S1, S4 and the goal now count them separately, and OQ-4 is new. Better pose models were then compared on the Mac (OQ-4).
> **v2 (2026-12-28):** the phone test is done and the choice is made: **large HRNet + transformer, held at 15 pictures per second.** S1 to S3, the goal
> and §6 now follow it, and OQ-5 is new. The numbers of §2 from the first test hold only for a lit hall. See [the wider test](#the-wider-test-2026-12-28).
> **Branch:** `IPS_improvement_dev` at `67a5b10`.
> **Evidence:** [joint angles](../joint_angles.md), reports on [the first test](../reports/JOINT_ANGLES_2026-12-26.md), [all conditions and real athletes](../reports/CONDITIONS_2026-12-28.md),
> [the phone](../reports/BENCHMARK_2026-12-27.md) and [the new training](../reports/RETRAIN_2026-12-28.md).

## 1. Goal

The [goal of the app](../../ROADMAP.md#goal-and-quality-bar): the camera watches people drill, and the app tells them about their pose and
angles, in several modes. All modes stand on one thing, angles that are right often enough. **This plan builds that, and one simple mode that
shows it.** Later modes get their own plans.

The owner's bar (2026-12-26): **good information in 80% of the cases is enough, 60% is somewhat acceptable.**

How this plan reads it:

- **Good** means that a shown angle is within 10° of the true one (OQ-1).
- The share counts over the angles that the app **shows**. How many it shows is always reported next to it, so that the bar is not
  reached by showing almost nothing.
- 80% or more: shown. 60 to 80%: shown as rough. Below 60%: not shown.

Done when, for one person within 7 m, seen from the side or turned by 45°:

1. On **real people** with measured angles, at least 80% of the shown hip and knee angles are good, and at least half of them are shown.
   **Bent joints (under 140°) are counted separately** and need at least 60%. Below that the app does not show them.
2. The same holds on drawn movements that were never used to build the network.
3. The phone keeps 15 IPS for 10 minutes (at least 14.5 in every 30 s), as today.

## 2. Evidence

### The wider test, 2026-12-28

48,600 drawn pictures in 36 scenes, and 60 clips of two real athletes with known joints ([report](../reports/CONDITIONS_2026-12-28.md)):

| Large HRNet + transformer | Within 10° | Shown when sure | Good, of these |
| --- | --- | --- | --- |
| Drawn, by day and indoors, phone at 0.4 to 1.3 m | 62 to 70% | 58% | 81% |
| Drawn, rain and mist | 59 to 62% | 49 to 52% | 74 to 76% |
| Drawn, night, also with mist or rain | 52 to 56% | 45 to 48% | 71 to 74% |
| Drawn, steep from above | 35 to 55% | 17 to 34% | 71 to 79% |
| **Real athletes, by day** | **61%** | **49%** | **72%** |

What this changes in the plan:

- **S0 stays, but it no longer comes from nothing.** On two real people the shown angles are good in 72%: "somewhat acceptable", not yet "enough". S0 now has to show the same for drill,
  with a rifle, a uniform and bent joints.
- **S1 also trains with steep views** (phone up to 5 m high), and sets the limits of "sure" on real people.
- **S4 also says when the conditions are bad:** night, thick mist and steep views.
- **A model that sees the picture is no shortcut.** RTMW3D-L and MediaPipe reach 47 to 53% on the same athletes.

### On the phone, 2026-12-28

In a test app without ARCore, on a phone that was also a Wi-Fi hotspot ([report](../reports/BENCHMARK_2026-12-27.md)):

| | IPS at the start / after 10 / 30 min | Whole phone | Battery after 30 min | Real athletes within 10° |
| --- | --- | --- | --- | --- |
| Large HRNet + transformer | 22.8 / 20.8 / 19.1 | 5.5 W | 39.9 °C | 61% |
| **The same, at most 15 pictures/s** | 14.8 / 14.9 / 14.8 | 4.5 W | 39.9 °C | **61%** |
| Small HRNet + transformer | 23.9 / 24.8 / 24.0 | 4.4 W | 38.4 °C | 59% |

- **The large HRNet passes the rule of OQ-4:** more than 15 IPS for 10 minutes.
- **After 20 to 30 minutes heat is the limit.** The phone reaches Android's level "severe" with the large HRNet, but not with the small one.
- **ARCore is not in these numbers.** S2 measures that first.

### The first test

The rest of this section is from drawn people in a lit hall.

### Where the bar is in the lit hall

`yolov26n-640` with a closer look and the network for one picture. The limits were chosen on some movements and tested on others:

| | Shown | Good (within 10°) |
| --- | --- | --- |
| All angles, no selection | 100% | 62% |
| **Only angles of which the network is sure enough** | **49%** | **84%** |
| of these: hip | 90% | 84% |
| knee | 47% | 84% |
| shoulder | 34% | 83% |
| elbow | 25% | 82% |

**This average hides the weak point.** Split by the true angle:

| | Shown | Good |
| --- | --- | --- |
| Hip, over 140° | 95% | 92% |
| **Hip, bent (under 140°)** | 74% | **34%** |
| Knee, over 140° | 57% | 88% |
| **Knee, bent** | 29% | **73%** |

Bent joints are measured too straight, and the pose model is the larger part of it. Adding the usual error for each measured angle brings bent hips to 51% and bent knees to
78% ([report](../reports/JOINT_ANGLES_2026-12-26.md#14-results-against-the-goal-of-80)).

With 15° as the measure, 67% are shown and 85% are good. A simple guess, always the usual angle of the joint, is within 10° in 35%.

The same limits on scenes that they were not chosen for (some of the movements are the same):

| Scene | Shown | Good |
| --- | --- | --- |
| Drill at night | 42% | 83% |
| Groups, only people who were found | 47% | 82% |
| Still positions | 49% | 81% |
| **Positions done slightly wrong** | 45% | **65%** |

The last row matters most for later. Where a person makes a mistake, the angles are only in the "somewhat acceptable" range.

### Which statistics help

| Process | Effect |
| --- | --- |
| Show only what the network is sure of | **62% to 84% good.** This is what reaches the bar, except for bent joints |
| Put the phone at the side or at 45° | Knees within 10°: 76 to 80%, against 44 to 46% from in front or behind |
| Average over a whole movement | Little: 62% stays 62%, or 61% becomes 64% with the network for 13 pictures. The error is mostly the same in each picture, so an average keeps it |
| Compare a movement in time | As a whole, the curve of a joint is at most 0.07 s early or late in 92% of 334 curves. Of the single bends, only 66% are found |
| Compare a step with the step before | Differs by less than 5° in 84%. The drawn steps were exactly equal, so this shows how steady the measurement is, not how well it finds a change |

### What each kind of information can reach

| Information | Today | Verdict |
| --- | --- | --- |
| Nearly straight hip and knee, one person | 88 to 92% good, 57 to 95% shown | Reaches the bar. **This plan** |
| Bent knee | 73% good, 29% shown | Rough. **This plan** has to improve it |
| Bent hip | 34% good | **Not yet.** Shown only if S1 brings it to 60% |
| Rhythm: early, late, even steps | A whole movement within 0.07 s in 92% of the curves, but one bend in three is missed | Next mode, after bent joints are better |
| Shoulder and elbow | Good when shown, but shown in only 25 to 34% | Shown when sure. No promise |
| "This angle is wrong", against a model performer | From the side 84% of 44 warnings were right, but only 20% of the mistakes were found. From 45° 64% were right | Not yet |
| Everybody in a formation | Most people in a platoon are not found | Not yet |

## 3. The change

| Step | What | Goes on when |
| --- | --- | --- |
| **S0. Real people first.** No app change | One person holds about 10 positions, **half of them with clearly bent hips and knees** (high step, kneel, lunge, squat). The owner measures both hips, knees and elbows with a goniometer, and films each position from the side and from 45°. The Mac runs the same models | At least 80% of the shown hips and knees are good: go on. 60 to 80%: go on and choose new limits. **Below 60%: stop.** The pose model has to improve first, and this plan changes. Bent joints are counted separately. If only they are below 60%, as in the drawn drill, the plan goes on and S1 starts with bent joints |
| **S1. Better transformer.** On the Mac, no app change | Train the transformer for the large HRNet again: more squats, lunges and jumps, steep views (phone up to 5 m high) and wrong phone heights. Correct the usual error of bent joints. Choose the limits of "sure" on real people | On newly drawn movements by day and indoors: 80% good, at least half of the hips and knees shown. Bent hips and knees at least 60% good. Steep views at least 50% within 10° (today 35 to 55%). On the real athletes: more than 72% of the shown angles good, with the limits chosen on one athlete and checked on the other |
| **S2. On the phone, without display** | A new engine class for HRNet on the graphics chip and the transformer on the processor, with its own output type: 8 angles and how sure each one is. Held at 15 pictures per second. **Its speed next to ARCore is measured first**, before anything else is built | Same angles as on the Mac to 1°. 15 IPS for 10 minutes inside Drill Encoder. If the large HRNet does not keep that, the small one takes its place (59% instead of 61% on real athletes) |
| **S3. Follow the person** | HRNet needs a cut-out of the person. `yolov26n-640` finds the person at the start and when it is lost, then `ImagePreparer` cuts out from the joints of the picture before | The person is found again within 1 s after leaving the picture. Left and right mixed up at most half as often as today in the dark practice videos. The speed of S2 holds |
| **S4. First mode: live angles** | Hip and knee angles next to the joints, elbow and shoulder when sure. A dash when not sure, and for bent hips if S1 did not reach 60%. A hint where to put the phone | The device check passes. Looked at on the phone by the owner |
| **S5. The same people again** | S0 repeated through the app, on a stand | The three points of §1 |

S0 gives 80 hip and knee angles, of which about 55 would be shown. That tells the share to about ±10 percentage points, enough to tell 80% from 60%. A
goniometer is itself a few degrees off.

### Result of S1, 2026-12-28

On 18 new drawn movements and the two real athletes ([report](../reports/RETRAIN_2026-12-28.md)):

| Mark | Result | Reached? |
| --- | --- | --- |
| By day and indoors 80% good, half of the hips and knees shown | Hips and knees 54% shown with 78% good, or 39% with 82%. All angles 74 to 79% good | No, narrowly. **From the side or at 45° yes:** 67% with 80%, or 49% with 86% |
| Bent hips and knees at least 60% good | 60 to 61%. Knees 71 to 80%, **hips 51 to 56%** | Just, but not for hips alone. From the side or at 45°: hips 64 to 68% |
| Steep views at least 50% within 10° | 56% by day, 35% in the dark and wet | By day only |
| Real athletes: more than 72% of the shown angles good | 78% with 28% shown, or 75% with 44% shown | Yes |

On the phone the new transformer is as fast as the old one: 23.4 IPS on average over 10 minutes on battery, without ARCore ([test](../reports/RETRAIN_2026-12-28.md#on-the-phone)).

What follows for the next steps:

- **S0 decides.** It films from the side and from 45°, the views where S1 reached its marks. The [filming sheet](S0_FILMING_SHEET.pdf) says how and has the table for the measured angles.
- **S4 shows hips only from the side or at 45°,** and asks the user to move the phone otherwise. From in front or behind, 15% of the bent hips would be shown as straight.
- **If bent joints fail in S0, the search for the joints has to improve,** not the transformer: exact joints would give 73% instead of 56%.

**Later modes, each with its own plan, in the order of the evidence:** rhythm and even steps, comparison with a model performer, groups.

## 4. Kept from drifting

- **Every step names the information that it makes better**, and is measured as a share of good information. A better number that no user sees
  does not count.
- **An angle has to beat a simple guess.** Someone who knows the drill and never looks is right to 10° in 69% of the hips and 50% of the knees. The
  camera already does better, even without any selection: 79% and 64%. For shoulders and elbows it does not yet (60% and 44%, against about 90%). The app must
  show what it saw, not what the drill should look like.
- **Not part of this:** absolute distance, the autofocus laser, phase detection, two cameras and a depth model. None of them brought the angles
  to the bar.

## 5. Open questions

| | Options | Recommendation |
| --- | --- | --- |
| **OQ-1.** When is an angle good? | (a) within 10°. (b) within 15°: about two thirds of the angles are shown instead of half, but a mistake of 15° then counts as right | (a). It can be relaxed for single modes |
| **OQ-2.** Where does the mode go? | (a) It becomes the planned Pure-Vision mode, in place of the menu choice "MiDaS", without a depth model. (b) A part of ToF mode. (c) A third choice | (a). It works on a stand, which ToF mode does not, and the angles need no depth. It would use the fast pipeline of ToF mode and take tilt and focal length from ARCore |
| **OQ-3.** What does the user see when an angle is not sure? | (a) A dash. (b) The angle in grey | (a). A wrong number is remembered, a dash is not |
| **OQ-4.** What about bent hips? | (a) Compare better pose models on the Mac in S1. This needs downloads, and a new model in the app needs its own go. (b) Go on with today's model, without bent hips | **Compared on 2026-12-26:** HRNet with a small transformer is better at everything: 66% (small HRNet) or 70% (large HRNet) of all angles within 10° instead of 62%. Bent hips rise from 30% to 36% or 40%, still below the bar ([report](../reports/JOINT_ANGLES_2026-12-26.md#15-results-five-solutions-compared)). Next: measure both on the phone. Take the large one if it keeps 15 IPS for 10 minutes, else the small one. **Decided by the rule on 2026-12-28:** the large one keeps 20.8 IPS after 10 minutes in a test app ([report](../reports/BENCHMARK_2026-12-27.md)), and it was also the best on real athletes |
| **OQ-5.** The large HRNet makes the app about 60 MB bigger. Is that fine? | (a) Large HRNet, 68 MB with its transformer. (b) Small HRNet, 15 MB: cooler and faster, 2 to 5 points fewer good angles, and 37% instead of 49% of the angles shown on real athletes | (a). The angles decide, and the small one stays as the replacement. The project behind the weights of the large one has the MIT licence, but the weights have no licence text of their own. This has to be cleared before a release |

## The order since the evening of 2026-12-28

The owner's words: the training is not done yet, because the rifle still has to be marked as additional joints. So the filming (S0) comes after it.

| Step | Done when |
| --- | --- |
| 1. The old transformer goes. Every solution gets the new one | All went through the [model benchmark](../model_benchmark.md) again |
| 2. Lock in a few solutions for the Pure-Vision mode | **The owner has reviewed and chosen them** |
| 3. Pack them into the app, release v0.3.0 | The gate and the device check pass. This holds S2: 15 IPS inside the app, next to ARCore or without it |
| 4. Mark the rifle as additional joints in all training data | The drawings give them exactly |
| 5. Train all models again and run the benchmark | Same marks, plus one for the rifle, which has to be agreed on |
| 6. Pack them into the app, release v0.3.1 | As in 3 |

Until S0 is done, **no number here comes from real drill with measured angles.** That stays on every result.

## 6. Blast radius

- **Contracts:** `Person`, `Keypoint` and the results of `BodyMeasureEngine` stay as they are. The angles get their own type. OQ-2 (a) changes one value of
  the extra `INFERENCE_METHOD`, which needs the owner's go.
- **Files:** a new engine class and its tests, `ImagePreparer.kt`, `MainActivity.kt`, `OverlayView.kt`, `StartActivity.kt`, two new model files (about 68 MB).
- **ToF mode** stays as it is.
- **Speed:** measured in a test app without ARCore. With ARCore it will be lower. HRNet replaces YOLO in this mode, it does not run next to it in each picture.

## 7. Not covered

- Judging a drill, scores and warnings about mistakes
- More than one person
- Real uniforms and rifles beyond what S0 and S5 film
- Phones other than the Pixel 8
