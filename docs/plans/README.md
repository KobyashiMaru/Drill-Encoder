# Plans

A plan records what was known and decided on its date. Its file names and paths may be out of date. For
what is true today, read the topic docs.

| Plan | Status |
| --- | --- |
| [IPS optimization v2](IPS_optimization_plan_v2.md) | **Active, not started.** Waits for the owner's go on phase A. Results go to [benchmarks](../benchmarks.md), not to the `exec_docs` file that it names. |
| [Unit and device tests](EXECUTION_PLAN_TESTS.md) | **Active**, approved 2026-12-23. The parts without a build change are done. |
| [Depth range and search radius](EXECUTION_PLAN_DEPTH_FIXES.md) | Code done 2026-12-23. **Phone checks (§5) open** |
| [Agent harness](EXECUTION_PLAN_HARNESS.md) | Done 2026-12-23, not checked on a phone |
| [Profiling instrumentation](profiling_instrumentation_plan.md) | Done in `d2d43c5`. Its phone checks are not recorded. |
| [IPS optimization v1](IPS_optimization_plan.md) | Replaced by v2 |

## Corrections to the v2 IPS plan

Found on 2026-12-23 with `python3 scripts/profile_summary.py` and by reading the code:

- The "2D mode" capture holds 4 ToF windows and 4 2D windows, so its 8 samples are not 8 samples of 2D.
- Inference went up to 974 ms per window, not 620 ms.
- Phase E expects unused zeros at the end of `spiralOffsets`. There are none, and the size of
  the table now follows from its radius.
