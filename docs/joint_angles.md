# Joint angles

How exactly the app could measure the angle of the elbow, shoulder, hip and knee, and what limits it. **None of this is in
the app yet**. Four tests on a Mac and a phone stand behind it:

- [About 12,000 drawn pictures](reports/JOINT_ANGLES_2026-12-26.md), nearly all in a lit hall, with the sensor tests and the reasons.
- [48,600 drawn pictures in 36 scenes, and two real athletes](reports/CONDITIONS_2026-12-28.md): rain, mist, night, other places, steep views,
  and models that see the picture.
- [Speed, heat and power on a Pixel 8](reports/BENCHMARK_2026-12-27.md).
- [The transformer trained again](reports/RETRAIN_2026-12-28.md) for bent joints and steep views, with 18 new movements as the test.

Errors are written as "typical / large": half of the angles are closer than the first number, 9 of 10 are closer than the
second.

## The short answer

- **The pose model is the limit, not depth.** With the joints that YOLO finds, even a perfect depth sensor only gave 9° /
  38° on still positions, against 10° / 52° for the angle in the flat picture (`yolov11n-640`).
- **The best solution so far is a large HRNet with a small transformer.** By day and indoors it has about 65% of the angles within 10° on
  drawings and 61% on real athletes. That is good enough to see how a movement goes, but not to judge a small mistake.
- **At night, in thick mist and from steep above it is below 60%.** The outdoor nights were drawn darker than meant ([correction](reports/CONDITIONS_2026-12-28.md#drawings)), so a lit street may be better.
- **A newly trained transformer is better at hips, knees, bent joints and steep views** ([below](#the-transformer-trained-again)). It is only on the Mac so far.
- **The app has to choose what it shows.** On real athletes it can show 44% of the angles, and 75% of these are good.
- **Put the phone at the side or at 45°.** From in front or behind, bent hips cannot be trusted.

## Everywhere, and on real people

Share of the angles within 10°. A person who is not found counts as wrong:

| Solution | Drawn: day, indoors, rain, light mist | Drawn: everything, with night and steep views | Real athletes, by day |
| --- | --- | --- | --- |
| **Large HRNet + transformer** | **65%** | **56%** | **61%** |
| Small HRNet + transformer | 60% | 52% | 59% |
| YOLO + CNN | 57% | 49% | 58% |
| YOLO + angle network | 57% | 43% | 55% |
| RTMW3D-L, sees the picture | 53% | 44% | 53% |
| MediaPipe full, sees the picture | 43% | 35% | 50% |
| MediaPipe heavy, sees the picture | 48% | 39% | 47% |
| Large HRNet + JAR | 52% | 45% | 52% |
| YOLO + floor | 46% | 37% | 44% |

- **Drawings and real athletes agree by day**, to 6 points at most. For rain, mist, night and steep views there are only drawings.
- **Models that work out the angles from the picture are not better**, although our networks only get the joints.
- **Weather and darkness hurt the search for the joints.** With exact joints, the angles are as good at night as by day.
- **Steep views (3.5 to 5 m up) hurt the angle networks themselves.** They were trained with the phone at 0.3 to 2.2 m.
- Two real people, no rifle, no uniform: this is not a test with real drill yet.

## The transformer trained again

The table above has the old transformer. The new one got squats, lunges, kneeling and rifle holds, phones up to 5.6 m high, people of 1.45 to 2 m and the
floor as a reference. Tested on 18 movements that neither had seen:

| Within 10° | Old | New |
| --- | --- | --- |
| By day and indoors, all angles | 54% | 56% |
| Hips and knees | 53% | **63%** |
| Bent hips and knees | 34% | **50%** |
| Steep from above, by day | 44% | **56%** |
| Steep from above, at night or in rain and mist | 32% | 35% |
| Real athletes, all angles | 61% | 63% |

With the recommended limits, on the same movements by day:

| | Hips and knees shown | Good | Bent hips good | Bent knees good |
| --- | --- | --- | --- | --- |
| **From the side or at 45°** | 49% | **86%** | 68% | 80% |
| All directions | 39% | 82% | 51% | 80% |

- **From in front or behind, 15% of the bent hips would be shown as straight.** Only hiding the hip in this view prevents it.
- **New kinds of movement are about 10 points worse** than the drill movements of the earlier rounds.
- **Finding the joints is now the limit.** With exact joints the new transformer has 73% by day instead of 56%.
- Shoulders got worse in some views, and nearly straight knees and elbows on real athletes by 4 to 5 points.
- It is as fast as the old one on a Pixel 8: 23.4 IPS on average over 10 minutes on battery, in a test app without ARCore ([report](reports/RETRAIN_2026-12-28.md#on-the-phone)).

**The sections below come from the first test, in the lit hall.** Their comparisons still help, but their percentages are too good for other places.

## In the lit hall

Moving drill, one person, 21 movements seen from 5 directions, 5,040 pictures. The network here is the one for 13 pictures:

| Way | Error | Within 10° | Left and right mixed up |
| --- | --- | --- | --- |
| Angle in the flat picture, `yolov11n-640` (the default model) | 11.6° / 50° | 44% | 8.5% |
| Network, `yolov11n-640` | 8.8° / 40° | 54% | |
| Network, `yolov26n-640` | 7.4° / 34° | 60% | 7.0% |
| Network, `yolov26n-640` with a closer look | 7.2° / 34° | 61% | 2.4% |
| The same, only the 83% of the angles of which the network is sure | 6.1° / 26° | 67% | |
| Network, if the pose model made no mistakes | 5.0° / 19° | 76% | |

By joint, with the closer look: hip 4.5° / 21°, shoulder 7.4° / 29°, knee 8.2° / 32°, elbow 10.5° / 51°. The rifle and the
body often hide an elbow.

## Against the goal

**Everywhere:** the large HRNet + old transformer shows 58% of the angles by day and indoors with 81% good, and 45 to 52% in rain, mist and at night with 71 to 76% good. On real
athletes it is 49% with 72% good ([report](reports/CONDITIONS_2026-12-28.md#7-is-sure-still-sure)). The rest of this section is the lit hall.

The [bar](../ROADMAP.md#goal-and-quality-bar) is good information in 80% of the cases, and 60% is somewhat acceptable. With "good" as within 10°, for
the network with one picture and a closer look:

| | Shown | Good |
| --- | --- | --- |
| All angles | 100% | 62% |
| Only when the network is sure enough | 49% | 84% |
| The same limits at night, in groups (people who were found), in still positions | 42 to 49% | 81 to 83% |
| The same limits in positions done slightly wrong | 45% | 65% |
| The same limits, only hips and knees over 140° | 95% and 57% | 92% and 88% |
| **The same limits, only bent hips and bent knees (under 140°)** | 74% and 29% | **34% and 73%** |

So **the app has to choose what it shows, and it cannot show bent hips yet.** Bent joints are measured too straight, typically by about 15°, mostly by the pose model. The limits, one for each joint, were chosen on some movements and tested on others. Averages over a whole movement
hardly help, because the error is mostly the same in each picture. The timing of a whole movement is good: the curve of a joint is at most 0.07 s
early or late in 92% of 334 curves. But only 66% of the single bends are found. The [plan](plans/EXECUTION_PLAN_ANGLES.md) builds on this, and the
[report](reports/JOINT_ANGLES_2026-12-26.md#14-results-against-the-goal-of-80) has the details.

## Better pose model: HRNet

Five solutions got the same drawn moving drill in the lit hall. "Shown" is the share of the angles that the app could show so that 80% of them are good:

| Solution | Error | Within 10° | Shown at 80% good | Bent hip / knee within 10° |
| --- | --- | --- | --- | --- |
| YOLO + laser and phase detection | 48° / 122° or worse | 12 to 15% | - | 13% / 11% or worse |
| YOLO + body fitted on the floor | 10.3° / 43° | 49% | - | 36% / 51% |
| YOLO + angle network, one picture | 6.5° / 36° | 62% | 59% | 30% / 36% |
| Small HRNet (Lite-HRNet-30) + transformer | 5.9° / 32° | 66% | 66% | 36% / 44% |
| **Large HRNet (HRNet-W32) + transformer** | **5.3° / 26°** | **70%** | **78%** | 40% / 46% |
| Large HRNet + [JAR](https://arxiv.org/abs/2507.11075), which smooths each joint angle | 8.6° / 40° | 55% | - | 19% / 18% |

- **HRNet + transformer is the best on angles, and a Pixel 8 is fast enough for it.** In a test app without ARCore, the large HRNet gave 23 angles per second at the start, 21 after
  10 minutes and 19 after 30, the small one 24 to 25 all the time. The small one also uses less power (4.4 W instead of 5.5 W) and memory (380 MB instead of 530 MB). Held at 15 per
  second, the large one is steady and uses 1 W less, but after half an hour the phone is just as warm ([measured on the phone](reports/BENCHMARK_2026-12-27.md)). Inside Drill Encoder nobody has measured them.
- The transformer reads the joints of 27 pictures, uses no later ones and has 2.1 million weights.
- An HRNet needs a cut-out for each person. YOLO finds the person at the start and when it is lost. YOLO on every picture, or its joints mixed with those of HRNet, does not make the
  angles better, and YOLO on every picture halves the speed to 11.7 IPS ([test](reports/RETRAIN_2026-12-28.md#yolo-hrnet-and-the-transformer-together)).
- Smoothing alone does not help: it halves the jumping, but the angles stay as wrong as in the flat picture.
- [All numbers](reports/JOINT_ANGLES_2026-12-26.md#15-results-five-solutions-compared).

## What the steps are

- **Closer look:** the model gets a square cut-out around the person instead of the whole picture. The cut-out comes from
  where the person was in the picture before, so one person still needs one model run for each picture. Several people
  need one run each.
- **Network:** small, 7 million weights, trained only on made-up bodies and movements. It gets the 12 joints of 13
  pictures (0.9 s), the tilt of the phone and its height compared with the person, and gives 8 angles and how sure it is
  of each one. It needs no depth. Rough values are enough: a height 30% off, a tilt 10° off or a focal length 10% off
  changes the error by 0.1° at most.
- **One picture works too.** The same network with a single picture gives 6.5° / 36°, and 4.6° / 19° for the 72% of which it is sure. It jumps more
  from picture to picture, and it needs a good height of the phone (14° when the height is 30% too low).
- **Fewer pictures are fine:** 7.2° at 15 pictures a second, 7.5° at 5.

## What makes it better or worse

| Condition | Result |
| --- | --- |
| Joint hidden (still positions) | 11.6° / 50°, against 5.3° / 23° when it is seen |
| Direction | From the front or from behind the knee is worst (12° to 13°), from the side or turned by 45° it is best (6° to 7°) |
| Movement | Best: spins in front and about face (3° to 4°). Marching 5° to 10°. Worst: squats 17°, jumps 14°, lunges and kneeling 11° |
| Distance | A person is found up to 7 m. At 10 m only in 25% of the pictures, at 14 m never |
| Clothing, daylight, phone height 0.25 to 2 m, tilt up to 20°, body size | Small effect. Night, thick mist and steep views are [much worse](#everywhere-and-on-real-people). With a mask and a dark cap, left and right are mixed up more often |
| Motion blur | None up to 1/30 s exposure, a little at 1/15 s |
| Grain in the dark | Strong grain more than doubles the error, and left and right are mixed up in 29% |
| Half of the body outside of the picture | Not usable (13° / 64°) |
| Two phones, each with the network, taking the surer angle | 5.9° / 31° at a right angle, 5.9° / 24° for the two diagonal views. No calibration, only the same moment |
| The person's own limb lengths | Hardly any effect (0.2° to 0.3°) |

**Small mistakes stay invisible to one picture.** Positions done slightly wrong were compared with the ideal position. Of
the angles that were more than 15° wrong, 49 to 71% were noticed, and 23 to 51% of the good ones were reported as wrong. A
model performer seen from the same side as the comparison gives 59% and 28%.

## Groups

18 formations with 2 to 18 people, `yolov26n`. What counts is how much of a person the others leave visible. "Found" comes
from 93 pictures that were drawn twice as sharp, the error from all 1,368.

| Visible | Found, 640 px | Found, 1280 px | Error, 640 px with a closer look |
| --- | --- | --- | --- |
| Nearly all | 87% | 99% | 8.1° / 39° |
| Half to most | 54% | 82% | 8.7° / 37° |
| Less than half | 11% | 20% | 11.7° / 39° |

- **Groups need sharper pictures.** In a platoon of 18 marching past, 22% of the people who are at least half visible are
  found at 640 px and 83% at 1280 px, in moments that are easier than most: over the whole march past it is 8% at 640 px. The app gets 640×480 from the
  camera today and its models take 640 px at most, so it would need a larger picture and a model for 1280 px. The sharper picture also finds the spectators.
- **Following the same person is not solved.** With simple following by position, people got mixed up when two pairs
  crossed (9 times in 19 s) and in a rank of 4 seen from the side (10 times in 10 s). The errors above assume perfect
  following.

## Does this hold for real drill?

Nobody knows the true angles in the [real videos](testing.md#drill-test-set), so only signs can be compared:

- The two pose models lead to angles that differ by 3.1° / 14° in 13 real videos with one or two people, and by 4.1° / 20°
  in the drawn ones. The network is sure of 83% of the angles in both. So the drawn pictures are not easier than the real
  ones. Two models can still make the same mistake.
- In dark practice videos the two models disagree on left and right in 13% of the pictures. With a closer look it is 6%,
  and 4% when the cut-out comes from a sharper picture.
- In one far away group the closer look made it worse (39% instead of 1%). With a sharper picture it was 5%.

## Limits of this test

- **A little optimistic.** The made-up training movements were changed once after a look at the first results on these
  drills, and the errors of the pose model that the network trained with come from the same kind of drawn pictures. All
  people are one virtual figure in several sizes, builds and clothes.
- **Speed is measured in a test app only,** not inside Drill Encoder with ARCore.
- **Real drill was not tested with known angles.** The two real athletes had no rifle and no uniform. A few still positions of a real
  drill, measured with a goniometer, are the next useful test.
- **Deep positions are still the weakest.** The new transformer knows squats and lunges, but has only 31 to 36% within 10° in a crouched walk or a held squat.

The scripts, the scenes and the two networks are in `Drill-Library/simulation`, next to this repository. Its `README.md`
says how to run them.
