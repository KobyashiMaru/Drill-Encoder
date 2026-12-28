# Report: can Drill Encoder measure joint angles?

2026-12-26, branch `IPS_improvement_dev` (version 0.2.0). Covers the tests from 2026-12-24 to 2026-12-26.

The plan that follows from it is [trusted joint angles](../plans/EXECUTION_PLAN_ANGLES.md).

This report is a record of its date. What is true today is in [joint angles](../joint_angles.md) and [depth](../depth.md).

> **Added on 2026-12-28:** nearly all angle numbers here come from one drawn place, a lit hall. In 36 scenes with rain, mist, night and steep views the large HRNet + transformer
> has 56% within 10° instead of 70%, and on two real athletes 61%. It stays the best solution, but YOLO + network falls behind most others: [report on conditions and real athletes](CONDITIONS_2026-12-28.md).

**Contents**

1. [Summary](#1-summary)
2. [Recommended next steps](#2-recommended-next-steps)
3. [The question and how it was tested](#3-the-question-and-how-it-was-tested)
4. [Why the distance drops to 0](#4-why-the-distance-drops-to-0)
5. [Can the phone's sensors help?](#5-can-the-phones-sensors-help)
6. [What joint angles need from depth](#6-what-joint-angles-need-from-depth)
7. [How the simulated drill was made](#7-how-the-simulated-drill-was-made)
8. [Results: one person in moving drill](#8-results-one-person-in-moving-drill)
9. [Results: conditions](#9-results-conditions)
10. [Results: finding small mistakes](#10-results-finding-small-mistakes)
11. [Results: two phones](#11-results-two-phones)
12. [Results: groups](#12-results-groups)
13. [Results: real drill videos](#13-results-real-drill-videos)
14. [Results: against the goal of 80%](#14-results-against-the-goal-of-80)
15. [Results: five solutions compared](#15-results-five-solutions-compared)
16. [How far to trust this](#16-how-far-to-trust-this)
17. [Corrections made on the way](#17-corrections-made-on-the-way)
18. [How to repeat the tests](#18-how-to-repeat-the-tests)

## 1. Summary

**One phone can measure joint angles in moving drill to about 7°, and 9 of 10 angles are within about 34°.** That is enough to
follow how a movement goes. It is not enough to judge a small mistake.

These numbers come from drawn pictures in which every angle is known. Nothing was measured on a real person with known
angles, and nothing of this is in the app.

- **Depth is not what limits the angles.** The pose model is. Even a perfect depth sensor made the typical error only
  slightly smaller (9.1° instead of 9.6° on still positions). It did remove some of the large errors.
- **No sensor in the Pixel 8 can give the depth of single joints at 2 to 3 m.** The autofocus laser, the phase detection
  of the main camera, the two rear cameras and ARCore were all checked.
- **Absolute distance is not needed.** Joint angles depend only on how the joints lie to each other.
- **What helped:** a small network that turns the joints from the pose model into angles, and `yolov26n-640` instead of
  `yolov11n-640`. Together they cut the typical error from 11.6° to 7.4°. Cutting out the person first makes the model mix up
  left and right three times less often.
- **Hips are measured best, elbows worst** (4.5° and 10.5°). The rifle and the body often hide an elbow.
- **Against the goal of 80% good information:** without a selection, 62% of the angles are within 10°. If the app shows only the angles that it is sure of,
  84% are, and it shows about half of them ([section 14](#14-results-against-the-goal-of-80)).
- **That does not hold for bent joints.** They are measured too straight. Of the shown angles of a bent hip only 34% are within 10°, and of a bent knee
  73%.
- **A better pose model is the next gain.** HRNet with a small transformer brings the angles within 10° from 62% to 66% (small HRNet) or 70% (large HRNet). At
  80% good, the app could show 66% or 78% of the angles instead of 59%
  ([section 15](#15-results-five-solutions-compared)). Both are fast enough on the phone ([measured on 2026-12-27](BENCHMARK_2026-12-27.md)).
- **Groups are not solved.** At the sharpness that the app uses today, most people in a marching platoon are not found, and
  following the same person through a formation does not work yet.

What this allows today:

| Use | Possible with one phone? |
| --- | --- |
| Show how the hips and knees move in marching, turns and spins | Yes, typically to 1° to 6° for hips and 2° to 14° for knees, depending on the movement |
| Give an angle that is right to 10° | In 62% of the cases. In 84% if the app shows only the half of which it is surest, but not for bent hips |
| Say how deep a hip is bent | No. It is measured too straight, typically by 15° |
| Judge one picture of a position for mistakes of 15° | No. It misses many and reports good angles as wrong |
| Measure elbows with a rifle in the hands | No. Half of them are more than 10° off |
| Measure squats | No. Typically 17° off |
| Measure everybody in a platoon | No. Most of them are not found |

## 2. Recommended next steps

In this order. Steps 3 to 6 change the app and need an approved plan first ([workflow](../workflow.md)).

| Step | Why | Not known yet |
| --- | --- | --- |
| 1. **Measure a few real positions** with a goniometer (an angle ruler): elbow, hip and knee, from the side and turned by 45°. **Half of the positions with bent hips and knees** | All results so far are from drawn people. This is the cheapest way to find out if they hold, and bent joints are the weak point | The error on real people |
| 2. **Measure the pose models on the phone:** IPS, memory, battery and heat for 10 minutes each | HRNet + transformer is the best of five solutions ([section 15](#15-results-five-solutions-compared)). The test app is ready | Whether the large HRNet keeps 15 IPS on a warm phone |
| 3. **Make `yolov26n-640` the default**, if no HRNet is fast enough | Typical error 7.4° instead of 8.8° with the same network. It is already in the app and was about as fast in the [benchmarks](../benchmarks.md): 24.5 against 25.6 IPS, one run each | |
| 4. **Add the angle network**, or the transformer | The largest single gain. It needs no depth, so it works with the phone on a stand | Its speed on the phone. It is small next to the pose model |
| 5. **Cut out the person** before the pose model runs | Left and right are mixed up in 2.4% instead of 7.0% of the pictures | The cost for several people: one model run for each person |
| 6. **Show an angle only when the network is sure**, with one limit for each joint | 84% of the shown angles are within 10° instead of 62%, and about half of them are shown | Bent hips stay below 60%, so they should not be shown as a number yet |
| 7. **Better bent joints:** train the network with more squats, lunges and jumps | Squats are 13° off even with exact joints, so that part is the network. For the other bent joints the pose model is the larger part | HRNet helps a little (bent hips 30% to 40% within 10°), which is still not enough |
| 8. **Groups:** a sharper camera picture, a model that takes 1280 px, and better following | See [section 12](#12-results-groups) | Whether the phone is fast enough. By calculation, 1280 px is four times the work for each picture |

What I would not spend more time on: the autofocus laser, phase detection, two rear cameras, and depth models for the purpose
of joint angles.

**Until then, the position of the phone matters.** The knee is typically 6° to 7° off when the person is seen from the side or turned by
45°, and 12° to 13° from straight in front or behind.

## 3. The question and how it was tested

The work began with a question about the console: the distance appears for a moment and then goes back to 0 m. The larger goal
behind it is the angle of each joint in drill, mainly exhibition drill with a rifle, also while marching and in groups.

| Part | Date | How | Section |
| --- | --- | --- | --- |
| Why the distance drops to 0 | 12-24 | Pixel 8 and its log | [4](#4-why-the-distance-drops-to-0) |
| Autofocus laser, two cameras, phase detection | 12-24 | Separate test apps on the Pixel 8, a tape measure | [5](#5-can-the-phones-sensors-help) |
| Depth Anything 3, a model that estimates depth from one picture | 12-24 | More than 70 pictures from the phone, on a Mac | [5](#5-can-the-phones-sensors-help) |
| Distance from the floor | 12-25 | Test app in a simulated Pixel 8 | [5](#5-can-the-phones-sensors-help) |
| How depth errors change angles | 12-24, 12-25 | Calculation, and 48 drawn pictures | [6](#6-what-joint-angles-need-from-depth) |
| Joint angles in still and moving drill, conditions, groups | 12-26 | 12,117 drawn pictures with exact angles | [7](#7-how-the-simulated-drill-was-made) to [12](#12-results-groups) |
| Real drill | 12-26 | 15 private videos without known angles | [13](#13-results-real-drill-videos) |

The code of Drill Encoder was not changed for any of this. All tests ran in separate apps and scripts.

**How errors are written.** "7.2° / 34°" means: half of the angles are closer than 7.2°, and 9 of 10 are closer than 34°. The first number is
called the typical error, the second one the large error. Both matter. A method with a small typical error can still be far off in
one of ten cases.

**The eight angles** are the left and right elbow, shoulder, hip and knee.

## 4. Why the distance drops to 0

`0.00` in the console means "not measured", not "0 meters". Each new detection starts at `(0, 0, 0)` and gets a distance only if the
depth passes the checks in [depth](../depth.md#which-depth-to-believe).

ARCore has no depth sensor that it can use on a Pixel 8. It compares pictures taken from different places, so **it has new depth only
while the phone moves**:

| What the phone does | What happens |
| --- | --- |
| Moves slowly, 4 to 14 cm per second, with little turning | Best case. 39 to 41% of the depth pixels are rated as trusted |
| Stands still | ARCore repeats its last depth image. The app drops it after 1 s. In one test all lookups failed for 60 s |
| Moves faster than 25 cm per second, or turns faster than 35° per second | Only 2% of the depth pixels are trusted |

The 1 s limit is a decision in the app. Without it, a person who moves would keep the distance of whatever was there before.

This cannot be tricked with vibration or false sensor data, because ARCore needs two pictures from truly different places.
For drill it is a basic problem: the phone should stand on a stand, and exactly then there is no depth. The person also moves, which
ARCore does not expect.

## 5. Can the phone's sensors help?

**No.** Each source fails for a different reason.

| Source | Result on the Pixel 8 | Why it does not give joint angles |
| --- | --- | --- |
| ARCore depth | Works only while the phone moves | The phone stands still and the person moves |
| Autofocus laser (VL53L1) | One distance, up to about 1 m | One number cannot tell an elbow from a shoulder |
| Two rear cameras in ARCore | Not offered in any of its 9 camera setups | The cameras are only 17 mm apart. By calculation, half a pixel of error is 8 cm at 2 m |
| Phase detection of the main camera | Works over the whole picture | 16 to 35 cm of error at 2 m |
| Depth Anything 3 (a model, not a sensor) | Sees that a limb points at the camera | Shows only about half of the tilt |

### The autofocus laser

The Pixel 8 does have a time-of-flight sensor, a VL53L1. An app can read it through a setting that Google does not document. Every
recording began and ended with a hand in front of the camera, which proves that the laser was working.

| Target | Tape | Laser | Depth Anything 3, with the true focal length |
| --- | --- | --- | --- |
| Wall | 0.3 m | 0.32 m | 0.61 m |
| Wall | 0.5 m | 0.51 m | 0.61 to 0.64 m |
| Wall | 0.8 m | 0.78 m | 0.68 to 0.76 m |
| Wall | 1.0 m | 0.98 m | 0.78 m |
| Dark tiles | 1.5 m | 1.48 to 1.50 m, in 2 of 15 pictures | 1.42 to 1.46 m |
| Dark tiles | 2.0 m | nothing | 2.03 m |
| Mostly glass | 3.0 m | nothing | 2.71 m |
| Person in a dark shirt | about 1 to 2 m | nothing in 170 pictures | |

- When a person walked away, the laser lost them at 1.03 to 1.11 m.
- ARCore switches the laser off as soon as it starts.
- At a skin temperature of 43 °C the laser once repeated an old value for more than 5 minutes without an error.
- Still open: a plain white wall beyond 1 m. It would not change the conclusion.

### Phase detection

The main camera splits its light into two views, one through each half of the lens. How far they are shifted against each other
depends on the distance. An app can read them, also without documentation from Google.

| Distance | Error of the depth | Needed for good angles |
| --- | --- | --- |
| 1 m | 4 to 9 cm | a few cm |
| 2 m | 16 to 35 cm | a few cm |
| 3 m | 36 to 79 cm | a few cm |

Only 25 to 30% of the picture had enough detail to compare. A plain wall and dark areas had none. Measured in one room with a handheld
phone and without a person.

### Depth Anything 3

The largest version (`DA3NESTED-GIANT-LARGE-1.1`) was first meant as the reference. It is not good enough for that, so the tape stayed the
reference.

- **It guesses the focal length wrong**, typically 1.24 times too long and up to 1.8 times (74 pictures). That stretches depth but not width, which
  is exactly what changes angles. With the true focal length of the phone, the walls from 1.5 m on were right to 10%.
- **It sees only half of the tilt.** In 64 limbs that pointed at the camera, the length of the bones means a tilt of 59°. The model gave 28°.
- **It cannot go into the app.** The license of this version is non-commercial, and it takes about 4.5 s for one picture on a Mac.

### Distance from the floor

If the app knows the height and the tilt of the phone, the place of a foot on the floor gives the distance. In a simulated Pixel 8 with
a drawn person it worked:

| Seen from | Typical error from 1.5 to 4 m | Largest error |
| --- | --- | --- |
| In front | 3 cm | 14 cm |
| The side | 8 cm | 9 cm |
| Turned by 45° | 14 cm | 19 cm |

This gives the distance of the person, not of a knee or an elbow. ARCore was not part of this test, because Google does not support it on
simulators that run on this Mac. The test with a tape on the real phone was not done, and joint angles turned out not to need it.

## 6. What joint angles need from depth

The idea that relative depth is enough was right. Real skeletons from an earlier recording (2,584 angles) were changed on purpose:

| Change to the depth | Typical change of the angle | 1 of 10 changes more than |
| --- | --- | --- |
| Whole body scaled by 0.5 or 3 | 0.0° | 0.0° |
| Everybody 1 m too far away | 2.3° | 9° |
| 5 cm of random error for each joint | 4.7° | 18° |
| All joints at the same distance | 7.3° | 39° |
| Depth between the joints 2 times too large | 9.4° | 27° |

A separate test compared the depth sources in 48 drawn pictures (12 drills, 4 directions, 2.5 m):

| Depth source | Typical error with exact joints | Within 10° with exact joints | Within 10° with the joints from YOLO |
| --- | --- | --- | --- |
| Perfect depth camera | 0.8° | 100% | 57% |
| Depth Anything 3 Giant | 3.1° | 76% | |
| No depth, or a perfect laser | 3.6° | 69% | 51% |
| Depth Anything 3 Large 1.1 | 3.7° | 70% | 41% |
| Depth Anything 3 Base | 5.4° | 63% | 40% |
| Depth Anything 3 Small | 11.2° | 45% | 31% |
| Phase detection (modeled from the measurements above) | 30 to 37° | 18 to 20% | |

Two things follow:

1. **With exact joints, good depth helps a lot.** With the joints that YOLO finds, it helps little (57% against 51%).
2. **The versions of Depth Anything 3 that are small enough for a phone make the angles worse** than no depth at all.

The later test with 360 still positions agrees. With the joints from `yolov11n-640`, the angle in the flat picture was 9.6° / 52° off, and a
perfect depth sensor gave 9.1° / 38°. So depth removes some of the large errors, but not the typical one.

## 7. How the simulated drill was made

Blender drew a person with a rifle in positions and movements in which every angle is known. The pose models then ran on the pictures as they
do in the app: 640×480 from the camera, stretched to 640×640, the same limits for the score and for overlap.

| Set | Pictures | Content |
| --- | --- | --- |
| Moving drill | 5,040 | 21 movements from 5 directions, 15 pictures a second |
| Conditions | 1,872 | Clothing, distance, height and tilt of the phone, body size, person cut off |
| Drill at night | 1,704 | 10 movements, 1 to 4 people |
| Groups | 1,368 | 18 formations, 2 to 18 people |
| Motion blur | 864 | 6 movements, joined to exposures from sharp to 1/15 s |
| Light | 624 | 6 kinds of light |
| Still positions | 360 | 30 positions from 12 directions |
| Positions with mistakes | 192 | 16 positions, each done a little wrong in 4 ways |
| Groups, sharper | 93 | The same formations with twice the resolution |
| **Together** | **12,117** | |

**The movements:** marching (rifle on the shoulder, arms swinging, port arms, in place, high step, half step, backward), column turn, about face,
manual of arms, front spin, overhead spin, toss and catch, spin while walking, whirl, kneel and rise, squats, lunges, side lunges, jumps, high kicks.

**The formations:** pairs side by side, behind each other, in step and spinning, one kneeling in front, two who throw and catch, file and rank of 4,
blocks of 9, a platoon of 18, two pairs that cross, a diamond, a judge who walks through the picture, a wave of squats and lunges side by side.

### Ways to get an angle

| Name | What it does |
| --- | --- |
| **Flat picture** | Takes the angle as it looks in the picture. This is what the app could do today |
| **Network, 13 pictures** | A small network with 7.2 million weights. It gets the 12 joints in 13 pictures (0.9 s), the tilt of the phone and its height compared with the person. It gives 8 angles and how sure it is of each one |
| **Network, one picture** | The same with one picture, 6.4 million weights |
| **Closer look** | The pose model gets a square cut-out around the person. The place comes from the picture before, so one person needs one model run for each picture |

Both networks learned only from made-up bodies and movements, never from the drawn pictures themselves. "Sure" means that the network expects an error of 12° or
less.

A fourth way, a jointed body fitted to the joints, was tried first. It was good from the side (4° for the knee and 4° to 5° for the hip of a figure that stood still). From
the front it depended too much on the exact height of the body and the phone, so the network replaced it.

## 8. Results: one person in moving drill

5,040 pictures, 21 movements, 5 directions:

| Way | Error | Within 10° | Left and right mixed up |
| --- | --- | --- | --- |
| Flat picture, `yolov11n-640` (the default model) | 11.6° / 50° | 44% | 8.5% |
| Flat picture, `yolov26n-640` | 10.4° / 47° | 49% | 7.0% |
| Network, `yolov11n-640` | 8.8° / 40° | 54% | 8.5% |
| Network, `yolov26n-640` | 7.4° / 34° | 60% | 7.0% |
| **Network, `yolov26n-640`, closer look** | **7.2° / 34°** | **61%** | **2.4%** |
| The same, only angles of which it is sure (83%) | 6.1° / 26° | 67% | |
| Network with exact joints (no mistakes by the pose model) | 5.0° / 19° | 76% | |

All rows use the network for 13 pictures. The last row shows what is left when the pose model is perfect. The gap between 7.2° and 5.0° is the share of the pose
model, and the 5.0° is what one camera and this network cannot see.

### By joint

| Joint | Flat picture | Network with closer look | Angles of which it is sure |
| --- | --- | --- | --- |
| Hip | 10.5° / 33° | 4.5° / 21° | 99% |
| Shoulder | 7.9° / 32° | 7.4° / 29° | 93% |
| Knee | 10.1° / 50° | 8.2° / 32° | 92% |
| Elbow | 13.9° / 62° | 10.5° / 51° | 48% |

The network knows that elbows are hard: it is sure of only half of them, and those are 6.2° / 33° off. The hip gains most from the network, the shoulder
hardly gains.

In 30% of the angles, at least one of the three joints is hidden. These are 11.0° / 51° off, against 6.2° / 27° for the others.

### By direction

| Seen from | All | Elbow | Shoulder | Hip | Knee |
| --- | --- | --- | --- | --- | --- |
| In front | 7.5° / 35° | 9.4° | 5.6° | 5.4° | **12.4°** |
| In front, turned by 45° | **6.3° / 23°** | 8.3° | 6.8° | 4.6° | 6.5° |
| The side | 7.1° / 37° | 14.0° | 9.1° | 3.6° | **5.9°** |
| Behind, turned by 45° | 6.9° / 38° | 10.9° | 9.6° | 3.8° | 7.0° |
| Behind | 8.4° / 37° | 11.3° | 6.6° | 6.1° | **12.7°** |

**In front and turned by 45° is the best place for one phone** if all joints matter. For knees and hips alone, the side is as good or better.

### By movement

Joint columns show the typical error.

| Movement | Flat picture | Network | Within 10° | Elbow | Shoulder | Hip | Knee |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Front spin | 6.1° / 37° | **3.0° / 15°** | 82% | 12.9° | 5.0° | 1.1° | 2.6° |
| About face | 6.7° / 29° | **3.6° / 25°** | 72% | 9.0° | 10.7° | 1.4° | 2.4° |
| Manual of arms | 5.9° / 40° | **3.9° / 33°** | 73% | 20.6° | 7.1° | 1.9° | 2.6° |
| Overhead spin | 6.0° / 25° | 4.4° / 42° | 69% | 7.7° | 28.4° | 2.0° | 4.7° |
| Backward march | 9.3° / 28° | 4.8° / 18° | 78% | 4.5° | 3.8° | 4.1° | 10.8° |
| March, arms swinging | 9.2° / 31° | 5.2° / 20° | 74% | 4.3° | 4.8° | 4.3° | 10.7° |
| Half step | 9.5° / 28° | 5.4° / 16° | 78% | 4.3° | 3.4° | 6.4° | 11.9° |
| March, rifle on the shoulder | 10.0° / 35° | 7.0° / 26° | 64% | 7.5° | 8.5° | 4.3° | 9.9° |
| Spin while walking | 12.0° / 48° | 7.0° / 29° | 62% | 13.4° | 5.5° | 3.5° | 10.7° |
| Toss and catch | 11.9° / 40° | 7.0° / 31° | 61% | 21.2° | 7.5° | 2.4° | 4.8° |
| Whirl | 10.8° / 32° | 7.2° / 34° | 65% | 5.1° | 7.6° | 5.4° | 11.3° |
| March in place | 11.1° / 38° | 7.4° / 30° | 63% | 7.4° | 8.1° | 6.3° | 8.9° |
| March, port arms | 14.4° / 47° | 7.9° / 31° | 59% | 14.7° | 7.2° | 5.0° | 10.6° |
| High kicks | **5.8° / 43°** | 8.3° / 43° | 57% | 16.8° | 7.8° | 5.8° | 6.9° |
| High step march | 17.4° / 52° | 9.1° / 38° | 53% | 17.1° | 7.5° | 4.6° | 14.2° |
| Column turn | 11.6° / 50° | 9.6° / 43° | 51% | 16.0° | 15.7° | 4.2° | 9.7° |
| Kneel and rise | 12.5° / 73° | 10.8° / 56° | 48% | 10.5° | 9.6° | 13.1° | 11.2° |
| Lunges | 13.8° / 62° | 10.8° / 33° | 47% | 13.8° | 8.5° | 10.3° | 11.6° |
| Side lunges | 17.6° / 48° | 11.7° / 29° | 43% | 11.1° | 7.4° | 14.8° | 13.8° |
| Jumps | 13.1° / 47° | 13.7° / 48° | 41% | 20.3° | 18.8° | 8.8° | 10.4° |
| Squats | 22.5° / 72° | **17.0° / 59°** | 31% | 33.6° | 12.4° | 13.5° | 15.1° |

- **In high kicks and jumps the network is not better than the flat picture.** It saw too few movements like these in its training.
- **Squats are the weakest.** On still squats it is 13° off even with exact joints.
- **The deepest bend** of the hip or knee in a movement, which a judge would look at, is typically 9.3° off and in 1 of 10 cases more than 32°.

### One picture or 13?

Both networks are about equally good, and each has its own weakness:

| | 13 pictures | One picture |
| --- | --- | --- |
| Moving drill, closer look | 7.2° / 34° | **6.5° / 36°** |
| Angles of which it is sure | 83%, 6.1° / 26° | 72%, **4.6° / 19°** |
| The surest 80% of both | 5.9° / 26° | **5.1° / 23°** |
| Drill at night, 1 to 4 people | 7.6° / 37° | 7.9° / 37° |
| Groups | 8.5° / 38° | 8.2° / 40° |
| Jumps from picture to picture that are not real | **1.9° / 10°** | 2.6° / 15° |
| Phone height given 30% too low | **7.1° / 34°** | 14.3° / 44° |
| Two pose models on real videos differ by | **3.1° / 14°** | 3.9° / 16° |

The network for one picture is simpler to build and knows better which angles are good. The network for 13 pictures is steadier and does not mind a wrong
phone height. Both should be tried on the phone. The smaller typical error for one picture is probably not chance (0.3° to 1.0° when the movements are drawn
again at random), but the difference in the large errors may be.

### What does not matter much

For the network with 13 pictures:

- **Fewer pictures:** 7.2° at 15 a second, 7.3° at 7.5, 7.5° at 5 and 7.7° at 3. So a slow or hot phone is fine for one person.
- **Rough camera values:** the height of the phone 30% off, its tilt 10° off or the focal length 10% off change the typical error by 0.1° at most.
- **The person's own limb lengths:** 0.2° to 0.3° better. Not worth a measurement by the user.

## 9. Results: conditions

Still positions with the closer look and the network for one picture. Each row has 52 pictures, so differences of about 1° can be chance.

| Condition | Found | Mixed up | Error |
| --- | --- | --- | --- |
| **Distance** 2 m | 100% | 0% | 7.4° / 46° |
| 2.7 m | 100% | 0% | 7.3° / 42° |
| 5 m | 100% | 0% | 7.7° / 45° |
| 7 m | 96% | 2% | 8.9° / 49° |
| 10 m | **25%** | 20% | 9.5° / 41° |
| 14 m | **0%** | | |
| **Phone height** 0.25 m | 100% | 2% | 8.2° / 47° |
| 0.8 m | 100% | 0% | 8.0° / 46° |
| 2 m | 100% | 0% | 8.5° / 43° |
| 3 m | 100% | 2% | 10.7° / 49° |
| **Phone turned sideways by** 5° | 100% | 0% | 7.3° / 39° |
| 10° | 100% | 0% | 7.6° / 40° |
| 20° | 100% | 0% | 8.3° / 37° |
| **Body** child | 100% | 0% | 8.4° / 46° |
| small | 100% | 2% | 6.8° / 46° |
| tall | 100% | 0% | 6.7° / 39° |
| slim | 100% | 0% | 6.9° / 40° |
| heavy | 100% | 0% | 7.0° / 44° |
| **Person cut off** at the feet | 100% | 2% | 9.1° / 46° |
| at the head | 100% | 15% | 9.3° / 53° |
| half of the body | 94% | 16% | **12.8° / 64°** |

**Clothing:** 10 outfits gave 6.3° to 8.7°. Loose clothing was worst. With a mask and a dark cap, left and right are mixed up in 15% of the pictures, probably because the
face tells the model where the front is.

**Light:** daylight, a lit place at night, a room and an open field gave 6.2° to 7.4°. The amount of light by itself has little effect. What hurts is
the grain that a camera adds in the dark:

| Blur and grain | Found | Mixed up | Error |
| --- | --- | --- | --- |
| Moving, no blur | 100% | 2% | 6.9° / 30° |
| Exposure 1/60 s | 100% | 2% | 6.9° / 29° |
| Exposure 1/30 s | 100% | 2% | 7.1° / 30° |
| Exposure 1/15 s | 98% | 5% | 8.0° / 34° |
| Night, no grain | 100% | 2% | 6.4° / 39° |
| Night, light grain | 100% | 5% | 7.2° / 41° |
| Night, medium grain | 100% | 14% | 9.6° / 50° |
| Night, strong grain | 97% | **29%** | **14.3° / 59°** |

A longer exposure is therefore better than more grain, up to 1/30 s.

## 10. Results: finding small mistakes

**One picture does not find small mistakes well enough.** Still positions were done slightly wrong, as a person does who does not notice it. 32% of the angles
were then more than 15° away from the ideal. The question was whether the app would notice exactly these.

| Way, `yolov26n-640` with closer look | Mistakes noticed | Good angles reported as wrong |
| --- | --- | --- |
| Flat picture against the ideal angle | 63% | 44% |
| Fitted body against the ideal position | 71% | 51% |
| Fitted body that expects the ideal position | 49% to 66% | 23% to 39% |
| Flat picture against a model performer from the same side | 59% | 28% |
| Fitted body that expects the ideal position, with exact joints | 83% | 22% |

- A comparison with a **model performer seen from the same direction** is the fairest simple way, because both have the same distortion.
- Even with exact joints, 17% of the mistakes stay hidden. One direction does not show everything.
- **Warnings only when the network is sure** are right more often, but they find few mistakes. The person is compared with a model performer seen from the same
  direction, and the app warns when they differ by more than 15°:

| Seen from | Warnings | Truly more than 10° off in that direction | Mistakes over 15° that were found |
| --- | --- | --- | --- |
| The side | 44 | 84% | 20% |
| In front, turned by 45° | 44 | 64% | 19% |
| In front and from the side together | 40 | 88% | 20% |

- Averages over many pictures do not solve this, because the errors mostly go in the same direction ([section 14](#14-results-against-the-goal-of-80)). A judgment over
  repetitions was not tested.

## 11. Results: two phones

Two phones film the same person at the same moment. Each one runs the network, and the surer angle counts. The phones do not need to know where the
other one is, but they must take their pictures at the same moment.

| Moving drill | Typical / large | Within 10° |
| --- | --- | --- |
| One phone, average of these directions | 6.6° to 8.0° / 31° to 36° | 57 to 64% |
| Two phones at a right angle, in front and at the side | 5.9° / 31° | 68% |
| Two phones at a right angle, both turned by 45° | **5.9° / 24°** | 68% |
| Two phones, in front and behind | 7.5° / 35° | 59% |
| Three phones, in front, at the side and behind | 6.0° / 31° | 68% |

A second phone lowers the typical error by about 1°. Two diagonal phones lower the large errors most. In front and behind is no better than one phone, because
both see the same side view. A third phone adds nothing.

Two phones that also measure the exact place of each joint together could do much better if the pose model were exact (2.2° / 6° on still positions). With
the real pose model they were no better than the simple way (about 6° to 8°).

Published systems with two phones report under 5° ([OpenCap with two phones](https://arxiv.org/html/2507.08268v2)). They use calibration and a server, and were not tested with
rifles.

## 12. Results: groups

Two separate problems: finding everybody, and knowing who is who.

### Finding people

What counts is how much of a person the others leave visible. "640" is the app today: a 640×480 picture and a model for 640 px. "1280" is a picture twice as sharp and
a model that takes 1280 px. Both are needed, and the app has neither.

| Visible | Found at 640 | Found at 1280 | Angle error at 640 with closer look |
| --- | --- | --- | --- |
| Nearly all | 87% | 99% | 8.1° / 39° |
| Half to most | 54% | 82% | 8.7° / 37° |
| Less than half | 11% | 20% | 11.7° / 39° |

"Found" comes from 93 pictures that were drawn in both sizes, the error from all 1,368.

People who are at least half visible, found in the harder formations:

| Formation | Found at 640 | Found at 1280 |
| --- | --- | --- |
| Rank of 4 marching past | 60% | 73% |
| Rank of 4 marching towards the phone | 75% | 100% |
| Block of 9 marching past | 41% | 88% |
| Block of 9 marching towards the phone | 69% | 93% |
| Block of 9, manual of arms | 92% | 96% |
| Platoon of 18 marching past | **22%** | **83%** |

`yolov11n` finds slightly more people at 640 (62% against 54% of those who are half to mostly visible), but its angles are worse. The sharper picture also finds the
spectators, so the app would have to know who belongs to the drill.

### Angles by formation

People who are at least half visible, 640 px with the closer look, network for 13 pictures, all 1,368 pictures:

| Formation | Found | Mixed up | Error |
| --- | --- | --- | --- |
| Pair spinning side by side | 100% | 1% | 3.4° / 13° |
| Judge walks in front | 100% | 0% | 4.0° / 11° |
| Block of 9, manual of arms | 86% | 21% | 4.0° / 31° |
| Rank of 4 marching past | 68% | 8% | 6.8° / 44° |
| Pair in step, from the side | 80% | 11% | 7.7° / 45° |
| Pair, one kneels in front | 87% | 3% | 7.8° / 58° |
| File of 4 marching past | 98% | 2% | 7.8° / 26° |
| Block of 9 marching towards the phone | 68% | 1% | 8.3° / 35° |
| Two pairs cross through each other | 92% | 12% | 8.5° / 35° |
| Block of 9 marching past | 52% | 7% | 8.5° / 27° |
| Pair, one behind the other | 69% | 0% | 8.6° / 46° |
| Two throw and catch, face to face | 86% | 21% | 9.4° / 28° |
| Platoon of 18 marching past | 7% | 5% | 9.9° / 36° |
| Lunges side by side, 3 people | 99% | 3% | 10.1° / 24° |
| Diamond, some kneel | 93% | 3% | 10.7° / 47° |
| Rank of 4 marching towards the phone | 71% | 0% | 10.8° / 43° |
| Pair side by side, marching towards the phone | 100% | 0% | 10.8° / 39° |
| Wave of squats, 4 people | 100% | 0% | 25.1° / 63° |

The platoon is found in only 7% here and 22% above, because the 93 pictures happen to show easier moments. The same moments give 22% in the large set too, and all
moments together 8% (7% with the closer look). The low number is the better one for the app today. The 83% at 1280 comes from the easier moments as well, so expect less for a whole march past.

### Following the same person

**This is not solved.** The angle errors above assume that the app knows who is who. With simple following by position, the number of a person changed 40 times in 208 s of
filmed people:

| Formation | Changes |
| --- | --- |
| Platoon of 18 marching past | 14 in 5 s |
| Rank of 4 marching past | 10 in 10 s |
| Two pairs cross through each other | 9 in 19 s |
| Block of 9 marching past | 4 in 17 s |
| Pair, one kneels in front | 1 in 10 s |
| Judge walks in front | 1 in 6 s |
| Block of 9, manual of arms | 1 in 23 s |
| All others | none |

### What groups would cost

By calculation, not measured: one run of the model takes about 38 ms on a cold phone ([benchmarks](../benchmarks.md)). With one closer look for each person, 4 people
take about 150 ms, or 6 pictures a second. One person still had good angles at 5 a second. With 18 people it would be 1.5 a second, which is slower than anything tested here.
For a platoon, recording first and calculating afterwards is the more likely way.

## 13. Results: real drill videos

Nobody knows the true angles in the 15 real videos, so these tests only show whether the drawn pictures are too easy.

| Sign | Real videos | Drawn pictures |
| --- | --- | --- |
| Angles of which the network is sure | 83% | 83% |
| Difference between the angles from the two pose models | 3.1° / 14° | 4.1° / 20° |

The real videos do not look harder than the drawn ones. This is from 13 videos with one or two people. Two models can still make the same mistake, so this does not prove an
error of 7° on real people.

How often the two models disagree on left and right:

| Videos | As the app does it | Closer look | Closer look from a sharper picture |
| --- | --- | --- | --- |
| Practice, most of it in the dark | 13.3% | 6.4% | 4.3% |
| Competition | 0.6% | 6.0% | 1.1% |
| All 15 | 5.9% | 5.4% | 2.3% |

In the dark, the closer look halves the mix-ups. In the competition it looks worse because of one video: a team that is far away went from 1% to 39%, probably
because the cut-out of a small person is blurred. With a sharper picture it was 5%. So **the closer look needs a person who is large enough in the picture, or a sharper camera picture.**

## 14. Results: against the goal of 80%

The owner's bar from 2026-12-26: good information in 80% of the cases is enough, 60% is somewhat acceptable, and statistics may help
([goal](../../ROADMAP.md#goal-and-quality-bar)). Here, "good" means within 10° of the true angle. All numbers are for `yolov26n-640` with the closer look and the network
for one picture, on the same 5,040 pictures as in section 8.

**Without a selection the angles are "somewhat acceptable":**

| Way | Within 5° | 10° | 15° | 20° | 30° |
| --- | --- | --- | --- | --- | --- |
| Flat picture | 26% | 48% | 63% | 71% | 81% |
| Network, 13 pictures | 39% | 61% | 72% | 80% | 88% |
| Network, one picture | 42% | 62% | 73% | 80% | 87% |

### Showing only what is sure

The network says how sure it is of each angle. With one limit for each joint, chosen on some movements and tested on others:

| Good means | Shown | Good | Hip, shown / good | Knee | Shoulder | Elbow |
| --- | --- | --- | --- | --- | --- | --- |
| **Within 10°** | 49% | **84%** | 90% / 84% | 47% / 84% | 34% / 83% | 25% / 82% |
| Within 15° | 67% | 85% | 97% / 87% | 80% / 85% | 60% / 85% | 33% / 83% |

The network for 13 pictures reaches 84% too, but then it shows only 23% of the angles. It knows less well which ones are good.

The same limits on other scenes. Some of the movements are the same as those that the limits were chosen on:

| Scene | Shown | Good |
| --- | --- | --- |
| Drill at night | 42% | 83% |
| Groups, only people who were found | 47% | 82% |
| Still positions | 49% | 81% |
| Still positions at night | 43% | 82% |
| **Positions done slightly wrong** | 45% | **65%** |

### Bent joints are the weak point

**The 84% comes mostly from joints that are nearly straight.** 81% of the hip angles and 63% of the knee angles in this drill are over 140°, and these are easy. The same limits, split by
the true angle:

| Joint | Shown | Good |
| --- | --- | --- |
| Hip, over 140° | 95% | 92% |
| **Hip, bent (under 140°)** | 74% | **34%** |
| Knee, over 140° | 57% | 88% |
| **Knee, bent (under 140°)** | 29% | **73%** |

- **Bent joints are measured too straight,** and the network does not notice it at the hip. Between 110° and 140°, hips are typically 12° and knees 14° too
  straight. Under 110° it is 23° and 16°.
- **The pose model is the larger part.** Seen from the side or from 45°, and without a selection, 40% of the bent hips and 57% of the bent knees are within 10°. With
  exact joints it would be 80% and 81%. Squats, jumps and side lunges are different: only 32%, 45% and 47% of their bent joints are good even with exact
  joints, so there the network needs more training.
- **From straight in front or behind, bent knees cannot be measured:** 4% are within 10° without a selection.
- **A correction helps, but not enough.** Adding the usual error for each measured angle, learned on other movements, brings bent hips from 34% to 51% and
  bent knees from 73% to 78%. Separate limits for angles that are measured as bent do not bring the hips above 60% either.
- **The app sees only the measured angle.** A bent hip that is measured as nearly straight looks like a good one, so hiding bent angles does not remove all of these errors.

So a hip that is nearly straight and a knee of which the network is sure reach the bar or come close to it. **A bent hip does not reach even 60%** and should not be shown as a number yet.

### What statistics add

| Process | Result |
| --- | --- |
| Middle value of a whole movement | 62% stay 62% within 10° (13 pictures: 61% become 64%). Most of the error is the same in every picture |
| Deepest bend of a movement | 48% within 10° |
| Range of a movement | 38% within 10° |
| Change of a joint against its own middle value, for joints that move more than 25° | 68% within 10°, 79% within 15°. Guessing "no change" gives 47% and 58% |
| The same step again | Differs by 1.2° / 7.1°, and by less than 5° in 84%. The drawn steps were exactly equal, so this shows only how steady the measurement is |
| Timing of a whole curve, for joints that move more than 25° | At most 0.07 s early or late in 92% of the 334 curves that follow the true one |
| Timing of single bends of hips and knees | **Only 66% of the 766 bends are found**, and 41% are found within 0.07 s. With 13 pictures 72% and 45% |

The timing of a movement as a whole is good. The timing of each single step is not yet, because one bend in three is missed.

### Compared with a guess

An angle is only information if it is better than a guess without a camera. Share within 10°:

| | All | Hip | Knee | Shoulder | Elbow |
| --- | --- | --- | --- | --- | --- |
| Always the usual angle of the joint | 35% | 68% | 21% | 36% | 13% |
| Always the usual angle of the joint in this drill | 75% | 69% | 50% | 90% | 91% |
| **Network, no selection** | 62% | **79%** | **64%** | 60% | 44% |

The network adds information for hips and knees. Shoulders and elbows hardly move in rifle drill, so someone who knows the drill guesses them better. That guess says nothing about
what the person did wrong.

## 15. Results: five solutions compared

The owner asked for two more ways that use only the camera, next to the three from before. All five got the same 5,040 drawn pictures of moving drill as in
[section 8](#8-results-one-person-in-moving-drill). Their speed, memory, heat and battery use on the phone are in the [benchmark report](BENCHMARK_2026-12-27.md).

### The five solutions

| Solution | Finds the joints | Turns them into angles |
| --- | --- | --- |
| **YOLO + sensors** | `yolov26n-640`, closer look | Laser and phase detection give the distance of each joint. Simulated with the errors measured on the Pixel 8 ([section 5](#5-can-the-phones-sensors-help)) |
| **YOLO + floor** | the same | A jointed body that stands on the floor is fitted to the joints |
| **YOLO + network** | the same | The network from section 8, one picture. For comparison also a convolution network over 27 pictures (1.8 s) |
| **HRNet + transformer** | HRNet on a cut-out of 192×256. YOLO finds the person at the start and when it is lost (2% of the pictures) | A small transformer reads the joints of 27 pictures. Trained like the network, on made-up movements |
| **HRNet + JAR** (joint-angle refinement) | the same | The method of the [paper](https://arxiv.org/abs/2507.11075): the flat angle of each joint over time goes through a two-way recurrent network that learned on made-up curves |

The paper has no published code, so JAR was rebuilt from its text, with a window of 31 pictures. The transformer reads the joints and not the inner layers of HRNet, because
its training movements have no pictures.

**Which HRNet?** The large one, HRNet-W32, is what most papers use. For the phone there are smaller ones:

| Pose model | Weights | Multiplications for one picture | App file | Within 10°, with transformer |
| --- | --- | --- | --- | --- |
| HRNet-W32 ("large") | 28.5 million | 7.6 billion | 58 MB | 70% |
| **Lite-HRNet-30 ("small")** | 1.8 million | 0.3 billion | 4 MB | 66% |
| Lite-HRNet-18 | 1.1 million | 0.2 billion | 5 MB | 56%, dropped |
| `yolov26n-640`, for comparison | 3.7 million | about 4 to 5 billion | 6 MB | 63% |

### Angles

The rows with the transformer and the convolution network use only the current picture and earlier ones, so they add no wait. "Shown" is the share of the angles that the app could show so that 80% of
them are good. It needs a way that knows how sure it is.

| Solution | Error | Within 10° | Within 15° | Shown at 80% good | Bent hip / knee within 10° | Jump from picture to picture |
| --- | --- | --- | --- | --- | --- | --- |
| YOLO + sensors, as measured | 48° to 67° / 122° to 144° | 12 to 15% | 17 to 21% | - | 8 to 13% / 5 to 11% | 44° to 51° |
| YOLO + sensors, noise averaged over 0.9 s | 22° to 38° / 69° to 105° | 18 to 28% | 26 to 38% | - | 18 to 26% / 16 to 27% | 9° to 14° |
| YOLO + floor | 10.3° / 43° | 49% | 63% | - | 36% / **51%** | 3.8° |
| YOLO, flat angle, for comparison | 10.5° / 47° | 48% | 63% | - | 7% / 16% | 3.1° |
| YOLO + network, one picture | 6.5° / 36° | 62% | 73% | 59% | 30% / 36% | 2.6° |
| YOLO + convolution network | 6.9° / 36° | 61% | 72% | 47% | 18% / 28% | 2.1° |
| YOLO + transformer | 6.6° / 35° | 63% | 73% | 54% | 20% / 30% | 1.7° |
| Small HRNet + JAR | 9.4° / 43° | 52% | 66% | - | 17% / 18% | 1.5° |
| Large HRNet + JAR | 8.6° / 40° | 55% | 68% | - | 19% / 18% | 1.4° |
| **Small HRNet + transformer** | 5.9° / 32° | 66% | 76% | 66% | 36% / 44% | 1.7° |
| **Large HRNet + transformer** | **5.3° / 26°** | **70%** | **80%** | **78%** | 40% / 46% | 1.5° |

What this shows:

- **HRNet + transformer is the best of the five.** With the large HRNet, 70% of all angles are good without any selection, and four of five can be shown at the owner's
  bar of 80%. Until now it was three of five.
- **Most of the gain comes from HRNet.** With YOLO, the network, the convolution network and the transformer are nearly the same (61 to 63%). With the large HRNet they reach
  65%, 68% and 70%. So the transformer pays off only together with HRNet. The convolution network was trained on YOLO's mistakes and a little shorter (5,000 instead of
  6,000 steps), so its 68% could be slightly too low.
- **JAR does what the paper says, but not what the app needs.** It halves the jumping. The angles themselves do not get better, because it smooths the flat
  angle, and that is wrong whenever the limb points towards the camera. Even with perfect joints it stays at 61%. It also has to wait for later pictures, 1 to 2 s.
- **The sensors make it worse.** The laser reaches 1.1 m, and in no picture was the person that close. Phase detection is off by at least 0.4 m at 3 m,
  and by more farther away. It also covers only 25 to 30% of the picture, which is not even counted here.
  Even if everybody stood at 2 m, it would reach 40 to 59%, with 0.9 s of averaging.
- **The floor alone is no better than the flat angle**, except for bent joints. There it is the best one for knees.
- **Bent joints stay below 60% with every solution.** The best values are 40% for hips and 51% for knees.

### Do the HRNets also work on real people?

Drawn people could suit one model more than another. So the same cut-outs from 13 real drill videos with one or two people (909 pictures) went through all three models:

| | Joints apart, share of the body height | Left and right leg disagree | Flat angles differ |
| --- | --- | --- | --- |
| Small HRNet and YOLO, real videos | 1.6% | 3.3% | 3.2° / 13° |
| Large HRNet and YOLO, real videos | 1.6% | 2.6% | 3.2° / 12° |
| Small HRNet and YOLO, drawn drill | 1.8% | 2.8% | 3.9° / 22° |
| Large HRNet and YOLO, drawn drill | 1.7% | 2.7% | 4.0° / 22° |

They agree on real people as well as on drawn ones. This does not show which one is right there, because the true angles are not known.

### On the phone

| Solution | Model files | Wait for later pictures | Works on a stand | Several people |
| --- | --- | --- | --- | --- |
| YOLO + sensors | 6 MB | No | Yes, but only within about 1 m | No: one direction |
| YOLO + floor | 6 MB | No | Yes, with the height of the phone | One run for each person |
| YOLO + network | 19 MB | No | Yes | One run for each person |
| HRNet + JAR | 11 MB with the small HRNet, 65 MB with the large one | 1 to 2 s | Yes | One run for each person |
| HRNet + transformer | 15 MB, 68 MB | No | Yes | One run for each person |

All files are converted and give the same results as the originals. The small HRNet had to be rewritten first: in its usual form, the phone's GPU would have taken only 120 of its 2,660
steps. Now it takes all of them.

**IPS, memory, battery use and heat were measured on 2026-12-27**, for 10 minutes each in a separate test app: [benchmark report](BENCHMARK_2026-12-27.md). All of them stay above
15 angles per second, so the large HRNet + transformer is the best choice so far.

## 16. How far to trust this

| Statement | Trust | Why |
| --- | --- | --- |
| ARCore gives no new depth on a still Pixel 8 | High | Measured on the phone, and Google describes it the same way |
| The laser does not help | High | Tape, 7 distances, each recording checked with a hand. One phone |
| Phase detection is too coarse | Medium to high | Measured on the phone, one room, no person |
| The pose model limits the angles more than depth does | Medium to high | Two separate simulations agree |
| The order of the ways (network better than flat picture, `yolov26n` better than `yolov11n`) | Medium to high | Same order in moving drill, still positions and groups |
| Bent joints are measured too straight | Medium to high | Same direction in all 17 movements with enough bent joints, and with both networks. The size on real people is not known |
| 84% good when only sure angles are shown | Low to medium | Tested on movements that were not used for the limits, but on the same drawn figure. Not true for bent hips |
| The exact numbers, such as 7.2° | Low to medium | Drawn people only, see below |
| HRNet better than YOLO, transformer better than the network | Medium | The same in all combinations, on one set of drawn movements. On real videos the models agree with each other, but nobody knows which one is right |
| The speed of the new parts on the phone | See the [benchmark report](BENCHMARK_2026-12-27.md#11-how-far-to-trust-this) | Measured on 2026-12-27 in a test app, not inside Drill Encoder |

**Why real errors may be larger**

- **Nearly all results come from one drawn place**, a lit competition hall with spectators: the moving drill, the still positions, the groups and the comparison of the five solutions. Only the light
  and night tests used other places (a covered square by day and at night, a room, a sunny field), and only with YOLO. Rain, mist, low sun and backlight were never tested.
- All people are one drawn figure in several sizes, builds and outfits. Real bodies, uniforms and rifles differ more.
- The training movements of the network were changed once after a look at the first results on these same drills. This makes the results a little optimistic.
- The network learned the typical mistakes of the pose model from the same kind of drawn pictures.
- In real videos the camera compresses the picture and changes its exposure. This was not part of the drawn pictures.

**Not tested**

- A model that reads depth from the picture itself. All networks here get only the joints
- HRNet at night, in other places, or in the conditions of section 9
- Real people with measured angles
- A pose model trained on drill
- Judging mistakes over many repetitions
- The distance from the floor with a tape on the real phone

**Results from other people, for comparison.** They used other movements and equipment:

- [OpenCap Monocular](https://arxiv.org/abs/2603.24733), one phone and a body fitted to the whole video: 4.8° on average for walking, squats and standing up. It
  needs a tripod and a server.
- A [study of MediaPipe](https://www.frontiersin.org/journals/sports-and-active-living/articles/10.3389/fspor.2025.1712332/full) with one person found that its 3D angles
  agreed less with motion capture than its flat ones.

## 17. Corrections made on the way

Statements from earlier in this work that turned out wrong or incomplete:

| First said | Correct |
| --- | --- |
| The Pixel 8 has no time-of-flight sensor | It has one, the VL53L1 for the autofocus. ARCore does not use it |
| Depth Anything 3 can be the reference for the wall test | It was up to 69% too far away as it comes. The tape is the reference |
| The person stood at 1, 2 and 3 m in the laser test | Going by body size, more likely at 1.1 to 1.4, 1.1 to 1.4 and 1.5 to 1.9 m |
| Known bone lengths will fix the depth | They help by 0.2° to 0.3° only |
| Sharper pictures do not help groups | They help a lot. An error in the comparison had matched spectators with the wrong people. All group results were measured again |
| Joining 13 pictures is the best network | For the typical error, one picture is as good or slightly better. Found while writing this report |
| 84% good holds for hips and knees in general | It holds for nearly straight ones. Of the shown bent hips only 34% are within 10°. Found while adding section 14 |
| Averages over many pictures should find mistakes better | They hardly help, because most of the error is the same in every picture |
| Timing is a strong side | For a movement as a whole. Of the single bends, one in three is missed |
| Groups need a sharper camera picture | They also need a model that takes 1280 px. The models in the app take 640 or 416 |

## 18. How to repeat the tests

- **Simulated drill:** the folder `Drill-Library/simulation`, next to this repository (about 270 MB). It has the scripts, the scenes, the networks and the pose models. Its
  `README.md` lists the commands. The drawn pictures (about 680 MB) are not kept, and drawing them again takes 1 to 2 hours.
- **Real drill:** 120 photos, 15 videos (19 minutes) and 30 drawn pictures in `Drill-Library`. They show other people and stay private
  ([drill test set](../testing.md#drill-test-set)).
- **Sensor tests:** separate test apps, not part of this repository. The method and the numbers are in [depth](../depth.md#the-autofocus-laser).

- **Five solutions (section 15):** `hrdet.py`, `cmp.py`, `shares.py`, `sens.py` and `hrreal.py` in the same folder. The test app for the phone is in `Drill-Library/phone_test`.
- **Against the goal (section 14):** the `goal_*.py` scripts in the same folder, `goal_share.py` first.

The results of the simulated drill in sections 8 to 12 were calculated again on 2026-12-26 from the saved detections, with the final networks. The rows with the
fitted body in section 10 and the exact place of each joint from two phones in section 11 are from an earlier run on the same day.
