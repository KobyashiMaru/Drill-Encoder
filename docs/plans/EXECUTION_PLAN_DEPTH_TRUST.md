# Trusted depth: execution plan v1

> **Status (2026-12-23):** approved by the owner on 2026-12-23 ("Build the fix first"), with OQ-1 (a), 3 trusted joints.
> S1 to S4 are done. **Open: S5, the check on a phone, and OQ-2 (§7).**
> **Branch:** `IPS_improvement_dev` at `eed53c5`.
> **Fixes:** TD-25 and TD-26 in [tech debt](../tech_debt.md).

## 1. Goal

A joint shows a distance that fits the body, or none.

Done when, on the recordings of §2 and in a new one with a standing person:

1. Fewer than 1% of the joints that have a depth are more than 1 m off. Today it is 3.5%.
2. The depth of a joint is read at the joint, also far from the middle of the picture.
3. The gate and the device check pass, and ToF mode stays above 24 IPS with `yolov11n-640` from a cool start.

## 2. Evidence

A separate copy of the app saved the raw depth, its confidence, the smoothed depth and the picture about three times per
second on a Pixel 8. Used here: 393 pictures with depth and a visible torso. "Off" compares a joint with the distance that
follows from the size of the torso in the picture, so it does not depend on the depth. That reference is itself about 0.2 m
rough, so "more than 1 m off" is the safer number.

### The cause of TD-25: depth that ARCore itself does not trust

ARCore rates each depth pixel from 0 to 255 and suggests to drop those below 128
([Frame](https://developers.google.com/ar/reference/java/com/google/ar/core/Frame)). The app does not read the rating.

| Trusted pixels (128 or more) in the depth image | Pictures | Joints > 0.5 m off | Joints > 1 m off |
| --- | --- | --- | --- |
| less than 2% | 5 | 51% | 35% |
| 2 to 10% | 30 | 44% | 15% |
| 10 to 20% | 79 | 16% | 8% |
| 20 to 40% | 164 | 5% | 0.4% |
| more than 40% | 115 | 7% | 1% |

The joints of one person were up to 10.1 m apart, in a depth image with 0% trusted pixels. That is the picture of TD-25.
It happens soon after the phone starts to move, and when it moves fast. After slow, steady movement the depth is good.

### A second bug: the depth is read at the wrong place (TD-26)

The camera picture is 640×480 and the depth image is 160×90. It shows only the middle 75% of the height. The app acts as if
both showed the same. ARCore's own conversion says so, and so do the pictures: the edges in both match best at exactly 75%
(0.46, against 0.18 for the full height).

Inside the shared part a joint is read up to 45 px too close to the middle, which is 19 cm at 2 m and 39 cm at 4 m. The
outer 12.5% on both sides have no depth at all, but the app gives them one. With the phone in landscape these are the top
and the bottom, so head and feet are hit first.

It did not cause the large errors. The fix alone does not lower them (3.5% to 3.6%), because a point closer to the middle is
often still on the torso. It matters for arms, legs and people who fill the picture.

### What was ruled out

- **The lookup itself:** the same calculation on the computer gives the same distances for 5,745 joints, to the millimeter.
- **The age of the skeleton:** it is about 100 ms older than the depth. That is 4 to 5 px with a still phone and 10 to 20 px
  with a moving one. A skeleton of the same age did not lower the large errors. Logged as TD-27.
- **ARCore's smoothed depth:** no better than the raw one for joints.

## 3. The change

Tried on the recordings, all with the correct place of the depth unless noted:

| Rule | Joints with depth | > 0.5 m off | > 1 m off |
| --- | --- | --- | --- |
| Today | 100% | 11.1% | 3.5% |
| Only trusted pixels, one by one | 67% | 7.4% | 1.7% |
| At least 3 trusted joints, each joint within 0.75 m of them | 70% | 6.0% | 0.32% |
| **At least 3 trusted joints, each joint within 1 m of them** | 71% | 6.5% | **0.35%** |
| At least 2 trusted joints, within 1 m | 83% | 6.8% | 0.64% |

The body as a whole is a better judge than each pixel: a pixel with a low rating is often right, if it fits the rest of the
body.

| Step | Change | Done when |
| --- | --- | --- |
| S1 | Read the depth at the place that `transformCoordinates2d` gives (`IMAGE_NORMALIZED` to `TEXTURE_NORMALIZED`). Outside the depth image: `null`. | Tests with a cropped depth image, and joints in the outer 12.5% have no depth |
| S2 | Read the confidence image, and keep the rating of each joint's depth. | Tests. `DEPTH_FUSE` stays at 0 to 1 ms on the phone |
| S3 | New pure class for the body rule: middle distance of the joints rated 128 or more. With fewer than 3 of them the person has no depth. Joints more than 1 m from the middle have none. | Tests, and the same numbers as above on the recordings |
| S4 | The device check fails when the joints of a person are implausibly far apart, and reports how many have a depth. | It fails with today's app on a bad moment, and passes with the fix |
| S5 | On the phone: a standing person at a measured 2 m and 4 m, whole body in view, then speed from the same battery temperature as before. | Rows in [benchmarks](../benchmarks.md), or recorded as not checked |

S1, S2 with S3, and S4 are one commit each, with their docs. No new dependency, and no push.

## 4. Open question

**OQ-1. How strict?**

- (a) **3 trusted joints.** About 29% of the joints have no distance, mostly in the first seconds and after fast movement
  (the last part was wrong, see §7).
- (b) **2 trusted joints.** About 17% have none, but about twice as many large errors remain.

*Recommendation: (a). For scoring a missing joint is easier to handle than a wrong one, as in the
[last depth plan](EXECUTION_PLAN_DEPTH_FIXES.md).*

## 5. Blast radius

- **Files:** `BodyMeasureEngine.kt`, `DepthSampler.kt`, a new class, the depth part of `MainActivity.kt`, tests,
  `device_check.py`, docs.
- **Contracts:** none change. `get3DJointPosition` still returns `{x, y, z}` or `null`. A joint without depth keeps
  `(0, 0, 0)` as today ([TD-3](../tech_debt.md)), but that now happens more often.
- **Undo:** revert the commits. Nothing is stored.

## 6. Not covered

- **More depth.** The fix removes wrong values and does not add right ones. A phone on a stand still has none (TD-21), and
  that is how drills are often filmed.
- **How sure the numbers are.** One phone, one room, one evening, mostly a sitting person whose legs were hidden. The limits
  were chosen on the same recordings that they are judged by, so S5 has to confirm them. Fast athletic movement is not tested.
- **TD-3 and TD-27.**

## 7. Findings while building

The real Kotlin code ran on the 393 pictures of §2 and gave the same result as the calculation behind §3 for all 6,681
joints. Two things differ from the plan:

- **0.6% of the joints are more than 1 m off, not 0.35%.** §3 counted only joints with a score above 0.5. The app measures
  all above 0.3. The goal of 1% is still met.
- **The rule drops more good depth than §4 says.** Of the 28% that lose their depth, 70% were within 0.5 m. It hits the
  case that matters most for drills: a phone held still, where ARCore's ratings fall.

| Joints with depth / more than 1 m off | All 393 | Phone and person move | Phone still, person still | Phone still, person moves |
| --- | --- | --- | --- | --- |
| Before | 100% / 3.5% | 100% / 1.3% | 100% / 0.7% | 100% / 0.3% |
| **3 trusted joints (built)** | 72% / 0.6% | 89% / 0.7% | 79% / 0.2% | **43%** / 0% |
| 2 trusted joints | 84% / 0.8% | 96% / 0.7% | 82% / 0.2% | **99%** / 0% |
| 3, and the last distance of the body counts for 2 s more | 85% / 0.9% | 97% / 0.7% | 84% / 0.1% | 89% / 0% |

**OQ-2. Stay with 3 trusted joints?** Two joints meet the goal as well, keep more depth, and are a change of one constant.
But in the 35 worst depth images they let some joints through, and a quarter of those are more than 1 m off. The last column is
one step of 20 s with a sitting person. *Recommendation: record S5 first and compare both on that new data, because all numbers here
come from the recordings that the rule was made with.*
