# Workflow

## Where things live

| What | Where |
| --- | --- |
| What is true today | The docs in this folder. They change in the same commit as the code. |
| Status and next step | [`ROADMAP.md`](../ROADMAP.md). *Current Focus* is rewritten when the status changes, not added to. |
| Intended changes | [`plans/`](plans/README.md). After it lands, only the status block of a plan changes. |
| Known gaps | [`tech_debt.md`](tech_debt.md) |
| Measured speed | [`benchmarks.md`](benchmarks.md) |
| Models: accuracy, speed and verdict | [`model_benchmark.md`](model_benchmark.md) |

Knowledge that is only in a chat is lost to the next session. If a decision matters later, write it down
here.

## From request to commit

1. **Plan, if the change needs one.** Changes to app behavior, a contract, the build or a dependency do.
   Doc fixes and tests do not.
2. **Approval.** The owner gives an explicit go. An answer to an open question is not a go. If the plan
   has to change later, update it and ask again.
3. **Build it** in the order that fits. Keep changes without behavior effects in their own commits, so that
   a behavior change is easy to see.
4. **A new or updated model** goes through the [model benchmark](model_benchmark.md) before the plan proposes it. The plan cites the result.
5. **Gate.** `python3 scripts/check.py`, and `python3 scripts/device_check.py` for a change to the app
   ([testing](testing.md)).
6. **Record.** Docs, tech debt, the plan's status and *Current Focus*, where they changed.
7. **Commit** when the owner asked for it. The approval of a plan that lists commits counts. Pushing and
   merging are separate requests.

## Plan layout

A plan is short enough to read in one sitting. It has:

- **Status:** date, state, branch, what is next.
- **Goal**, and how you can tell it is reached.
- **Evidence:** facts checked in the code or on a phone, each with its source.
- **The change** and its steps, each with a result that can be checked.
- **Open questions:** the options with their trade-offs, and a recommendation. The owner decides.
- **Blast radius** and **not covered.**

File name: `EXECUTION_PLAN_<TOPIC>.md`. Add a row to the [index](plans/README.md).

## Commits

An imperative subject, then what changed and why. One topic per commit. Build output stays out of git.
