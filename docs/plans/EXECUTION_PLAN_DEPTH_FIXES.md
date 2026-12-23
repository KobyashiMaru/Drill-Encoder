# Depth range and search radius: execution plan v1

> **Status (2026-12-23):** approved by the owner on 2026-12-23 ("Approve the plan"), with OQ-1 (a), 7 px.
> S1 (`114baf7`) and S2 are done and committed, not pushed. The gate passes with 18 unit tests.
> **Open: S3, the checks on a phone (§5).** No phone was connected.
> **Branch:** `IPS_improvement_dev` at `6ba593d`.
> **Fixes:** TD-1 and TD-2 in [tech debt](../tech_debt.md).

## 1. Goal

A depth reading is either right or missing, never a believable wrong number.

Done when:

1. Depth from 1 mm to 65,535 mm is read as it is.
2. The code, its comments and the docs name the same search radius, and a test proves it.
3. The gate passes, and a phone shows about 10 m for a person at 10 m.

## 2. Evidence

### TD-1: the range

`acquireRawDepthImage16Bits` uses all 16 bits for the distance
([ARCore reference](https://developers.google.com/ar/reference/java/com/google/ar/core/Frame), read
2026-12-23). The app keeps the low 13, which was right for the older method. The value wraps at 8,192 mm:

| Real distance | The app reads |
| --- | --- |
| 8.192 m | no measurement |
| 9 m | 0.81 m |
| 10 m | 1.81 m |
| 12 m | 3.81 m |

The harm is not in measuring far people. When a keypoint lands next to the body, it samples the
background. A wall 10 m behind the athlete then reads as 1.8 m, which is a normal drill distance, so
nothing downstream can tell that it is wrong.

The mask is in three places: twice in `DepthSampler.kt` and once in the warmup check in
`MainActivity.kt`. Changing the mask alone is not enough. The median sorts signed 16-bit values, so
anything above 32,767 mm would sort as negative.

### TD-2: the search radius

The code says 15 px but tries 225 pixels, which is a square of 15×15: 7 px on each side, plus one stray
pixel at 8. The author may have meant a width of 15, not a radius.

Failures in the 2026-05-17 captures, one row per run with depth data:

| Capture | Lookups | Median | Spiral | Failed |
| --- | --- | --- | --- | --- |
| 13:21, all | 2,703 | 69% | 9% | 22% |
| 13:21, without the windows where every lookup failed | 2,291 | 81% | 10% | 8% |
| 13:23 | 559 | 97% | 0% | 3% |
| 13:44 | 1,395 | 98% | 1% | 1% |
| 13:46 | 423 | 57% | 42% | 0% |

- The 11 windows where every lookup failed are in the first 16 s. There was no depth at all, so no radius
  would have helped. The 19% in earlier notes mixed these in.
- After startup, 0 to 8% fail. That is the most a wider search could recover.
- A wider search reaches further from the joint. At 2 m, 7 px is about 10 to 12 cm and 15 px about 21 to
  26 cm. This is an estimate for a diagonal field of view of 70 to 82°, not a measurement. 25 cm is about
  the length of a forearm, so the search could return another body part or the background.

### Prototype

Both fixes ran in scratch copies on 2026-12-23. With radius 7 the gate passed with 20 unit tests. With
radius 15 the only failure was the test that describes TD-2, as it should be.

## 3. The change

| Step | Change | Done when |
| --- | --- | --- |
| S1 | One function, `DepthSampler.millimeters(raw)`, replaces the three masks and reads the value as unsigned. The median buffer becomes an `IntArray`. | The TD-1 test becomes "depth uses all 16 bits" (8,191 to 65,535 mm), and a new test covers the sort order |
| S2 | A constant `SPIRAL_RADIUS` sets the size of the search table, so the two cannot differ again. Its value depends on OQ-1. | A test checks every offset from -20 to 20: found inside the radius, not outside |
| S3 | Check on a phone (§5) | The owner confirms, or the plan records it as not checked |

S1 and S2 are one commit each. Each updates [depth](../depth.md) and closes its tech debt entry. No new
dependency, and no push.

## 4. Open question

**OQ-1. Which radius?**

- (a) **7 px, what the app does now.** S2 then corrects only the name, the comments and the docs, and drops
  the one stray pixel. Up to 8% of lookups stay without depth.
- (b) **15 px, what the comments say.** Recovers some of those, with positions up to twice as far from the
  joint, and up to 960 reads per failed lookup instead of 225.

*Recommendation: (a). A missing joint is easier to handle later than a wrong one, and the captures show
little to gain. The radius becomes one constant, so (b) stays a one-line change if phone tests ask for it.*

## 5. Checks on a phone

1. A person at a measured 10 m in ToF mode: the console shows a `z` near 10, not near 1.8. If the phone has
   no depth at that distance, the joint has no value. That is also correct.
2. A person at 2 m: positions as before.
3. The `DEPTH_FUSE` median stays at 0 to 1 ms.

## 6. Blast radius

- **Files:** `DepthSampler.kt`, `MainActivity.kt` (one line of the warmup check), `DepthSamplerTest.kt`,
  docs.
- **Behavior:** depth up to 8.19 m does not change. Beyond that, `z3d` can now be large, and `x3d` and `y3d`
  grow with it. The warmup check now also counts pixels at exact multiples of 8,192 mm, which has no
  practical effect.
- **Contracts:** none change. `get3DJointPosition` still returns `{x, y, z}` in meters or `null`.
- **Undo:** revert the commit. Nothing is stored.

## 7. Not covered

- **Rejecting background hits.** After S1 a joint on a far wall reads 10 m, which is right for that pixel but
  wrong for the joint. Filtering it belongs with TD-3, because both need a way to say "not measured".
- **The missing depth at startup.** `android_app/README.md` lists the Pixel 8 Pro as a phone with a depth
  sensor, but not the Pixel 8 that made the captures. Whether that explains the slow start is not checked.
