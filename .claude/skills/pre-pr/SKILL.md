---
name: pre-pr
description: Check a finished change in Drill Encoder, on a simulated Pixel 8 too, and report what passed, what failed and what was not checked. Use before pushing a branch, opening a PR, or calling a code change done.
---

# pre-pr

This skill checks and reports. It does not commit, push or open the PR.

1. Run the gate:

   ```bash
   python3 scripts/check.py
   ```

2. Fix what fails. Each failure line says how. If a failure was there before the change, say so instead of
   working around it.
3. Compare the diff with the docs of its topic (the table in `CLAUDE.md`). The gate finds wrong names and
   links, but only a reader can tell that a description is no longer true.
4. Look at what the branch adds since `main`. If a user can see or use it and no entry of `CHECKS` in
   `scripts/device_check.py` covers it, add one. Skip steps 4 and 5 for a change to docs only.
5. Run the app on a simulated Pixel 8. This takes about 3 minutes, so run it in the background:

   ```bash
   python3 scripts/device_check.py
   ```

   Then look at the screenshots in `android_app/build/device-check/simulator/`. A check can pass on a screen
   that looks wrong.
6. If a Pixel 8 is connected (`adb devices`), ask the owner before using it: the check installs the app and
   resets its camera permission. On a yes:

   ```bash
   python3 scripts/device_check.py --phone
   ```

   It runs the same checks plus 3D, and prints where the phone and the simulator differ.
7. Report:
   - each check with its result, and the output of any failure
   - each `NOT RUN` line
   - each warning, such as an old *Current Focus*
8. **End with the real phone.** Unless step 6 ran on this version, tell the owner to connect a Pixel 8 and run
   the command of step 6, and list the checks by eye that the script printed. The change is not fully checked
   until the phone agrees with the simulator. Do not call it done before that.
