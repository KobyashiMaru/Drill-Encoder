# Report: five solutions measured on the phone

Measured on 2026-12-27 and 28, Pixel 8, Android 16. Speed, delay, memory, power, battery and heat of the solutions from the
[first report, section 15](JOINT_ANGLES_2026-12-26.md#15-results-five-solutions-compared). Their angles come from the
[report on conditions and real athletes](CONDITIONS_2026-12-28.md). Together they answer which one the app should use.

This report is a record of its date. What is true today is in [joint angles](../joint_angles.md) and [benchmarks](../benchmarks.md).

**Contents**

1. [Summary](#1-summary)
2. [What was measured](#2-what-was-measured)
3. [Speed and battery temperature](#3-speed-and-battery-temperature)
4. [Power and battery](#4-power-and-battery)
5. [Memory, files and loading](#5-memory-files-and-loading)
6. [Where the time goes](#6-where-the-time-goes)
7. [Holding it at 15 pictures per second](#7-holding-it-at-15-pictures-per-second)
8. [Half an hour](#8-half-an-hour)
9. [Which one for the app?](#9-which-one-for-the-app)
10. [How it was measured](#10-how-it-was-measured)
11. [How far to trust this](#11-how-far-to-trust-this)
12. [How to repeat it](#12-how-to-repeat-it)

## 1. Summary

**Large HRNet + transformer has the best angles, on drawings and on real athletes, and it is fast enough for the phone.** It needs 15 IPS (angles per second) for 10 minutes. It starts at 23 and
stays above 16 for half an hour, even while the phone is also a Wi-Fi hotspot.

| Solution | Within 10°, drawn / real people | IPS, start → after 10 min | Delay | Battery temperature | Whole phone | Memory |
| --- | --- | --- | --- | --- | --- | --- |
| **Large HRNet + transformer** | 65% / 61% | 22.8 → **20.8** | 82 ms | 30.9 → 36.9 °C | 5.5 W | 529 MB |
| Small HRNet + transformer | 60% / 59% | 23.9 → **24.8** | 73 ms | 31.2 → 35.2 °C | 4.4 W | 382 MB |
| Small HRNet on the CPU + transformer | 60% / 59% | 19.8 → **18.9** | 94 ms | 31.3 → 36.6 °C | 5.1 W | 349 MB |
| Large HRNet + JAR | 52% / 52% | 22.8 → **20.9** | 80 ms | 31.2 → 36.9 °C | 5.5 W | 506 MB |
| YOLO + angle network | 57% / 55% | 20.9 → **22.4** | 76 ms | 29.1 → 35.3 °C | 5.0 W | 310 MB |
| YOLO + CNN | 57% / 58% | 21.9 → **21.2** | 91 ms | 31.2 → 36.6 °C | 5.2 W | 293 MB |
| YOLO + floor | 46% / 44% | 23.9 → **20.7** | 98 ms | 31.2 → 37.2 °C | 5.6 W | 356 MB |
| YOLO + sensors | 21% / - | 22.8 → **21.6** | 70 ms | 31.4 → 36.6 °C | 5.0 W | 311 MB |

All eight ran in the same night, started with the phone's skin at 33 °C, while the phone was also a Wi-Fi hotspot. The hotspot makes the phone warmer and a little slower than usual (0.7 IPS for the large HRNet, one run each). Its power is taken out of
"whole phone".

- **All solutions stay above 15 IPS for 10 minutes.** Speed does not decide between them, so the angles do.
- **The small HRNet is the coolest and most economical.** It does not slow down, not even in half an hour, and costs 2 to 5 points of accuracy (59% instead of 61% on real athletes, 60% instead of 65% on drawings).
- **The camera, the screen and the rest of the phone need 40 to 50% of the power**, before any model runs.
- **More speed is not better here.** Held at 15 pictures per second, the large HRNet uses about 1 W less, and its angles were tested at exactly that rate.
- **Heat becomes the limit after 20 to 30 minutes**, at least with cable and hotspot. The large HRNet reaches Android's level "severe" after 22 minutes, held at 15 pictures after 30. The small one never did.
- **Recommended:** large HRNet + transformer, held at 15 pictures per second. The small HRNet is the replacement for sessions over half an hour, or when the phone gets too hot in the sun.

**What "within 10°" means here:** the first number is from drawn people indoors, in daylight, rain and light mist, with the phone at 0.4 to 1.3 m. The second is from two real athletes in daylight. At night, in thick mist and from steep
above, all solutions are worse ([report](CONDITIONS_2026-12-28.md#3-results-all-drawn-conditions)). No real drill with a rifle was measured. The first version of this report showed 70% for the large HRNet. That was the lit hall only.

These speeds are from a test app without ARCore. Inside Drill Encoder they will be lower, see [section 11](#11-how-far-to-trust-this).

## 2. What was measured

| Solution | Finds the joints | Turns them into angles |
| --- | --- | --- |
| Large HRNet + transformer | HRNet-W32 on a cut-out of the person, on the graphics chip | Transformer over 27 pictures, on the processor |
| Small HRNet + transformer | Lite-HRNet-30, the same way | The same |
| Small HRNet on the CPU + transformer | Lite-HRNet-30 on one processor core | The same |
| Large HRNet + JAR | HRNet-W32 | Joint-angle refinement of the [paper](https://arxiv.org/abs/2507.11075), 31 pictures |
| YOLO + angle network | `yolov26n-640` on a cut-out, on the graphics chip | Small fully connected network, one picture |
| YOLO + CNN | the same | Convolution network over 27 pictures |
| YOLO + floor | the same | A jointed body that stands on the floor, fitted by calculation |
| YOLO + sensors | the same | Autofocus laser and phase detection from the camera's raw picture |

Each ran the whole way in a test app: camera picture, cut-out, pose model, angles. All models give the same results on the graphics chip as on the processor.

Words used here: **IPS** is how many pictures per second get their angles. The camera gives at most 30. **Delay** is the time from the picture to its angles.

## 3. Speed and battery temperature

![Angles per second and battery temperature over 10 minutes, one pair of plots for each solution](img/speed_and_heat.png)

Blue is the speed, orange the battery temperature, and grey the other solutions for comparison.

| Solution | First 30 s | After 5 min | After 10 min | Lowest 30 s | Pictures in all | Delay, typical / slowest 5% | Longest gap |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Large HRNet + transformer | 22.8 | 22.9 | **20.8** | 19.3 | 13,402 | 82 / 110 ms | 159 ms |
| Small HRNet + transformer | 23.9 | 24.7 | **24.8** | 22.7 | 14,728 | 73 / 98 ms | 183 ms |
| Small HRNet on the CPU + transformer | 19.8 | 19.9 | **18.9** | 16.8 | 11,713 | 94 / 144 ms | 249 ms |
| Large HRNet + JAR | 22.8 | 22.9 | **20.9** | 20.7 | 13,513 | 80 / 106 ms | 184 ms |
| YOLO + angle network | 20.9 | 22.8 | **22.4** | 20.7 | 13,243 | 76 / 98 ms | 106 ms |
| YOLO + CNN | 21.9 | 21.9 | **21.2** | 20.8 | 13,129 | 91 / 111 ms | 94 ms |
| YOLO + floor | 23.9 | 22.8 | **20.7** | 20.4 | 13,323 | 98 / 131 ms | 94 ms |
| YOLO + sensors | 22.8 | 23.8 | **21.6** | 21.3 | 13,844 | 70 / 89 ms | 72 ms |

Average IPS in each minute:

| Solution | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9 | 10 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Large HRNet + transformer | 23 | 23 | 23 | 23 | 23 | 22 | 21 | 21 | 22 | 21 |
| Small HRNet + transformer | 25 | 25 | 25 | 24 | 25 | 25 | 25 | 24 | 24 | 25 |
| Small HRNet on the CPU + transformer | 20 | 18 | 19 | 20 | 20 | 20 | 20 | 20 | 20 | 19 |
| Large HRNet + JAR | 23 | 23 | 24 | 23 | 23 | 22 | 22 | 22 | 22 | 21 |
| YOLO + angle network | 21 | 21 | 22 | 22 | 23 | 22 | 23 | 22 | 22 | 22 |
| YOLO + CNN | 22 | 22 | 22 | 23 | 22 | 22 | 22 | 22 | 21 | 21 |
| YOLO + floor | 24 | 23 | 23 | 23 | 23 | 22 | 22 | 21 | 21 | 21 |
| YOLO + sensors | 23 | 24 | 24 | 24 | 24 | 23 | 22 | 22 | 22 | 22 |

Heat:

| Solution | Battery, start to end | Rise | Skin, start to highest | Thermal status | Battery was charging |
| --- | --- | --- | --- | --- | --- |
| Large HRNet + transformer | 30.9 to 36.9 °C | 6.0 °C | 33 to 44 °C | 2 | no |
| Small HRNet + transformer | 31.2 to 35.2 °C | 4.0 °C | 33 to 41 °C | 1 | no |
| Small HRNet on the CPU + transformer | 31.3 to 36.6 °C | 5.3 °C | 33 to 43 °C | 1 | no |
| Large HRNet + JAR | 31.2 to 36.9 °C | 5.6 °C | 33 to 44 °C | 2 | yes |
| YOLO + angle network | 29.1 to 35.3 °C | 6.2 °C | 32 to 42 °C | 1 | no |
| YOLO + CNN | 31.2 to 36.6 °C | 5.4 °C | 33 to 43 °C | 2 | no |
| YOLO + floor | 31.2 to 37.2 °C | 6.0 °C | 33 to 43 °C | 2 | no |
| YOLO + sensors | 31.4 to 36.6 °C | 5.2 °C | 33 to 43 °C | 2 | no |

"Thermal status" is Android's own scale: 1 is light, 2 is moderate, and from 3 (severe) on apps have to do less.

What this shows:

- **The phone slows down when its skin reaches about 42 °C**, after 5 to 7 minutes. Then the graphics chip and the processor get lower clocks.
- **The battery warms by 5 to 6 °C in 10 minutes**, with the small HRNet by 4 °C.
- **YOLO + angle network looks a little better than it is.** It was the first run of the night, and its battery started 2 °C cooler.
- **The small HRNet hardly loads the graphics chip**, which stays at about 470 MHz instead of 720 to 810 MHz. That is why it has room left when the phone gets warm.
- **On the processor, the small HRNet is slower and less steady** than on the graphics chip. There is no reason to use it that way.
- **No solution had long gaps.** The longest wait between two results was 0.25 s.

## 4. Power and battery

![Average power of the chip over 10 minutes, split by part](img/power.png)

| Solution | Chip | Whole phone | Battery used in one hour | Hours on a full battery | Energy per picture |
| --- | --- | --- | --- | --- | --- |
| Large HRNet + transformer | 3.7 W | 5.5 W | 41% | 2.4 | 167 mJ |
| Small HRNet + transformer | 3.0 W | 4.4 W | 33% | 3.0 | 122 mJ |
| Small HRNet on the CPU + transformer | 3.5 W | 5.1 W | 38% | 2.6 | 178 mJ |
| Large HRNet + JAR | 3.7 W | 5.5 W | 41% | 2.4 | 164 mJ |
| YOLO + angle network | 3.4 W | 5.0 W | 38% | 2.6 | 155 mJ |
| YOLO + CNN | 3.6 W | 5.2 W | 39% | 2.5 | 163 mJ |
| YOLO + floor | 3.8 W | 5.6 W | 42% | 2.4 | 172 mJ |
| YOLO + sensors | 3.4 W | 5.0 W | 38% | 2.6 | 148 mJ |
| YOLO + angle network, at most 15 pictures/s | 2.8 W | 4.0 W | 30% | 3.3 | 186 mJ |
| Large HRNet + transformer, at most 15 pictures/s | 3.1 W | 4.5 W | 34% | 2.9 | 208 mJ |
| Camera only | 1.6 W | 2.2 W | 17% | 6.0 | - |

- **The large HRNet needs the graphics chip most** (1.2 W of its 3.7 W). For the small one it is 0.4 W.
- **The camera alone, without any model, already uses 2.2 W.** The solutions lie between 4.4 and 5.6 W, so the choice changes the battery life by about half an hour.
- **A hotspot costs another 1.2 to 1.4 W** of chip power. It was on during these runs and is taken out here: mobile radio and Wi-Fi have power meters of their own. With it taken out, both nights agree to 0.05 W for the two HRNets.
- The screen was a little brighter in this round (0.2 W more than in the rounds before). "YOLO + sensors" shows no camera picture, so its screen needs less.
- The hours are for this phone. Its battery has been charged 1,310 times and holds 86% of what a new one does.

## 5. Memory, files and loading

| Solution | Memory, highest | of it graphics | Processor use |
| --- | --- | --- | --- |
| Large HRNet + transformer | 529 MB | 226 MB | 97% |
| Small HRNet + transformer | 382 MB | 168 MB | 142% |
| Small HRNet on the CPU + transformer | 349 MB | 143 MB | 155% |
| Large HRNet + JAR | 506 MB | 226 MB | 90% |
| YOLO + angle network | 310 MB | 143 MB | 101% |
| YOLO + CNN | 293 MB | 143 MB | 129% |
| YOLO + floor | 356 MB | 142 MB | 146% |
| YOLO + sensors | 311 MB | 143 MB | 115% |
| YOLO + angle network, at most 15 pictures/s | 326 MB | 142 MB | 89% |
| Large HRNet + transformer, at most 15 pictures/s | 514 MB | 226 MB | 70% |
| Camera only | 125 MB | 62 MB | 29% |

100% processor use is one core working all the time. The phone has 9 cores.

| Solution | Model files | Loading the pose model: first time / later |
| --- | --- | --- |
| Large HRNet + transformer | 68 MB | 4.7 s / 0.6 to 1.1 s |
| Small HRNet + transformer | 15 MB | 3.3 s / 0.6 s |
| Large HRNet + JAR | 65 MB | 4.7 s / 0.6 to 1.1 s |
| YOLO + angle network | 19 MB | 7.0 s / 0.1 to 0.7 s |
| YOLO + CNN | 15 MB | 7.0 s / 0.1 to 0.7 s |
| YOLO + floor, YOLO + sensors | 6 MB | 7.0 s / 0.1 to 0.7 s |

The first start after an installation is slow because the phone prepares the model for its graphics chip. The HRNet solutions also load YOLO, to find the person at the start.
Memory is no problem for a phone with 8 GB, but the large HRNet makes the app about 60 MB bigger.

## 6. Where the time goes

| Solution | Prepare the picture | Pose model | Angles |
| --- | --- | --- | --- |
| Large HRNet + transformer | 6 ms | 43 ms | 14 ms |
| Small HRNet + transformer | 5 ms | 40 ms | 13 ms |
| Small HRNet on the CPU + transformer | 7 ms | 49 ms | 13 ms |
| Large HRNet + JAR | 6 ms | 43 ms | 12 ms |
| YOLO + angle network | 13 ms | 43 ms | 6 ms |
| YOLO + CNN | 12 ms | 45 ms | 20 ms |
| YOLO + floor | 12 ms | 44 ms | 25 ms |
| YOLO + sensors | 15 ms | 42 ms | under 1 ms |

The steps run at the same time, each on its own picture, so the slowest one sets the speed. That is always the pose model.

Each model alone, without camera, median of one run on a cool phone:

| Model | Graphics chip | One processor core | Four cores |
| --- | --- | --- | --- |
| Large HRNet (HRNet-W32) | **43 ms** | 474 ms | 1,098 ms |
| Small HRNet (Lite-HRNet-30) | **37 ms** | 34 ms | 133 ms |
| `yolov26n-640` | **41 ms** | 198 ms | 427 ms |
| Transformer | 6.2 ms | **2.9 ms** | 3.0 ms |
| Convolution network | 12.8 ms | **5.0 ms** | 5.2 ms |
| Network for one picture | 8.9 ms | **1.0 ms** | 1.0 ms |
| JAR | 60.4 ms | **2.1 ms** | 2.2 ms |

- **The large HRNet takes no longer than YOLO on the graphics chip**, although it calculates more. The chip is not used fully by the small models.
- **More processor cores made every pose model slower**, so one core is the right setting.
- **The angle models belong on the processor.** They are small, and the way to the graphics chip and back takes longer than the calculation.

## 7. Holding it at 15 pictures per second

| Solution | Pictures per second | IPS after 10 min | Whole phone | Skin, highest | Delay |
| --- | --- | --- | --- | --- | --- |
| Large HRNet + transformer | As many as it can | 20.8 | 5.5 W | 44 °C | 82 ms |
| Large HRNet + transformer | At most 15 | 14.9 | 4.5 W | 42 °C | 68 ms |
| YOLO + angle network | As many as it can | 22.4 | 5.0 W | 42 °C | 76 ms |
| YOLO + angle network | At most 15 | 14.9 | 4.0 W | 39 °C | 77 ms |

- It saves about 1 W for both, and the speed is steady. The YOLO row at most 15 is from the first round, without the hotspot.
- **It costs no accuracy.** The angles were tested with 15 pictures per second, and the transformer learned movements at that rate. At 23 pictures per second its 27
  pictures cover 1.2 s instead of 1.8 s, which nobody has tested.
- For a video on the screen, 15 per second looks less smooth than 23. The preview itself does not depend on it.

## 8. Half an hour

![Angles per second and battery temperature over 30 minutes](img/half_hour.png)

| Solution | IPS, first 30 s | After 10 min | After 20 min | After 30 min | Lowest 30 s | Battery | Skin, highest | "Severe" heat | Whole phone |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Large HRNet + transformer | 22.8 | 20.9 | 18.2 | **19.1** | 16.4 | 30.9 to 39.9 °C | 45.2 °C | after 22 min | 5.0 W |
| Large HRNet + transformer, at most 15 pictures/s | 14.8 | 14.8 | 14.9 | **14.8** | 14.7 | 31.5 to 39.9 °C | 45.5 °C | after 30 min | 4.6 W |
| Small HRNet + transformer | 23.9 | 24.6 | 24.5 | **24.0** | 21.7 | 31.2 to 38.4 °C | 44.5 °C | never | 4.5 W |

"Severe" is level 3 of Android's thermal status. From there on apps have to do less.

- **The large HRNet settles at about 19 IPS.** After 20 minutes neither the speed nor the battery temperature changes much any more.
- **Holding it at 15 pictures per second delays the heat, but does not stop it.** The speed stays the same for the whole half hour. The phone gets as warm as at full speed, only later.
- **The small HRNet keeps 24 IPS** and the battery stays 1.5 °C cooler.
- These are hard conditions: a cable, a hotspot, and no break. A normal session without a hotspot should stay cooler. That was not measured.

## 9. Which one for the app?

![Share of angles within 10 degrees against angles per second after 10 minutes](img/accuracy_and_speed.png)

| | Within 10°, drawn | Within 10°, real athletes | Shown at 80% good, drawn | IPS after 10 min | Verdict |
| --- | --- | --- | --- | --- | --- |
| **Large HRNet + transformer** | 65% | 61% | 58% | 20.8 | **Recommended** |
| Small HRNet + transformer | 60% | 59% | 44% | 24.8 | Replacement when heat or battery matter more |
| Small HRNet on the CPU + transformer | 60% | 59% | 44% | 18.9 | No: slower than on the graphics chip, same angles |
| Large HRNet + JAR | 52% | 52% | - | 20.9 | No: angles below 60% |
| YOLO + angle network | 57% | 55% | 46% | 22.4 | Works, but both HRNets are better |
| YOLO + CNN | 57% | 58% | 40% | 21.2 | The same |
| YOLO + floor | 46% | 44% | - | 20.7 | No: angles below 60% |
| YOLO + sensors | 21% | - | - | 21.6 | No: the sensors do not reach |

"Shown at 80% good" is the share of the angles that the app can show in daylight and indoors so that 80% of them are right, which is the [bar of the project](../../ROADMAP.md#goal-and-quality-bar). On the real
athletes, the same limits show 49% (large HRNet), 37% (small HRNet) and 28% (angle network), and 72% of these are right.

The [angle plan](../plans/EXECUTION_PLAN_ANGLES.md) had set the rule before the measurement: take the large HRNet if it keeps 15 IPS for 10 minutes. It does.
After half an hour it still does.

**Not solved by this choice:** bent hips and knees stay below 60% with every solution, and each further person needs another run of the pose model. At 43 ms each, two people
would get about 11 IPS each.

## 10. How it was measured

- **A test app of its own.** Drill Encoder was not changed. Each solution ran for 10 minutes in a freshly started app, with the camera at 30 pictures per second and the same screen brightness.
- **The phone lay still, with the cable in.** What that changes is in section 11.
- **The scene had no person.** A test picture of a person went through the models instead, so each picture had the full work. The laser had nothing in its range.
- **Start:** the tables use the third round, in which all solutions ran from the same start: skin back at 33 °C and battery at about 31 °C before each run. The battery held its charge. In the first round
  only the battery temperature was the same: some runs started with a skin of 38 °C and some while charging. Only "Camera only" and "YOLO + angle network, at most 15 pictures/s" come from there.
- **Half-hour runs count twice:** as a whole in section 8, and with their first 10 minutes in the other sections.
- **Hotspot:** in the third round, the phone shared its internet by Wi-Fi all the time. This was noticed only afterwards, in the power meters. It is the same for all solutions of that round.
- **Once a second** the app wrote IPS, delays, memory and temperature. A script on the phone wrote the clocks, the skin temperature and the current.
- **Power of the chip:** the Pixel has power meters for 24 parts, read through Android's Perfetto.
- **Power of the whole phone:** worked out from the chip (1.54 times its power, minus 0.23 W, without mobile radio and Wi-Fi above their usual 0.1 W). The phone does not report the current from the cable when its battery is
  full. This was checked while the phone ran on its battery for 49 minutes: the calculation was 0.2 W too low on average.

**The three rounds side by side:**

| Solution | Round | Start: skin, charging | IPS, start → after 10 min | Lowest 30 s | Chip |
| --- | --- | --- | --- | --- | --- |
| Large HRNet + transformer | 1 | 32 °C, yes | 23.4 → 17.9 | 16.8 | 3.6 W |
| Large HRNet + transformer | 2 | 33 °C, no | 23.4 → 21.5 | 19.6 | 3.7 W |
| Large HRNet + transformer | 3, with hotspot | 33 °C, no | 22.8 → 20.8 | 19.3 | 3.7 W |
| Small HRNet + transformer | 1 | 38 °C, no | 23.8 → 24.8 | 22.1 | 3.2 W |
| Small HRNet + transformer | 2 | 32 °C, no | 21.9 → 24.8 | 21.0 | 3.0 W |
| Small HRNet + transformer | 3, with hotspot | 33 °C, no | 23.9 → 24.8 | 22.7 | 3.0 W |
| Small HRNet on the CPU + transformer | 1 | 32 °C, yes | 22.6 → 18.9 | 16.0 | 3.5 W |
| Small HRNet on the CPU + transformer | 3, with hotspot | 33 °C, no | 19.8 → 18.9 | 16.8 | 3.5 W |
| Large HRNet + JAR | 1 | 38 °C, no | 23.5 → 20.8 | 20.7 | 3.7 W |
| Large HRNet + JAR | 3, with hotspot | 33 °C, yes | 22.8 → 20.9 | 20.7 | 3.7 W |
| YOLO + angle network | 1 | 38 °C, no | 21.7 → 20.5 | 20.3 | 3.4 W |
| YOLO + angle network | 3, with hotspot | 32 °C, no | 20.9 → 22.4 | 20.7 | 3.4 W |
| YOLO + CNN | 1 | 38 °C, no | 22.7 → 20.7 | 20.4 | 3.6 W |
| YOLO + CNN | 3, with hotspot | 33 °C, no | 21.9 → 20.9 | 20.8 | 3.6 W |
| YOLO + floor | 1 | 38 °C, yes | 22.8 → 19.8 | 19.8 | 3.6 W |
| YOLO + floor | 3, with hotspot | 33 °C, no | 23.9 → 20.7 | 20.4 | 3.8 W |
| YOLO + floor | 3, with hotspot | 33 °C, no | 23.9 → 20.5 | 19.8 | 3.9 W |
| YOLO + sensors | 1 | 32 °C, yes | 22.8 → 21.6 | 21.3 | 3.6 W |
| YOLO + sensors | 3, with hotspot | 33 °C, no | 22.8 → 21.6 | 21.3 | 3.4 W |
| YOLO + sensors | 3, with hotspot | 33 °C, no | 23.8 → 19.3 | 18.7 | 3.5 W |

## 11. How far to trust this

| Statement | Trust | Why |
| --- | --- | --- |
| All solutions keep 15 IPS for 10 minutes in the test app | High | All 20 runs of three rounds, also with a warm start or a hotspot |
| The large HRNet keeps 15 IPS for half an hour | Medium to high | One run at full speed and one at 15, in hard conditions |
| The small HRNet is the coolest and most economical | High | All rounds, and the power meters agree |
| The exact IPS after 10 minutes | Medium | The large HRNet ended at 17.9, 20.8 and 21.5, depending on the start and the hotspot |
| Order of the YOLO solutions among each other | Low | They differ by less than two runs of the same solution |
| Power of the chip | High | Meters in the phone |
| Power of the whole phone | Medium to high | Calculated, checked against the battery: 0.2 W on average, 0.4 W with the hotspot |
| The angles (65%, 61% and so on) | Medium to high in daylight | Drawings and two real athletes agree to 5 points for these solutions. See [how far to trust it](CONDITIONS_2026-12-28.md#9-how-far-to-trust-this) |

- **Drill Encoder also runs ARCore**, and that is not in these numbers. In the app today, `yolov11n-640` starts at 25 IPS and gives 17 after 10 minutes, from a warmer start
  ([benchmarks](../benchmarks.md)). So the large HRNet has to be measured again inside the app before it counts.
- **Without a cable the phone may stay cooler.** YOLO + angle network ran once on the battery: from about the same start, the skin was at 36 °C after 5 minutes, against 41 °C with
  the cable while charging. Whether a cable without charging also adds heat is not known. That run has no IPS, because its file was lost.
- **No angle network sees the picture.** The network, the CNN and the transformer get only the joints. What the picture shows about depth, such as which limb is in front, is lost. Two
  kinds of models that see the picture were tested, and [their angles were not better](CONDITIONS_2026-12-28.md#6-are-models-that-see-the-picture-better). Their speed on the phone was not measured.
- **Sun and heat outside were not tested.** The room was cool. The hotspot shows what some extra heat does, but the sun can add more.
- **One phone.** Others have other graphics chips.

## 12. How to repeat it

The test app, the scripts and all raw data are in `Drill-Library/phone_test`, next to this repository. Its `README.md` has the commands. `idle.sh` runs a list of solutions by itself whenever the phone is plugged
in, full and not in use. `analyze.py`, `tables.py` and `figs.py` make the tables and figures of this report.
