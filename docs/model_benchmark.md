# Model benchmark

Every new or updated model goes through the same tests before anyone proposes it for the app. One command, the same pictures, the same marks:

```bash
python3 scripts/model_bench.py NAME
```

## Steps

1. **Files.** Put the phone files (`.tflite`) in `phone_test/models` of the drill library, the folder `Drill-Library` next to this repo (or `DRILL_LIBRARY`).
2. **Card.** Write `benchmark/cards/NAME.json` with `about`, `joints`, `angles` and `licence`. Copy an existing one.
3. **First look, about a minute:** `python3 scripts/model_bench.py NAME --quick`. A sixth of the clips, not saved. Ranges are wide, so it only finds clear failures.
4. **Accuracy:** `python3 scripts/model_bench.py NAME`. 3 minutes for a small joint model, 6 to 8 for a large one, a few seconds when only the angle model is new. A run that was stopped goes on where it was.
   Only one runs at a time.
5. **Phone, about an hour:** `python3 scripts/model_bench.py NAME --phone` checks the model for a minute, then starts 10 minutes on battery, with the reference in the same round. Several names share one round, so that the phone
   is unplugged only once.
   Afterwards `--collect` reads the results. `--collect b1` reads the recorded round `b1` from the library instead.
6. **Verdict.** The command writes `benchmark/results/NAME.json` and the table below. Commit the card and the result with the change that they belong to.

The [gate](testing.md) fails when the app holds a model file that has no accuracy and phone numbers here. `benchmark/before.json` lists the four
YOLO files that were there earlier.

**Why it runs the phone files:** converting a network can change it, and only the converted file reaches the user. YOLO finds the person at the start
or when lost, the joint model looks at a cut-out around the joints of the picture before, and the angle model reads the last pictures.

| Part | Reads | Writes |
| --- | --- | --- |
| `joints` | One picture `(1, height, width, 3)`, RGB from 0 to 1 | 17 maps `(1, 17, h, w)`, or YOLO poses `(1, 56, n)` |
| `angles` | `(1, up to 27 pictures, 68 or 99 values)` | 16 values: 8 angles, then how sure each one is, in degrees |

A model of another form, such as one that gives 3D joints directly, stops with a message. It needs an addition to the script first.

## Test sets

| Set | What | Used for |
| --- | --- | --- |
| `W01` | Drawn drill, by day | Choosing which angles are sure enough to be shown. Never for a result |
| `N0` | 18 other drawn movements, 5 directions, 12 kinds of light and weather, 3 phone heights | Results |
| `W02` | Drawn drill, by day | Results |
| `Wasp` | Two real athletes (ASPset-510) | Results. The limits come from the other athlete and `W01` |

**Never train on these sets.** The script stops when a set has changed.

## Marks

"Right" means within 10° of the truth. A joint that is not found counts as wrong.

| What | Good | Acceptable |
| --- | --- | --- |
| Hips and knees from the side or at 45°: right, of those shown | 80% | 60% |
| The same: how many are shown | 50% | 30% |
| Bent hips and knees (under 140°), same view: right, of those shown | 60% | 50% |
| Real athletes, all angles: right, of those shown | 80% | 60% |
| Slowest 30 s in 10 minutes on a Pixel 8 | 14.5 IPS | 12 IPS |
| Heat warning of Android | below 3 | - |
| Pose model on the graphics chip, with the same joints as on the processor | within 1% of the picture | - |

80%, 60%, "half are shown" and 14.5 IPS come from the [angle plan](plans/EXECUTION_PLAN_ANGLES.md). **The other acceptable values (30%, 50%, 12 IPS), the heat limit and the 1% are proposals.**

- **FITS:** all good. **FITS, WITH LIMITS:** all at least acceptable. **DOES NOT FIT:** one is below. **NOT COMPLETE:** something was not measured.
- **Better than the reference** counts only when the whole 90% range of the difference is on one side.
- **"But 80% is within the range"** means that the mark lies inside the 90% range. Another set of clips could turn it around.
- A verdict is advice. A new model in the app still needs a plan and the owner's go.
- **Retired** models stay in the table for comparison. The line `retired` in the card says why. The gate does not let them into the app.
- When a set, a measure or a mark changes, raise `VERSION` in the script and run the reference again.

## Results

The share of all angles within 10°, for real athletes, for hips and knees and for bent ones in new movements by day. Then what the app would show from the side or at 45°.
**Compare the phone columns only within one kind of power:** the runs on the cable had a hotspot too. "Files" leaves out the YOLO that finds the person, 6 MB, which the app already has.

<!-- table: written by scripts/model_bench.py -->

| Model | Real athletes | Hips, knees | Bent | From the side: shown / right | Slowest 30 s, IPS | Power | Files | Verdict | Against the reference |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| **large-hrnet-transformer-2** | 63% | 63% | 50% | 51% / 84% | 22.5 (battery) | 5.7 W | 62 MB | FITS, WITH LIMITS | reference |
| small-hrnet-transformer-2 | 62% | 58% | 42% | 40% / 80% | - | - | 9 MB | DOES NOT FIT | worse |
| yolo-transformer-2 | 60% | 58% | 42% | 46% / 81% | - | - | 11 MB | DOES NOT FIT | worse |
| yolo-cnn | 58% | 48% | 25% | 40% / 80% | 20.8 (cable) | 5.2 W | 15 MB | DOES NOT FIT | worse |
| large-hrnet-transformer-1 | 61% | 53% | 34% | 46% / 80% | 21.6 (battery) | 5.5 W | 62 MB | retired | worse |
| small-hrnet-transformer-1 | 59% | 49% | 27% | 42% / 76% | 22.7 (cable) | 4.4 W | 9 MB | retired | worse |

<!-- end -->

**What they say (2026-12-28):**

- **Only the large HRNet with the new transformer fits, with limits.** What keeps it from a plain "fits": 74.5% instead of 80% of the angles shown on real athletes are right, and the licence of
  the joint model is unclear. Two marks are reached only narrowly: how many hips and knees are shown, and bent ones.
- **The old transformer is out.** Behind each joint model the new one is better: bent hips and knees go from 34 to 50% with the large HRNet, and from 27 to 42% with the small one.
- **Each joint model has its own transformer,** trained on its own mistakes. For YOLO that matters: with the transformer of the large HRNet it finds 51% of the hips and knees and 30% of the bent ones,
  with its own 58% and 42%. For the small HRNet it changes little (57 and 44%, then 58 and 42%).
- **The small HRNet and YOLO are now about equal, and both fail at bent joints:** 34% and 43% of the bent ones that they show are right. Directly compared, the small HRNet is better in bad light
  (+4.4 points), from above (+3.1) and on real athletes (+1.6), YOLO in known drill by day (+2.0). In the dark, YOLO gets at most 14% of the bent hips and knees.
- **YOLO + CNN is worse than all of them.**

## Checked on 2026-12-28

- An untrained network is rejected. A model of the wrong form, a changed test set and a second run at the same time stop with a reason.
- The phone part ran from start to end on a Pixel 8, with the large HRNet and the new transformer: 23.2 IPS on average, against 23.4 in the run that was started by hand.
  A run with the reference in the same round has not been needed yet.
- `BENCH_DEVICE=emulator-5584` tries the phone part on a simulator. Nothing is saved then.

The benchmark gives the same numbers as the [S1 report](reports/RETRAIN_2026-12-28.md), to 0.1 points, for both transformers of the large HRNet: 9 kinds of angles and views each.

## Not covered

Real drill with measured angles (step S0), groups, and speed next to ARCore (step S2). The shares shown differ a little from the
[S1 report](reports/RETRAIN_2026-12-28.md), because its limits also use the direction that the network works out.
