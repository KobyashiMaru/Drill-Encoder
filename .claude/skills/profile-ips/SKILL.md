---
name: profile-ips
description: Measure the speed (IPS, stage timings) of Drill Encoder on a connected Android phone, or analyze an existing logcat capture, and record the result. Use for performance questions, before and after an optimization, or when given a PipelineProfiler log.
---

# profile-ips

The goal is a row in `docs/benchmarks.md` that a later run can be compared with. Conditions and scenarios:
`docs/profiling.md`.

**With an existing capture:** go to step 3.

1. Check for a phone with `adb devices` (`adb` is in the SDK's `platform-tools/`). Without one, stop and say
   so. An emulator or an estimate does not replace the measurement.
2. Install the debug build, start the capture, then ask the owner to open the app and run the scenario. The
   capture has to start first, because the model and its hardware are logged only once. A comparison takes one
   30 s run per variant, each from the same battery and skin temperature (`docs/profiling.md`), so about 5
   minutes per run. Tell the owner the total time before you start.

   ```bash
   adb logcat -c && adb logcat -s PipelineProfiler:D YoloDetector:D DrillEncoder:W > capture.log
   ```

3. Summarize:

   ```bash
   python3 scripts/profile_summary.py capture.log
   ```

4. Add a row to `docs/benchmarks.md`. Write "not recorded" for a condition that you do not know.
5. Report the numbers with their conditions. If two runs started at different temperatures, or a run has only
   a few windows, say that they cannot be compared.
