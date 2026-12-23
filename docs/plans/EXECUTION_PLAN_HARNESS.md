# Agent harness for Drill Encoder: execution plan v1

> **Status (2026-12-23):** approved by the owner on 2026-12-23 ("Approve the plan"), with the recommended
> answers: OQ-1 (a), OQ-2 (b), OQ-3 (a), OQ-4 (b). **Done the same day**, S0 to S6, not pushed.
>
> **Result:** the gate passes with 18 unit tests. In scratch copies it caught one planted error of each kind:
> 13 for docs and contracts, and a compile error, a lint error and a wrong NMS threshold for Gradle.
>
> **Differences from the plan:** lint found no errors, so there is no lint baseline file. The gate also uses
> Gradle's build and configuration caches. Writing the docs turned up more gaps than §2 lists, such as the
> 8.19 m depth limit and the missing `onDestroy`. They are in [tech debt](../tech_debt.md).
> **Branch:** `IPS_improvement_dev` at `91561d0`, with uncommitted profiling work (see S0).
> **Sources:** [OpenAI, Harness engineering](https://openai.com/zh-Hant/index/harness-engineering/),
> [Unhobbling agent harnesses](https://claude.dev/blog/unhobbling-agent-harnesses/), and the
> `company_site` harness in `ipdb-pipelines`.

## 1. Goal

An agent that opens this repo cold can find the right facts, change the app, and prove the change
works, without reading everything and without trusting stale docs.

The harness is finished when:

1. `CLAUDE.md` is a map of 80 lines or fewer, and every doc is reachable from it.
2. One command, `python3 scripts/check.py`, builds the app and checks the docs and contracts. It says
   what it did **not** check.
3. The doc errors in §2 are fixed, and the check fails if the mechanical ones come back.
4. App behavior is unchanged.

## 2. What the repo looks like today

Checked on 2026-12-23 against the working tree.

| # | Finding | Effect on an agent |
| --- | --- | --- |
| F1 | 1,026 of 1,063 tracked files are `build/`, `.gradle/` or `.idea/` output (248 of 265 MB). `.gitignore` already lists them, but they were committed first. | Each build dirties `git status` (146 entries now), which hides real changes. |
| F2 | `java` is not on the shell `PATH`. The `./gradlew` commands in `CLAUDE.md` fail as written. They work with Android Studio's bundled JDK. | The first build attempt fails. |
| F3 | `assembleDebug` passes in about 15 s offline. There are no unit tests, so `test` passes without testing anything. Lint has not run: its Gradle artifact is not downloaded. | A green `test` means nothing. |
| F4 | `CLAUDE.md` omits `PipelineProfiler.kt` and gives an old size for `MainActivity.kt` (907 lines, now 942). | The map is wrong. |
| F5 | `ROADMAP.md` says FP16 still needs a runtime switch. The start screen already has one. The focus block predates the profiling result that inference is the bottleneck. | The next session starts on finished work. |
| F6 | `skills.md` says `OverlayView` draws 3D readouts and keeps the last valid position. It draws only lines and circles, and a failed depth lookup gives `(0, 0, 0)`. | Wrong model of the output. |
| F7 | Docs and comments say the spiral search reaches 15 px. The array holds 225 offsets, so it reaches 7 to 8 px. | A real gap in depth recovery, hidden by the docs. |
| F8 | The menu offers "MiDaS", but `MainActivity` has no branch for it and runs the 2D path. | A mode that does not exist looks real. |

## 3. Design

### What each source contributes

| Idea | Here |
| --- | --- |
| OpenAI: a map, not a manual | Short `CLAUDE.md`, topic docs behind an index |
| OpenAI: knowledge lives in the repo; plans are first-class | `docs/plans/`, `docs/tech_debt.md`, `docs/benchmarks.md` |
| OpenAI: enforce invariants mechanically, with errors that say how to fix them | `scripts/check.py` |
| OpenAI: make the running app legible to the agent | `scripts/profile_summary.py` turns a logcat capture into a table |
| Unhobbling: give goals, reasons and completion criteria, not step lists | Each rule in `CLAUDE.md` says why it exists |
| Unhobbling: check finished work once, not every step | One gate at the end. No per-edit hooks, reviewer agents or "double-check" text |
| Unhobbling: no boosters, no forced delegation, no fixed agent roles | None are added |
| Unhobbling: show real limits and never distort them | See below |
| `company_site`: entry file, topical index, "what to read for a task" table, roadmap, plans | Same shape, sized for one small app |

### Resource signals

- The gate prints the elapsed time of each check, and `NOT RUN` with the reason for anything it
  skipped. With no phone connected it says that no device check ran.
- The docs state real costs: about 15 s for a build, 30 s for a cold benchmark run, and 5 minutes of
  cooldown between runs because the Pixel 8 throttles within 60 to 90 s.
- No token budgets or "wrap up early" text. The current rule to summarize when the conversation gets
  too long goes away, because Claude Code manages context itself and the rule makes the agent guess.

### Not copied from `company_site`

Decision numbering, prompt records, per-topic provenance and 1,000-line plans. They suit a
multi-person production pipeline. Here they would cost more reading than they save.

## 4. Target layout

```text
CLAUDE.md                     the map (draft in Appendix A)
AGENTS.md                     one line that points other agents to CLAUDE.md
ROADMAP.md                    status and next step, corrected
docs/
├── architecture.md           modes, threads, coordinate spaces, module map, contracts
├── inference.md              model, tensors, delegates, post-processing
├── depth.md                  raw depth, median and spiral search, warmup, intrinsics
├── rendering.md              camera surface, YUV conversion, overlay, rotation
├── profiling.md              from exec_docs/profiling_guide.md
├── benchmarks.md             one row per measured run
├── testing.md                what each check proves, and what only a device can prove
├── workflow.md               plan, approval, gate, record; plan layout
├── tech_debt.md              known gaps, each with its evidence
└── plans/                    this plan and the plans in exec_docs/
scripts/
├── check.py                  the gate: docs, contracts, build, lint, unit tests
└── profile_summary.py        logcat capture to table
.claude/skills/
├── pre-pr/SKILL.md           run the gate and report
└── profile-ips/SKILL.md      capture, summarize, record a benchmark
```

`skills.md` is split into the topic docs and removed. The name is easily confused with
`.claude/skills/`. `docs/architecture.md` lists where each old section went.

### What the gate checks

| Check | Fails when |
| --- | --- |
| Docs | A link is broken, a named `.kt` file or `Class.member` is missing, the module map omits a source file, or a doc is unreachable from `CLAUDE.md` |
| Contracts | The intent extras of the two activities differ, a menu option has no branch, a model asset is missing, `Person` / `Keypoint` fields or the `get3DJointPosition` return type change, or an engine class imports UI classes |
| Build, lint, tests | Gradle reports a failure. One Gradle call runs all three, in parallel with the two checks above |
| Roadmap age | Warning only: source changed after the date of *Current Focus* |

Prototypes of the first two ran on today's tree. They found F4 and F8, and raised two false alarms on
`Class.member` names (`OverlayView.invalidate`, `YoloDetector.init`) that the real version must handle.
Known gaps such as F8 go in an allowlist that names their `tech_debt.md` entry, so the gate starts green.

`profile_summary.py` was also tried on the four existing captures. Mean inference per window ranged
from 229 to 974 ms, wider than the 250 to 620 ms in the v2 IPS plan.

## 5. Steps

| Step | Change | Done when |
| --- | --- | --- |
| S0 | Commit the pending profiling work on its own: 4 source files, `PipelineProfiler.kt`, `exec_docs/` | `git diff` shows no source changes |
| S1 | Stop tracking the 1,029 files that `.gitignore` already excludes (`git rm --cached`; the files stay on disk) | A build leaves `git status` clean |
| S2 | Write `docs/`, split `skills.md`, move `exec_docs/`, correct F4 to F8 in the docs, rewrite *Current Focus* | Every old section has a new home |
| S3 | Replace `CLAUDE.md`, add `AGENTS.md` | 80 lines or fewer |
| S4 | Add `scripts/check.py` and `scripts/profile_summary.py` | The gate passes, and fails on a planted error of each kind |
| S5 | Add the two skills | Each names a real command and its output |
| S6 | Add the first JVM unit tests (OQ-3) | Tests cover decoding, NMS, median and spiral search |

One commit per step. No push. Lint may report old problems on its first run; those go in a lint
baseline file and `tech_debt.md`, not in this change. That first run downloads the lint artifact from
Google's Maven repository. S6 downloads JUnit.

## 6. Open questions

**OQ-1. Untrack the build output (S1)?**
(a) Yes, from now on. History keeps its 140 MB. (b) Yes, and rewrite history to shrink the repo, which
needs a force-push. (c) Leave it.
*Recommendation: (a). It fixes the daily problem with no risk to history.*

**OQ-2. Which changes need a plan and your go?**
(a) Every code change, as today. (b) Changes to app behavior, a contract, the build or a dependency.
Doc fixes and tests go ahead without one.
*Recommendation: (b). It keeps your approval where a mistake is expensive.*

**OQ-3. Include the first unit tests (S6)?**
(a) Yes. The decoding and depth math moves out of `YoloDetector` and `BodyMeasureEngine` into pure
functions, because the current code needs a live interpreter and an ARCore image. Public contracts
stay the same. (b) Later, as its own plan.
*Recommendation: (a). Without tests the gate proves only that the app compiles.*

**OQ-4. Run the gate in GitHub Actions?**
(a) Now. (b) After the gate has been used locally for a while.
*Recommendation: (b).*

## 7. Blast radius

- **App:** none in S1 to S5. S6 moves code without changing results, and the F7 radius stays as it is.
- **Git:** S1 shows as about 1,029 deletions in one commit. Another clone that pulls it loses its
  tracked build output and rebuilds it.
- **Contracts:** `Person`, `Keypoint`, `get3DJointPosition`, the overlay fields and the intent extras
  do not change.

## 8. Not covered

- Fixing F7 and F8 in code, and the IPS work itself (v2 plan, phases A to E).
- Any check on a phone. None is connected, so no step here proves camera, depth or speed behavior.
- The four logcat captures in the repo root. They stay where they are, untracked. Two of them,
  `_2D_delegate` and `_3D_delegate`, are identical.

## Appendix A. Draft `CLAUDE.md`

Written for the recommended answers.

```markdown
# Drill Encoder

Android app that improves the posture of athletic drills with 3D pose estimation. YOLOv11-Pose finds
17 keypoints in each camera frame, and ARCore raw depth turns them into 3D joints in meters. Today the
app detects, measures and draws. Scoring, segment analysis and video playback come later and will read
the same `Person` / `Keypoint` stream.

This file is a map. Open the doc that the task needs.

## What holds everywhere

- **Downstream contracts stay stable**: `Person` / `Keypoint`, the `{x, y, z}` array or `null` from
  `BodyMeasureEngine.get3DJointPosition`, `x3d` / `y3d` / `z3d`, and the intent extras from
  `StartActivity` to `MainActivity`. Later features build on them, so a change needs the owner's
  approval first.
- **Nothing throws out of the frame loop.** A failed measurement returns `null` and the frame goes on.
  Camera and depth images are often unavailable during startup, and that is normal.
- **Avoid new allocations per frame** in the frame loop, `YoloDetector` and `BodyMeasureEngine`. Garbage
  collection pauses show up as dropped frames.
- **Each engine object belongs to one thread.** See the thread table in `docs/architecture.md`.
- **A speed claim needs a measurement on a phone**, recorded in `docs/benchmarks.md`. The phone
  throttles within 60 to 90 s, so compare cold runs only.
- **Docs change in the same commit as the code they describe.**

## Working with the owner

- A change to app behavior, a contract, the build or a dependency starts with a plan in `docs/plans/`
  and waits for an explicit go. If the plan changes on the way, ask again. Doc fixes and tests can go
  ahead.
- Commit and push only when asked.

## Commands

- `python3 scripts/check.py`: the gate. Finds the JDK, then runs the docs, contract, build, lint and
  unit test checks, and lists what it could not run.
- `python3 scripts/profile_summary.py <logcat file>`: stage timings as a table.
- In `android_app/`, `./gradlew installDebug` installs on a phone. It needs `JAVA_HOME`; without one, use
  `/Applications/Android Studio.app/Contents/jbr/Contents/Home`.

## What to read

| Task | Read |
| --- | --- |
| Find a file, a thread or a coordinate space | `docs/architecture.md` |
| Model, delegates, keypoint decoding | `docs/inference.md` |
| 3D positions, depth gaps, warmup | `docs/depth.md` |
| Preview, skeleton, rotation | `docs/rendering.md` |
| Speed (IPS) | `docs/profiling.md`, `docs/benchmarks.md` |
| Tests, and what needs a phone | `docs/testing.md` |
| Plans and commits | `docs/workflow.md` |
| Known gaps, before you call something a new bug | `docs/tech_debt.md` |
| Current status and next step | `ROADMAP.md` |

## Done means

The gate passes, the docs match the code, and the report says what was not checked. If the change
affects camera, depth or speed and no phone was connected, say so.
```
