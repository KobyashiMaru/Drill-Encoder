# Report: joint angles in all conditions, on real athletes, and against models that see the picture

2026-12-28. The [first report](JOINT_ANGLES_2026-12-26.md) had nearly all of its angle numbers from one drawn place, a lit hall. This one tests what was missing:

1. rain, mist, low sun, backlight, night, other places and steep views, in drawings where every angle is known,
2. real athletes with known 3D joints, from a public dataset,
3. models that work out the 3D joints from the picture itself and exist in a phone format.

This report is a record of its date. What is true today is in [joint angles](../joint_angles.md). The transformer was trained again later that day ([report](RETRAIN_2026-12-28.md)); the numbers here are from before.

**Contents**

1. [Summary](#1-summary)
2. [What was tested](#2-what-was-tested)
3. [Results: all drawn conditions](#3-results-all-drawn-conditions)
4. [Results: real athletes](#4-results-real-athletes)
5. [Do the drawings match reality?](#5-do-the-drawings-match-reality)
6. [Are models that see the picture better?](#6-are-models-that-see-the-picture-better)
7. [Is "sure" still sure?](#7-is-sure-still-sure)
8. [What this means for the app](#8-what-this-means-for-the-app)
9. [How far to trust this](#9-how-far-to-trust-this)
10. [Mistakes made on the way](#10-mistakes-made-on-the-way)
11. [How to repeat it](#11-how-to-repeat-it)

## 1. Summary

**The earlier numbers were too good.** They hold for the lit hall, but not for everything. Large HRNet + transformer has 70% of the angles within 10° in the hall and 56% over all
conditions. YOLO + angle network has 62% and 43%.

**Large HRNet + transformer is still the best solution of all that were tested,** also on real athletes and against the models that see the picture.

| Solution | All 36 scenes, all heights | Without night, thick mist and steep views | Real athletes |
| --- | --- | --- | --- |
| Large HRNet + transformer | 56% | 65% | 61% |
| Small HRNet + transformer | 52% | 60% | 59% |
| YOLO + transformer | 50% | 58% | 57% |
| YOLO + CNN | 49% | 57% | 58% |
| YOLO + angle network | 43% | 57% | 55% |
| Large HRNet + JAR | 45% | 52% | 52% |
| Small HRNet + JAR | 42% | 47% | 50% |
| YOLO + floor | 37% | 46% | 44% |
| YOLO + sensors | 18% | 21% | - |
| RTMW3D-L *(sees the picture)* | 44% | 53% | 53% |
| MediaPipe heavy *(sees the picture)* | 39% | 48% | 47% |
| MediaPipe full *(sees the picture)* | 35% | 43% | 50% |
| MediaPipe lite *(sees the picture)* | 35% | 42% | 48% |
| With exact joints: transformer | 77% | 80% | 68% |
| With exact joints: angle network | 69% | 77% | 66% |

Share of the angles within 10°. A person who is not found counts as wrong.

- **Real athletes confirm the drawings in daylight.** For all 12 solutions, the drawings and the real athletes differ by 6 points at most.
- **Weather and darkness hurt the search for the joints, not the step from joints to angles.** With exact joints, the angles are as good at night and in rain as in the sun.
- **Steep views from above are the weak point of the angle networks.** They were trained with the phone at 0.3 to 2.2 m, and the steep views are from 3.5 to 5 m.
- **Models that see the picture are not better.** On real athletes the best of them, RTMW3D-L, has 53%, against 61% for the large HRNet + transformer and 55% for the angle network.
- **80% is not reached by showing every angle.** Even with exact joints, the networks reach 77 to 80% on drawings in good conditions, and 66 to 68% on real people, where a part of the gap is the dataset's own error. The app has to choose what it shows.
- **Choosing works, but less well than thought.** On real athletes the large HRNet + transformer is sure of 49% of the angles, and 72% of these are good. In daylight drawings it is 58% and 81%.

![Angles within 10 degrees by condition for four solutions](img/conditions_angles.png)

## 2. What was tested

### Drawings

![The 16 kinds of light, weather and place](img/conditions.jpg)

48,600 pictures in 36 scenes:

- **Outside**, each on a field, a plaza and a street: sun, low sun from the side, sun behind the person, overcast, rain, mist, thick mist, night, night with mist, night with rain.
- **Under a roof:** hall and room, each in normal light and with a bright window behind the person, and under a bridge by day and by night.

Each scene was seen from 5 directions and 3 heights: 0.4 m, 1.3 m and steep from above (3.5 to 5 m up, looking 46° down). That gives 540 combinations. Each combination has 3 movements of 2 seconds, and each
of the 21 movements appears in every scene. **Not every movement was drawn in every scene from every direction and height.** That would need seven times as many pictures.

Mist and rain were added to the drawn pictures from the distance of each pixel: far things fade first, rain has streaks, wet ground and drops on the lens. Night pictures got the grain of a phone camera.

**Correction (2026-12-30): the street lamps of the field, plaza and street gave no light.** Each one sat exactly on top of its pole, and the pole shaded all of it: on one picture of the field, the mean brightness is 35 of 255 with the lamps on and with them off,
and 135 once the poles cast no shadow. So every outdoor night row of this report shows a place lit by the sky only, darker than a lit street. The night under the bridge is not affected. The numbers were not measured again.

### Real athletes

[ASPset-510](https://archive.org/details/aspset510): the 60 test clips (4,591 pictures at 16.7 per second) of two athletes on a sports field by day. They warm up (squats, lunges, knee lifts, arm swings) and play ball and racket games, some with a bat in their hands.
Each clip is seen by one of three cameras, 1.2 m high and 17 to 20 m away. The makers measured the 3D joints with all cameras together, without markers. The dataset is in the public domain (CC0).

The video is 4K. It was made smaller so that a person is about 210 pixels tall, as at 4 m in the app. The tilt of the camera and its height, which the app would know, were taken from the feet on the ground.

### Solutions

The solutions are those of the [benchmark report](BENCHMARK_2026-12-27.md#2-what-was-measured). None of them gives the picture to the step that works out the angles. It only gets the joints. Three kinds of models that do see the picture were added:

| Model | Made by | Size in phone format | Licence |
| --- | --- | --- | --- |
| [MediaPipe Pose Landmarker](https://developers.google.com/edge/mediapipe/solutions/vision/pose_landmarker) lite, full, heavy | Google, for phones | 6, 9 and 31 MB | Apache 2.0 |
| [RTMW3D-L](https://github.com/open-mmlab/mmpose/tree/main/projects/rtmpose3d) | OpenMMLab | 115 MB | Apache 2.0 |

They ran on the Mac. Their speed on the phone was not measured.

**The angle network** (called "network" in the earlier reports) is a small fully connected network. It gets the 12 joints of one picture, how sure the pose model is of each, the tilt of the phone and its height, and gives 8 angles.
The CNN and the transformer get the same for 27 pictures.

## 3. Results: all drawn conditions

All tables show the share of the angles within 10°. The last column shows the angle network with exact joints: what is left when the pose model makes no mistakes.

### Light and weather

All three heights together:

| Light and weather | Large HRNet + transformer | Small HRNet + transformer | YOLO + CNN | YOLO + angle network | RTMW3D-L | MediaPipe heavy | Exact joints + angle network |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Normal indoor light | 66% | 63% | 58% | 55% | 53% | 46% | 70% |
| Bright window behind the person | 59% | 56% | 52% | 49% | 49% | 43% | 69% |
| Sun | 62% | 59% | 58% | 53% | 51% | 45% | 70% |
| Low sun from the side | 62% | 58% | 54% | 52% | 48% | 44% | 70% |
| Sun behind the person | 62% | 58% | 55% | 50% | 49% | 45% | 68% |
| Overcast | 61% | 56% | 55% | 50% | 49% | 44% | 68% |
| Rain, wet ground, drops on the lens | 56% | 51% | 49% | 46% | 46% | 41% | 71% |
| Mist, 25 m sight | 60% | 54% | 51% | 46% | 46% | 43% | 68% |
| Thick mist, 10 m sight | 55% | 50% | 45% | 34% | 39% | 37% | 68% |
| Night, lamps without light ([correction](#drawings)) | 52% | 48% | 44% | 34% | 39% | 34% | 68% |
| Night and mist | 40% | 38% | 33% | 26% | 29% | 24% | 68% |
| Night and rain | 38% | 35% | 31% | 19% | 26% | 19% | 71% |

- **Daylight and indoors are close together.** Low sun and backlight do no harm.
- **At night, the one-picture angle network loses most,** from 55% to 34%. The solutions that read 27 pictures lose about 14 points. They still give an angle when the person is lost in some of the pictures.
- **Mist or rain at night is the worst.** From steep above the person is hardly found at all.

### Height of the phone

| Phone | Large HRNet + transformer | Small HRNet + transformer | YOLO + CNN | YOLO + angle network | RTMW3D-L | MediaPipe heavy | Exact joints + angle network |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 0.4 m, low | 63% | 58% | 54% | 51% | 49% | 45% | 76% |
| 1.3 m, chest | 61% | 56% | 53% | 49% | 50% | 42% | 78% |
| 3.5 to 5 m up, 46° down | 45% | 43% | 40% | 29% | 32% | 29% | 54% |

### Large HRNet + transformer, light and height together

| Large HRNet + transformer | 0.4 m | 1.3 m | 3.5 to 5 m up |
| --- | --- | --- | --- |
| Normal indoor light | 70% | 70% | 57% |
| Bright window behind | 62% | 62% | 54% |
| Sun | 66% | 66% | 56% |
| Low sun | 68% | 69% | 50% |
| Sun behind the person | 68% | 62% | 58% |
| Overcast | 65% | 61% | 57% |
| Rain | 59% | 63% | 47% |
| Mist | 65% | 60% | 55% |
| Thick mist | 62% | 57% | 45% |
| Night | 53% | 56% | 46% |
| Night and mist | 58% | 54% | 7% |
| Night and rain | 53% | 51% | 10% |

**60% or more:** daylight, indoors and light mist, with the phone at 0.4 to 1.3 m. Rain and thick mist are at the edge. **Below 60%:** night, and everything from steep above.

### Direction

| Person seen from | Large HRNet + transformer | Small HRNet + transformer | YOLO + CNN | YOLO + angle network | RTMW3D-L | MediaPipe heavy | Exact joints + angle network |
| --- | --- | --- | --- | --- | --- | --- | --- |
| The front | 53% | 51% | 48% | 43% | 44% | 38% | 61% |
| Half front, their left | 63% | 58% | 52% | 48% | 45% | 40% | 72% |
| Their left side | 58% | 53% | 50% | 42% | 45% | 42% | 75% |
| Half back | 56% | 53% | 49% | 42% | 41% | 37% | 74% |
| Behind | 51% | 48% | 46% | 40% | 42% | 37% | 63% |

### Place

| Place | Large HRNet + transformer | Small HRNet + transformer | YOLO + CNN | YOLO + angle network | RTMW3D-L | MediaPipe heavy | Exact joints + angle network |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Hall with spectators (the earlier test) | 64% | 61% | 56% | 51% | 52% | 45% | 69% |
| Room | 62% | 59% | 54% | 53% | 50% | 44% | 70% |
| Under a bridge, day | 68% | 65% | 61% | 54% | 55% | 46% | 69% |
| Under a bridge, night, lit | 63% | 60% | 56% | 55% | 50% | 45% | 69% |
| Field | 55% | 52% | 48% | 42% | 42% | 38% | 69% |
| Plaza | 56% | 51% | 48% | 41% | 42% | 38% | 69% |
| Street with cars and trees | 54% | 50% | 47% | 40% | 43% | 37% | 69% |

The outdoor rows contain the night and mist, the hall and the room do not. So this table does not say that a field is harder than a hall.

### Movement

| Movement (phone low or at the chest) | Large HRNet + transformer | Small HRNet + transformer | YOLO + CNN | YOLO + angle network | RTMW3D-L | MediaPipe heavy | Exact joints + angle network |
| --- | --- | --- | --- | --- | --- | --- | --- |
| About face | 77% | 73% | 69% | 62% | 56% | 51% | 90% |
| Front spin | 77% | 71% | 72% | 68% | 57% | 47% | 80% |
| Backward march | 75% | 70% | 68% | 68% | 55% | 60% | 90% |
| Manual of arms | 75% | 72% | 70% | 66% | 58% | 50% | 84% |
| Half step | 73% | 69% | 66% | 71% | 56% | 62% | 89% |
| March, arms swing | 72% | 71% | 66% | 59% | 52% | 51% | 92% |
| Whirl | 71% | 63% | 58% | 59% | 55% | 46% | 89% |
| High kicks | 67% | 63% | 57% | 43% | 53% | 34% | 53% |
| Overhead spin | 65% | 66% | 67% | 60% | 55% | 49% | 70% |
| March in place | 63% | 57% | 51% | 51% | 55% | 49% | 83% |
| Column turn | 63% | 56% | 54% | 48% | 50% | 44% | 89% |
| March, rifle | 62% | 54% | 50% | 44% | 48% | 45% | 85% |
| Toss and catch | 61% | 55% | 53% | 52% | 45% | 47% | 67% |
| March, port arms | 57% | 50% | 46% | 41% | 44% | 37% | 78% |
| Kneel and rise | 56% | 50% | 38% | 29% | 46% | 37% | 83% |
| Spin while walking | 54% | 48% | 45% | 44% | 44% | 35% | 66% |
| Lunges | 53% | 49% | 42% | 42% | 48% | 38% | 83% |
| High step march | 53% | 44% | 41% | 37% | 41% | 36% | 75% |
| Jumps | 51% | 46% | 41% | 44% | 49% | 41% | 64% |
| Side lunges | 48% | 43% | 39% | 35% | 45% | 30% | 63% |
| Squats | 33% | 32% | 28% | 27% | 31% | 28% | 52% |

Squats, lunges and jumps are among the weakest again, as in the first report. In squats, even exact joints give only 52%, so there the angle network itself is the limit.

## 4. Results: real athletes

| Solution | Within 10° | Within 15° | Typical / large error | Hip | Shoulder | Knee | Elbow |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Large HRNet + transformer | 61% | 76% | 7.4° / 25° | 67% | 67% | 63% | 48% |
| Small HRNet + transformer | 59% | 74% | 7.9° / 28° | 65% | 65% | 61% | 43% |
| YOLO + transformer | 57% | 72% | 8.3° / 29° | 63% | 67% | 57% | 42% |
| YOLO + CNN | 58% | 72% | 8.2° / 29° | 63% | 65% | 59% | 43% |
| YOLO + angle network | 55% | 69% | 8.3° / 28° | 60% | 62% | 56% | 40% |
| Large HRNet + JAR | 52% | 67% | 9.5° / 33° | 47% | 57% | 55% | 50% |
| Small HRNet + JAR | 50% | 65% | 10.1° / 35° | 44% | 55% | 53% | 46% |
| YOLO + floor | 44% | 58% | 11.3° / 39° | 53% | 42% | 48% | 32% |
| RTMW3D-L *(sees the picture)* | 53% | 67% | 8.3° / 31° | 53% | 59% | 58% | 43% |
| MediaPipe heavy *(sees the picture)* | 47% | 64% | 10.1° / 29° | 54% | 50% | 51% | 35% |
| MediaPipe full *(sees the picture)* | 50% | 66% | 9.4° / 29° | 56% | 58% | 51% | 37% |
| MediaPipe lite *(sees the picture)* | 48% | 64% | 9.8° / 30° | 59% | 56% | 45% | 34% |
| With exact joints: transformer | 68% | 82% | 6.4° / 21° | 75% | 70% | 66% | 59% |
| With exact joints: angle network | 66% | 80% | 6.8° / 22° | 70% | 71% | 67% | 55% |

"Typical / large" means that half of the errors are below the first number and 9 of 10 below the second.

- **Compared clip by clip,** the large HRNet + transformer is better than RTMW3D-L in 48 of 60 clips, than MediaPipe full in 49 and than the small HRNet + transformer in 48.
- **The angle network** is better than MediaPipe full in 41 of 60 clips. Against RTMW3D-L it is close: 35 of 60, on average 3 points better. YOLO + CNN and YOLO + transformer are not clearly better than the angle network here.
- **The elbow is the hardest joint** for every solution. All of them see it straighter than the dataset says, by 1° to 10°.
- **Each model places joints a little differently.** With the fixed offset of each joint taken out, the large HRNet + transformer has 64%, RTMW3D-L 59%, the angle network 56% and MediaPipe full 52%.

## 5. Do the drawings match reality?

**Yes, in daylight.** The drawings with the same kind of light (outside by day, phone low or at the chest) against the real athletes:

![Drawn people and real athletes side by side](img/drawn_and_real.png)

| Solution | Drawn, outside in daylight | Real athletes | Difference |
| --- | --- | --- | --- |
| Large HRNet + transformer | 66% | 61% | -5 |
| Small HRNet + transformer | 60% | 59% | -1 |
| YOLO + transformer | 59% | 57% | -2 |
| YOLO + CNN | 58% | 58% | +0 |
| YOLO + angle network | 58% | 55% | -3 |
| Large HRNet + JAR | 52% | 52% | +0 |
| Small HRNet + JAR | 47% | 50% | +3 |
| YOLO + floor | 47% | 44% | -3 |
| RTMW3D-L *(sees the picture)* | 54% | 53% | -1 |
| MediaPipe heavy *(sees the picture)* | 48% | 47% | -1 |
| MediaPipe full *(sees the picture)* | 44% | 50% | +6 |
| MediaPipe lite *(sees the picture)* | 42% | 48% | +6 |
| With exact joints: transformer | 81% | 68% | -13 |
| With exact joints: angle network | 77% | 66% | -11 |

The order is nearly the same too. Only solutions that are a few points apart change places. For our solutions, drawings and reality differ by 0 to 5 points. MediaPipe lite and full do 6 points better on real people than on drawings.

**The two rows with exact joints do not match:** 81% on drawings and 68% on real people. There are three possible reasons, and this test cannot separate them:

- The dataset is not exact. Within a clip, the forearm of the same person changes its length by 19% on average, and the thigh by 10% (from the 5th to the 95th percentile). Real bones do not.
- Its joints are defined a little differently. Even with its exact joints, the elbows come out 5° to 6° too straight.
- Real bodies may move differently from the made-up ones that the networks learned from.

**This says nothing about rain, mist, night and steep views.** No public dataset with a free licence was found for them.

## 6. Are models that see the picture better?

**No, not the ones that were tested.** The question was whether a fully connected network that never sees the picture can be good enough. On real athletes, with one picture each:

| One picture, real athletes | Sees the picture | Within 10° |
| --- | --- | --- |
| YOLO + angle network | no | 55% |
| RTMW3D-L | yes | 53% |
| MediaPipe full | yes | 50% |

In the dark and in thick mist it is different: there RTMW3D-L is better than YOLO + angle network (39% against 34% at night). The reason is finding the joints, because the angle network with exact joints does not get worse at night. The large HRNet + transformer is better than both in every kind of light.

**But the doubt has a point.** Joints alone do not settle everything: a limb that points to or away from the phone can bend in different ways and look the same as joints. With exact joints, the networks stop at 77 to 80% on drawings in good conditions.
A picture contains hints that the joints do not (shading, how wide a limb looks, what hides what). A model that uses both the joints and the picture was not tested.

## 7. Is "sure" still sure?

The networks say how sure they are of each angle. For this test, limits were chosen so that 80% of the shown angles are good in daylight and indoor drawings. They were then used unchanged everywhere else:

| Shown, and how much of it is good | Large HRNet + transformer | Small HRNet + transformer | YOLO + CNN | YOLO + angle network |
| --- | --- | --- | --- | --- |
| Daylight and indoors (other pictures than the ones the limits come from) | 58%, 81% good | 44%, 81% good | 40%, 81% good | 46%, 81% good |
| Rain | 52%, 76% good | 34%, 78% good | 33%, 77% good | 42%, 75% good |
| Mist | 51%, 76% good | 36%, 76% good | 34%, 75% good | 41%, 75% good |
| Thick mist | 49%, 74% good | 34%, 75% good | 29%, 70% good | 30%, 73% good |
| Night | 48%, 74% good | 34%, 74% good | 26%, 73% good | 28%, 72% good |
| Night and mist | 45%, 74% good | 30%, 78% good | 20%, 76% good | 26%, 74% good |
| Night and rain | 46%, 71% good | 29%, 72% good | 21%, 69% good | 20%, 70% good |
| Steep from above, daylight and indoors | 34%, 79% good | 23%, 80% good | 34%, 75% good | 36%, 60% good |
| **Real athletes** | 49%, 72% good | 37%, 72% good | 27%, 72% good | 28%, 72% good |

- **Being sure carries over, with a loss.** In bad weather, at night and on real people, 69 to 78% of the shown angles are good instead of 81%. From steep above, YOLO + angle network drops to 60%: it does not notice that it is wrong there.
- **The first report said** that the large HRNet + transformer can show 78% of the angles with 80% good. That is true for the hall. In all daylight and indoor scenes it is 58%, and on real athletes 49% with 72% good.
- **Bent hips and knees stay the weak point.** Of those that the large HRNet + transformer shows, 54% are good in daylight drawings and 60% on real athletes.

## 8. What this means for the app

1. **Keep the large HRNet + transformer as the first choice.** Nothing tested was better, on drawings or on real people, and it is [fast enough on the phone](BENCHMARK_2026-12-27.md).
2. **Tell people where it works:** daylight or indoors, phone between knee and chest height. At night, in thick mist and from high up, the app should say that it is not sure.
3. **Show only what is sure.** That gives about half of the angles with about 72% good on real people: above the 60% that is somewhat acceptable, below the 80% that is enough.
4. **To get to 80%,** these steps look best, in this order:
   - Train the angle networks for steep views (cheap, only the made-up training changes).
   - Set the limits of "sure" on real people instead of drawings.
   - Give the transformer the features of HRNet, not only the joints. This needs training pictures with known angles.

## 9. How far to trust this

| Statement | Trust | Why |
| --- | --- | --- |
| Large HRNet + transformer is the best of the tested solutions | High | First in all 12 kinds of light, at all 3 heights and on real athletes |
| About 60% within 10° in daylight | Medium to high | Drawings and real athletes agree, but only two real people |
| Models that see the picture are not better | Medium | Only two families tested, with their finished weights |
| Numbers for rain, mist and night | Low to medium | Drawn only |
| The steep views are fixable by training | Not tested | |

- **Help that our solutions had:** the tilt and height of the phone. The app has both. The models that see the picture do not use them.
- **No drill in the real test:** no rifle, no marching, no uniform, no group. Both people wear sports clothes, on one field in daylight.
- **The dataset is not exact** (section 5). A part of the error in section 4 is the dataset's own, so the real numbers may be a little better.
- **The person was chosen beforehand.** In 9 of the 60 real clips a bystander was larger in the picture. The app needs a way to choose the person.

## 10. Mistakes made on the way

- In the first run on real athletes the scripts followed the tallest person, in 9 clips a bystander. All clips were repeated with the right person for every model.
- RTMW3D-L first got 39%, because pictures that it was never given counted as wrong. Right is 53%.

## 11. How to repeat it

Scripts and models are in `Drill-Library/simulation` and `Drill-Library/real`, next to this repository. In `simulation`:

| Step | Command |
| --- | --- |
| Make the jobs and draw | `python wjobs.py 0 1 2`, then `sh wdrawall.sh 00 01 02` (Blender, about 2 hours) |
| Weather, joints, angles | `python wmerge.py 0`, `sh wdet.sh 00`, `python weval.py W00`, the same for 1 and 2 |
| Models that see the picture | `python imgmodels.py heavy W00 1 2` (also `lite`, `full`), `python imgmodels.py rtmw3d W00 5 2` |
| Real athletes | `python aspset.py make`, then `sh asprun2.sh` |
| Tables | `python wtab.py W00 W01 W02`, `python wcmp.py Wasp`, `python wpair.py Wasp`, `python wsure.py` |
| Figures and this report | `python wfigs.py OUTDIR`, `python wreport.py report/template.md OUT.md` |
