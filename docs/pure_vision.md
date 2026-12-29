# Pure-Vision mode: joint angles from the camera alone

One person, eight angles: left and right elbow, shoulder, hip and knee, where a straight joint has 180°. No ARCore and no depth. The phone can stand on a stand.
The code: `PureVision.kt` (camera to screen), `PoseAngles.kt` (models), `AngleMath.kt` (calculations), `Solution.kt` (the three solutions and what they show).

## From picture to angle

1. **Find the person.** `yolov26n-640` looks at the whole picture, at the start and when the person was lost. The tallest person counts.
2. **Find the joints.** The joint model looks at a cut-out around the joints of the picture before. When fewer than half of the 12 joints of the body are sure (0.3), the person is lost.
3. **Remember.** `JointWindow` keeps the last 27 pictures at 15 per second, which is 1.8 s. Missing pictures are filled with the one before. After a gap of more than 0.5 s it starts again.
4. **Angles.** A small transformer gets 99 values per picture (joints relative to the hips, how sure they are, size, tilt of the phone, distance from the floor) and answers with 8 angles
   and by how many degrees each one may be wrong.
5. **Show or not.** An angle with a higher "may be wrong by" than its limit shows as "–".

The tilt comes from the gravity sensor and the focal length from Android's camera data. The height of the phone is **assumed to be 1.3 m**. If it is 30% wrong, about 1 of 100 angles more is wrong.

## The three solutions

The owner chose them on 2026-12-30. The menu passes the title through `MODEL_TYPE`.

| Title in the menu | Joint model | Angle model | Files |
| --- | --- | --- | --- |
| Large HRNet + Transformer (default) | `hrnetw32.tflite`, 256×192, on the GPU | `trans2.tflite` | 62 MB |
| Small HRNet + Transformer | `lite30c.tflite`, 256×192, on the GPU | `trans2-small.tflite` | 9 MB |
| YOLO Pose + Transformer | `yolov26n-640.tflite`, 640×640, on the GPU | `trans2-yolo.tflite` | 4 MB, YOLO was there before |

- **Each joint model has its own transformer,** trained on its own mistakes. Do not mix them.
- The transformers run on the CPU with 2 threads. They take a few milliseconds.
- How they compare: [model benchmark](model_benchmark.md#results). Only the large HRNet fits, with limits. The other two are wrong too often at bent hips and knees, and the app hides more of these.
- The engine reads the number of joints from the files, so a model with more joints (the rifle, v0.3.1) needs no change here.
- Where the models come from, and their licences: [third-party notices](../THIRD_PARTY.md).

## What the app shows, and how much of it is right

The limits are in `Solution.kt`, separate for each joint, for bent and straight ones, and for the view: "from the side" is when the shoulders and hips look less than half as wide as the trunk is long.
They were chosen so that 80% of the angles shown are within 10°.

Shown / right of those shown, in percent. The first five rows are drawn movements by day that were used neither for training nor for the limits.

| | Large HRNet | Small HRNet | YOLO |
| --- | --- | --- | --- |
| All angles | 33 / 79 | 28 / 75 | 28 / 77 |
| Hips and knees from the side | **50 / 86** | 43 / 80 | 45 / 82 |
| Bent hips and knees (under 140°) from the side | **23 / 72** | 20 / 51 | 14 / 52 |
| Hips and knees from in front or behind | 27 / 74 | 19 / 72 | 24 / 71 |
| Bent hips and knees from in front or behind | 9 / 24 | 7 / 15 | 8 / 10 |
| Known drill, drawn | 50 / 87 | 42 / 85 | 44 / 87 |
| Two real athletes. These pictures also helped to choose the limits, so expect a little less | 44 / 76 | 37 / 77 | 35 / 76 |

**Not good enough:** bent hips and knees from in front or behind, night and thick mist. That is why the mode says "Test version: side view works best".
**Not tested:** real drill with measured angles, a rifle in real pictures, groups, and speed and heat of the app on a phone ([TD-32](tech_debt.md)).

## Limits of this version

- One person. In a group it follows the one that it found first, and may change to another when two cross.
- After the person is lost, one picture is needed to find them again and one to measure.
- The angles need about 2 s of pictures to be at their best. Before, the first picture stands for the ones that are missing.

## Why no depth model

Checked on 2026-12-23 and 24, before the transformer:

- An angle does not need the distance. Moving and scaling the whole body by the same factor changes no angle. Depth differences between the joints that are 2 times too large change it by 9° (median), and by
  more than 27° in the worst 10%.
- `DA3NESTED-GIANT-LARGE-1.1`, a large depth model for tests only (non-commercial license), guessed the focal length up to 1.8 times too long (median 1.24, 74 pictures), and that stretches depth. For 64 limbs that point
  toward the camera, the bone length means a tilt of 59° (median), and its depth gave 28°.
- Of the models that could run in the app, only `DA3METRIC-LARGE` of [Depth Anything 3](https://github.com/ByteDance-Seed/Depth-Anything-3) gives meters (0.35 billion parameters, Apache 2.0). Even the small one takes 0.9 s to
  several seconds per picture on a Pixel 8a ([model card](https://huggingface.co/litert-community/Depth-Anything-3-Small)). [Apple Depth Pro 2](https://huggingface.co/apple/DepthPro2) is for research only.
- The [autofocus laser](depth.md#the-autofocus-laser) gives one distance, up to about 1 m.

## Tests

`angles_golden.csv` and `chain_golden.csv` hold what the Mac gets with the code of the training. `JointWindowNormalTest` compares the 99 values, and `PoseAnglesNormalTest` the angles (to 1°) and
the whole way from a drawn picture to the angles. The files come from `golden_app.py` and `golden_chain.py` in the folder `simulation/s1` of the [drill library](testing.md#drill-test-set). Make them again when a model changes.
