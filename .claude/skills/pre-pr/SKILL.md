---
name: pre-pr
description: Check a finished change in Drill Encoder and report what passed, what failed and what was not checked. Use before pushing a branch, opening a PR, or calling a code change done.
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
4. Report:
   - each check with its result, and the output of any failure
   - each `NOT RUN` line. For a change to camera, depth, overlay or speed, list the phone checks from
     `docs/testing.md` that someone still has to do
   - each warning, such as an old *Current Focus*
