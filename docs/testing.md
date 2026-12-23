# Testing

```bash
python3 scripts/check.py
```

This is the completion gate. It runs its checks at the same time and prints how long each took. A run
takes about 10 to 40 s, depending on what Gradle can reuse. `python3 scripts/check.py docs contracts` takes
about a second and is enough for a change to docs only.

| Check | Proves | Does not prove |
| --- | --- | --- |
| `docs` | Links, file names and `Class.member` names in the docs exist. The module map is complete. Every doc can be reached from `CLAUDE.md`. | That a description is true |
| `contracts` | The [downstream contracts](architecture.md#downstream-contracts), the menu options, the model files and the import rules hold | Behavior |
| `gradle` | The debug app builds, lint finds no new errors, unit tests pass | Anything that needs a camera, ARCore or a real model run |

It ends with what did not run. Say the same in your report.

- **JDK:** the script uses `JAVA_HOME`, or Android Studio's own JDK if that is not set.
- **SDK:** it uses `android_app/local.properties` or `ANDROID_HOME`, then the usual install folder.
- **Known gaps** are listed in `KNOWN_GAPS` in the script with their [tech debt](tech_debt.md) id. When a
  gap is fixed, the check asks for the entry to be removed.
- **Roadmap age** is a warning. It never fails the gate.

## Unit tests

They are in `android_app/app/src/test/` and run on the JVM, so they cover only the pure files:
`PoseDecoder` and `DepthSampler`. To test logic from a class that needs Android or ARCore, move it into a
pure file first and pass plain values in.

Two tests in `DepthSamplerTest.kt` are named after a tech debt id. They describe today's wrong behavior, so
that a fix shows up. Change them in the commit with the fix.

## What needs a phone

Camera, depth, overlay position, rotation, warmup and speed. An emulator does not settle these. After a
change to one of these, install the app on a [supported phone](../android_app/README.md) and look:

1. ToF mode, one person at 1.5 to 3 m: the skeleton follows the body, and the console shows plausible
   distances.
2. Turn the phone to both landscape positions: the skeleton still follows.
3. The 2D mode (menu choice "MiDaS"): the skeleton appears.

For speed, follow [profiling](profiling.md). If no phone is connected, report these as not checked.
