# Plans

A plan records what was known and decided on its date. Its file names and paths may be out of date. For
what is true today, read the topic docs.

| Plan | Status |
| --- | --- |
| [Rifle points](EXECUTION_PLAN_RIFLE.md) | **Approved 2026-12-30, in progress** |
| [Pure-Vision mode, v0.3.0](EXECUTION_PLAN_PURE_VISION.md) | Released 2026-12-30 with all three solutions ([pure vision](../pure_vision.md)). **Open: speed and heat on a phone** ([TD-32](../tech_debt.md)) |
| [Trusted joint angles](EXECUTION_PLAN_ANGLES.md) | **Approved 2026-12-28.** S1 is done and reached its marks partly, S0 ([filming sheet](S0_FILMING_SHEET.pdf)) waits until the rifle is trained too. S2 to S4 became the plan above |
| [Body-size check](EXECUTION_PLAN_BODY_SIZE.md) | Done 2026-12-24. Distances checked against the floor, not with a tape. **A close object during a fast turn is open** |
| [Trusted depth](EXECUTION_PLAN_DEPTH_TRUST.md) | Done 2026-12-23. Its open step S5 was done in the plan above |
| [IPS v3: GPU, overlapping frames, four models](EXECUTION_PLAN_IPS_V3.md) | Done 2026-12-23. The goal is reached in ToF mode. Open: a person at a measured 10 m, and the skeleton in the other landscape position |
| [Unit and device tests](EXECUTION_PLAN_TESTS.md) | Done 2026-12-23. **Three checks by eye on a real Pixel 8 are open** |
| [Depth range and search radius](EXECUTION_PLAN_DEPTH_FIXES.md) | Code done 2026-12-23. **Phone checks (§5) open** |
| [Agent harness](EXECUTION_PLAN_HARNESS.md) | Done 2026-12-23, not checked on a phone |
| [Profiling instrumentation](profiling_instrumentation_plan.md) | Done in `d2d43c5`. Its phone checks are not recorded. |
| [IPS optimization v2](IPS_optimization_plan_v2.md) | Replaced by v3. Its phase D (the `%` column, [TD-7](../tech_debt.md)) is not done |
| [IPS optimization v1](IPS_optimization_plan.md) | Replaced by v2 |

## Corrections to the v2 IPS plan

Found on 2026-12-23 with `python3 scripts/profile_summary.py` and by reading the code:

- The "2D mode" capture holds 4 ToF windows and 4 2D windows, so its 8 samples are not 8 samples of 2D.
- Inference went up to 974 ms per window, not 620 ms.
- Phase E expects unused zeros at the end of `spiralOffsets`. There are none, and the size of
  the table now follows from its radius.
