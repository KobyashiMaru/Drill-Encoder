# Body-size check: execution plan v1

> **Status (2026-12-24):** approved by the owner on 2026-12-24 ("Build it"), with OQ-1 (a), a threshold of 64, and OQ-2 (a), no
> distance when neither torso nor legs are visible. S3 showed that OQ-2 (a) drops too many people, so on the same day the owner
> approved OQ-3 (a), shoulders and upper arms ("build the fix"). S1, S2 and that fix are done. S3 is done: distances against the floor (§8, §9), and
> the speed ([benchmarks](../benchmarks.md#with-the-body-size-check)). **Completed**, with the open points named in §9.
> **Branch:** `IPS_improvement_dev` at `8f9bde1`.
> **Follows:** [Trusted depth](EXECUTION_PLAN_DEPTH_TRUST.md). S3 here also covers its open step S5, a person at a measured
> distance.

## 1. Goal

More people get a distance at 4 to 5 m, and nobody gets the distance of an object that is much closer to the phone.

Done when:

1. The finished code gives the numbers of §3 on the same recordings: at 4 to 5 m at least 50% of the people have a distance
   (today 22%), and at 2 to 3 m not fewer than today (71%).
2. On a phone, a person at a measured 2 m and 4 m is shown within 0.2 m and 0.4 m.
3. On a phone, a person behind or beside a close object never gets the distance of that object, also while the phone turns.
4. The gate and the device check pass, and ToF mode stays above 24 IPS with `yolov11n-640` from a cool start.

## 2. Evidence

Recorded on a Pixel 8 with a separate copy of the app, as in the last plan. One person counts once per picture, and only depth
that is at most 1 s old counts. The recordings show people, so they are not in the repository.

| Recordings | People | Distance by body size |
| --- | --- | --- |
| The three of the last plan, 2026-12-23. Mostly one sitting person in one room | 322 | 2 to 3 m |
| New, 2026-12-24. An event, seen past a wooden shelf close to the phone | 886 | 4 to 7 m |

"Off" means that the distance differs by more than 30% from what the size of the torso in the picture suggests (44 cm from
shoulders to hips). That judge is itself only good to about 15%, and it needs a visible torso, so "off" counts fewer people.

### 128 is too strict beyond 3 m

| Rule | 2 to 3 m: have a distance | off | 4 to 5 m: have a distance | off |
| --- | --- | --- | --- | --- |
| **128, 3 joints (today)** | 71% | 2 of 214 | 22% | 3 of 64 |
| 64, 3 joints | 79% | 7 of 236 | 58% | 8 of 170 |

At 4 to 5 m, 64 gives more than twice as many people a distance, and the share that is off stays at 5%. A higher value makes it
worse there: with 192 only 4% have a distance, and 27% of those are off.

### No threshold catches joints that land on something close

In the new recording 40 people would get less than 1.5 m with a threshold of 64, although most of them stand 4 to 7 m away. Their
joints lie on the shelf. The pictures show two reasons: the edge of the shelf hides a part of the person, or the phone turned and the
skeleton, which is about 100 ms old, landed beside the person ([TD-27](../tech_debt.md)). 32 of the 40 come from the step in which the
phone moved fast.

ARCore rates the shelf very well, because it is close and has structure. The rule only asks whether the joints agree with each other,
and on a shelf they do. So beyond 5 m today's rule is wrong for 17 of 28 people.

The size of the body in the picture needs no depth, so it can tell a shelf at 0.9 m from a person at 6 m.

### What was ruled out

- **A rule for the whole picture** ("at least 20% of the pixels are trusted"). It was the best one on the old recordings. On the new
  one 17% are off at 4 to 5 m, because the shelf alone makes a picture look good.
- **Two cameras.** ARCore 1.52 offers 9 camera setups on this phone, none with two cameras and none with a depth sensor.
- **The load of the pose model.** ARCore trusted 58% of its depth with the model running, and 53% and 62% in the steps before and
  after without it.
- **Depth Anything 3 as the judge.** It is within 5 cm at 0.6 to 0.7 m, measured on a laptop of known size. Beyond 4 m it placed
  the same person anywhere from 4.5 to 6.2 m. It was used only for comparison on a Mac. Its license forbids commercial use
  (CC BY-NC 4.0), so it is not a part of this plan.

## 3. The change

1. A joint counts as trusted from a rating of **64**, not 128. At least 3 trusted joints, 1 m reach and 1 s age stay.
2. **The body-size check.** The torso (44 cm), each thigh and each shin (42 cm) give a distance from their length in the picture. The
   shortest of these distances counts, because a part that points at the camera looks shorter and so farther away, never closer.
   When ARCore's distance of the body is below 0.5 or above 1.5 times that, the person has no depth.

```text
distance by size = real length / length in the picture, with (x / fx, y / fy) for each end
```

The same rule, calculated on all recordings of §2:

| Rule | 2 to 3 m: have a distance | off | 4 to 5 m: have a distance | off | over 5 m: have a distance | off |
| --- | --- | --- | --- | --- | --- | --- |
| Today | 71% | 2 of 214 | 22% | 3 of 64 | 5% | 17 of 28 |
| 64 without the check | 79% | 7 of 236 | 58% | 8 of 170 | 15% | 24 of 81 |
| **64 with the check** | 73% | 1 of 230 | **56%** | **0 of 162** | 11% | 1 of 58 |

The limits are loose on purpose. A child with a torso of 30 cm looks 1.5 times as far away as it is, which gives a ratio of 0.68, and
that passes. Torso, thighs and shins all have to point more than about 60° at the camera before a right distance is dropped.

| Step | Change | Done when |
| --- | --- | --- |
| S1 | A pure function in `BodyDepth` for the distance by size, not used yet. Parts count when both ends have a score above 0.5. | Tests: each part alone, the shortest distance wins, a part of length 0, low scores, nothing visible |
| S2 | `TRUSTED_RATING` 64, and `measurePerson` drops a person who fails the check. The profiler line gets `size=NN%`, the share of people dropped by it. | Tests: the shelf (17 joints rated 255 at 0.9 m, body at 6.4 m) gives no depth, a child at 3 m keeps it, both limits. The real Kotlin code gives the table above on the recordings |
| S3 | On the phone, moving slowly: a person at a measured 2 m and 4 m, partly behind a chair or a table, beside one while the phone turns, and bending toward the phone. Then speed from the same battery temperature as the baseline. | Rows in [benchmarks](../benchmarks.md) and a result here, or recorded as not checked |

S1 and S2 are one commit each, with tests and docs (`depth.md`, `profiling.md`). S3 is a third commit with the results. No new
dependency, and no push.

## 4. Blast radius

- **Files:** `BodyDepth.kt`, `BodyMeasureEngine.kt`, `PipelineProfiler.kt`, their tests, docs. `device_check.py` stays as it is,
  because `size=` comes at the end of the line that it reads.
- **Contracts:** none change. `get3DJointPosition` still returns `{x, y, z}` or `null`, and a joint without depth keeps `(0, 0, 0)`
  ([TD-3](../tech_debt.md)).
- **Speed:** a few square roots per person. The focal length is already read for each joint and is kept in a field, so there is no
  new allocation. `DEPTH_FUSE` should not change by more than 1 ms.
- **Undo:** revert the commit of S2. Nothing is stored.

## 5. Open questions

**OQ-1. Which threshold?**

- (a) **64.** It was on the list before the new recording was made, so that recording is a fair test of it.
- (b) **32.** With the check it gives 76% at 2 to 3 m and 64% at 4 to 5 m, with 2 of 238 and 0 of 186 off. It was tried only after
  seeing the data, and it relies more on the check, which is new.
- (c) **128 with the check.** The safest step: only wrong distances go away. At 4 to 5 m it stays at 21%.

*Recommendation: (a). S3 can show whether (b) is worth another step.*

**OQ-2. What if neither torso, thigh nor shin is visible?** That is 8% of the people in the old recordings and 1% in the new one.

- (a) **No distance.** The check is not possible. This costs 12 of 248 people at 2 to 3 m, 1 of them with a wrong distance.
- (b) **Keep the distance without the check.** It gives 77% instead of 73% at 2 to 3 m, but a close object goes unnoticed.

*Recommendation: (a). It keeps the rule "a distance that fits, or none", and a drill without a visible torso or leg cannot be
scored anyway.*

## 6. Not covered

- **The errors are judged by nearly the same measure as the check uses.** So "0 of 162" is partly built in. The pictures confirm
  that the dropped people were measured on the shelf. That the kept distances are right is only shown by S3.
- **The late skeleton itself (TD-27).** The check drops a person whose skeleton landed on something much closer or farther away. A
  skeleton that landed on something at a similar distance still goes unnoticed.
- **How sure the gain is.** The numbers at 4 to 5 m come from one phone and one scene of about 2.5 minutes with a few people.
- **At 2 to 3 m little changes** (71% to 73%). The gain is in distance and in safety, not close up.
- **Beyond 5 m** few people get a distance. 2 to 4 m stays the range for drills.
- **Lying down with the head or the feet toward the phone.** Torso and legs all look short, so a right distance can be dropped.
- **No 3D while the phone is still** ([TD-21](../tech_debt.md)), and hardly any while it turns fast. This plan does not change that.

## 7. Findings while building

The real Kotlin code ran on all 1,464 people of §2 with old and new depth. It gave the same result as the calculation behind §3 for
all 24,888 joints:

| Distance | People with a distance | Off |
| --- | --- | --- |
| 2 to 3 m | 73% | 0 of 230 |
| 4 to 5 m | 56% | 0 of 162 |
| over 5 m | 11% | 0 of 57 |

- **"Off" is 0 where §3 has 1 of 230 and 1 of 58.** §3 judged the median of the trusted joints, and here it is the median of the joints
  that kept their depth, which is what the app shows.
- **Nobody got less than 1.5 m**, so nobody got the distance of the shelf. The largest spread between the joints of one person was
  1.9 m.
- **Goal 1 is met.** Goals 2 to 4 need a phone (S3).

## 8. Findings on the phone (S3, first recording)

Recorded on 2026-12-24 with the code of S2: 534 pictures, 2.5 minutes. Two people sat one behind the other at a table, each partly
hidden by the back of a chair, 2.0 to 4.1 m away. Nobody stood at a measured 2 m or 4 m, nobody bent toward the phone, and nothing
close stood beside them, so those parts are open.

**The reference is the floor.** With the scale of ARCore the carpet tiles have a side of 0.498 to 0.510 m (4 pictures, read by hand).
If they are the usual 50 cm, the scale is right to about 2%. The legs of the chairs then give the true distance in every picture.

| Rule | Both people have a distance | Person in front | Person behind | More than 0.8 m off |
| --- | --- | --- | --- | --- |
| Before (128, no check) | 574 of 918 = 63% | 66% | 59% | 32 |
| **S2 (64 with the check)** | 329 of 918 = **36%** | 63% | **10%** | 7 |
| **S2, and shoulders and upper arms count when nothing else is visible** | 643 of 918 = 70% | 71% | 69% | 25 |

- **The distances are right for the person in front.** The median is 6 to 16 cm short in each step, and the reference is the middle of
  the chair, not the back that the phone sees. 7 of 338 are more than 0.5 m off, 5 of them in the first seconds.
- **OQ-2 (a) was the wrong choice for people who sit or stand behind something.** The hips are hidden, so the check is not possible and
  a right distance is dropped. All 41 distances dropped for the person in front for this reason were right to 0.5 m. §5 expected a cost of 8%,
  because the older recordings hardly had anybody hidden this way.
- **64 instead of 128 brings nothing at 2 to 3 m** and some errors in the first seconds. Its gain is at 4 to 5 m.
- **The errors of the person behind** are mostly joints that landed on the person in front (21 of the 30 that can be compared). 2.9 m
  instead of 3.7 m passes any check by size.

**OQ-3. What if neither torso, thigh nor shin is visible, but the shoulders or an upper arm are?**

- (a) **Use the shoulders (36 cm) and the upper arms (29 cm) for the check.** On all recordings no group gets fewer distances: 2 to 3 m 73% to
  76%, above 4 m the same, this one 36% to 70%. The arms are a rougher measure: 0.90 to 1.55 times the true distance (5th to 95th
  percentile), torso and legs 0.76 to 1.26.
- (b) **Keep the rule.** Fine for a drill with the whole body in view, but a person behind a chair or a table gets no distance.

*Recommendation: (a).*

**Result of OQ-3 (a).** The real Kotlin code ran on all 2,620 people of the five recordings and gave the same result as the
calculation for all 44,540 joints. At 2 to 3 m 76% have a distance, at 4 to 5 m 56%, over 5 m 11%, and 0 of 449 are off (§2). In the
recording above it is 71% for the person in front, with 2 of 317 more than 0.5 m off, and 69% for the person behind, with 42 of 325.
Most of those 42 seem to be [TD-28](../tech_debt.md), and some are from the first seconds.

The speed is in §9.

## 9. Findings on the phone (S3, second recording)

Recorded on 2026-12-24 with the fix of OQ-3: 483 pictures, 2.2 minutes. A person in black stood beside a long counter, whole body in the
picture, about 2.3 m away in step 1 and 2.7 to 5.5 m after that. No distance was measured with a tape, so the reference is again the
floor: the feet of the person, with carpet tiles of 0.49 to 0.51 m as the check of the scale.

| Distance | Rule | Have a distance | Error 10/50/90% | More than 0.4 m off |
| --- | --- | --- | --- | --- |
| 3.4 to 4.4 m, 184 pictures | **Now** | 50% | -0.14 / -0.05 / +0.03 m | 0 of 92 |
| | Before (128, no check) | 46% | -0.15 / -0.07 / 0.00 m | 0 of 84 |
| 4.4 to 5.6 m, 90 pictures | **Now** | **73%** | -0.53 / -0.25 / -0.08 m | 17 of 66 |
| | Before (128, no check) | 37% | -0.50 / -0.21 / -0.11 m | 10 of 33 |

- **The gain above 4 m is real.** Twice as many pictures have a distance, with errors of the same size. This is the first check of it that does
  not use the size of the body.
- **Step 1 had no distance at all, and that was right.** ARCore lost its motion: for 18 s it placed the phone up to 39 m away while it stood
  in one place, and it reported `TRACKING` all the time. Its depth said 18 m for a person at about 2.3 m, nearly all of it rated below 10.
  The first trusted depth came 42 s after the start, after the owner had walked on ([TD-29](../tech_debt.md)).

**The goals of §1:**

| Goal | Result |
| --- | --- |
| 1. The numbers on the recordings | Met (§7, §8) |
| 2. Within 0.2 m at 2 m and 0.4 m at 4 m | Met against the floor, not with a tape: at 2.0 m the error is -0.16 to -0.08 m (§8, 10 to 90%), at 3.4 to 4.4 m all 92 are within 0.4 m |
| 3. Never the distance of a close object | Partly. Beside the counter 2 of 162 distances are more than 0.8 m too short. A close object beside the person while the phone turns fast was not recorded, only the older recordings have that |
| 4. Checks and speed | Met, narrowly: 24.5 IPS standing still and 25.1 moved by hand, goal 24. `DEPTH_FUSE` went from 0 to 1 ms. The gate and the simulated Pixel 8 pass |

Nobody bent toward the phone in either recording, so that is only covered by unit tests.
