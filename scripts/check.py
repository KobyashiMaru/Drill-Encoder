#!/usr/bin/env python3
"""The completion gate: docs, contracts, and the Gradle build with lint and unit tests.

    python3 scripts/check.py                  all checks, at the same time
    python3 scripts/check.py docs contracts   only the named checks (about 1 s)

Exit code 0 means every check that ran passed. The report also lists what did not run.
Each failure line says what is wrong and how to fix it. See docs/testing.md.
"""

import hashlib
import json
import os
import re
import subprocess
import sys
import time
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
APP = ROOT / "android_app"
MAIN = APP / "app/src/main"
SRC = MAIN / "java/com/example/drillencoder"
GRADLE_TASKS = ["assembleDebug", "lintDebug", "testDebugUnitTest", "compileDebugAndroidTestKotlin"]
GRADLE_LOG = APP / "build/check-gradle.log"
BENCHMARK = ROOT / "benchmark"
MAP_LINES = 80

# A gap that the owner knows about. The value is its entry in docs/tech_debt.md. When the gap is
# fixed, the contracts check asks for the entry to be removed from this table.
KNOWN_GAPS = {f"model {name} without a benchmark": "TD-32" for name in ("lite30c.tflite", "trans2-small.tflite", "trans2-yolo.tflite")}

PERSON = ["keypoints: List<Keypoint>"]
KEYPOINT = ["x: Float", "y: Float", "conf: Float", "x3d: Float = 0f", "y3d: Float = 0f",
            "z3d: Float = 0f", "depthError: String? = null"]
# Engine classes stay free of UI classes. The pure ones have no Android or ARCore import at all,
# which is what lets their tests run on the JVM.
ENGINE = ["BodyMeasureEngine.kt", "YoloDetector.kt", "ImagePreparer.kt", "PipelineProfiler.kt", "ModelRunner.kt", "PoseAngles.kt", "PureVision.kt"]
PURE = ["PoseDecoder.kt", "DepthSampler.kt", "BodyDepth.kt", "FrameLogic.kt", "AngleMath.kt", "Solution.kt"]


def rel(path):
    return path.relative_to(ROOT).as_posix()


def sources():
    return {p.name: p.read_text(encoding="utf-8") for p in sorted(SRC.glob("*.kt"))}


# --- docs -----------------------------------------------------------------------------------------

def doc_files():
    names = ["CLAUDE.md", "AGENTS.md", "ROADMAP.md", "README.md", "android_app/README.md"]
    return ([ROOT / n for n in names if (ROOT / n).exists()]
            + sorted((ROOT / "docs").rglob("*.md"))
            + sorted((ROOT / ".claude/skills").glob("*/SKILL.md")))


def references(doc, text):
    """The repo files a doc points to, as (text as written, path or None if it does not exist)."""
    for target in re.findall(r"\]\((?!https?:|mailto:|#)([^)#\s]+)", text):
        path = (doc.parent / target).resolve()
        yield target, path if path.exists() else None
    for token in re.findall(r"`(?:python3 )?([\w./-]+/[\w.-]+\.(?:md|py))\b[^`\n]*`", text):
        found = [b / token for b in (ROOT, doc.parent, APP) if (b / token).exists()]
        yield token, found[0].resolve() if found else None


def check_docs():
    fails, warns = [], []
    code, docs = sources(), doc_files()
    graph = {}
    for doc in docs:
        text, name = doc.read_text(encoding="utf-8"), rel(doc)
        graph[doc] = set()
        # A plan is a record of its day, so its names may be out of date.
        record = doc.parent.name == "plans" and doc.name != "README.md"
        for written, path in references(doc, text):
            if path:
                graph[doc].add(path)
            elif not record:
                fails.append(f"{name}: '{written}' does not exist. Fix the path or drop the reference.")
        if record:
            continue
        known = set(code) | {p.name for p in (APP / "app/src").rglob("*.kt")}
        for kt in sorted(set(re.findall(r"\b(\w+\.kt)\b", text)) - known):
            fails.append(f"{name}: names {kt}, which is not in android_app/app/src. Use the current file name.")
        for cls, member in sorted(set(re.findall(r"`(\w+)\.(\w+)[`(]", text))):
            if f"{cls}.kt" in code and member != "kt" and not re.search(rf"\b{member}\b", code[f"{cls}.kt"]):
                fails.append(f"{name}: {cls}.{member} is not in {cls}.kt. Use the current name.")

    architecture = ROOT / "docs/architecture.md"
    module_map = architecture.read_text(encoding="utf-8") if architecture.exists() else ""
    for kt in code:
        if kt not in module_map:
            fails.append(f"docs/architecture.md: the module map omits {kt}. Add a row with its job and thread.")

    start = ROOT / "CLAUDE.md"
    seen, todo = set(), [start]
    while todo:
        doc = todo.pop()
        if doc not in seen:
            seen.add(doc)
            todo += graph.get(doc, ())
    for doc in docs:
        separate_entry = doc.name in ("AGENTS.md", "SKILL.md") or doc == ROOT / "README.md"
        if doc not in seen and not separate_entry:
            fails.append(f"{rel(doc)}: no path of links from CLAUDE.md. Link it from the doc that covers its topic.")

    lines = len(start.read_text(encoding="utf-8").splitlines())
    if lines > MAP_LINES:
        warns.append(f"CLAUDE.md has {lines} lines, more than {MAP_LINES}. It loads in every session, "
                     "so move detail into a topic doc.")
    warns += roadmap_age()
    return fails, warns


def roadmap_age():
    focus = re.search(r"Current Focus \(Last Update: (\d{4}-\d\d-\d\d)\)",
                      (ROOT / "ROADMAP.md").read_text(encoding="utf-8"))
    if not focus:
        return ["ROADMAP.md: no 'Current Focus (Last Update: YYYY-MM-DD)' heading."]
    last = subprocess.run(["git", "log", "-1", "--format=%cs", "--", rel(APP / "app/src")],
                          cwd=ROOT, capture_output=True, text=True).stdout.strip()
    if last > focus[1]:
        return [f"ROADMAP.md: Current Focus is from {focus[1]}, but the source changed on {last}. "
                "Update it if the status changed."]
    return []


# --- contracts ------------------------------------------------------------------------------------

def fields(code, cls):
    match = re.search(rf"data class {cls}\((.*?)\n?\)(?:\s|$)", code, re.S)
    return [re.sub(r"^(?:val|var) ", "", f.strip()) for f in match[1].split(",")] if match else None


def unmeasured_models():
    """Model files of the app that did not go through scripts/model_bench.py: new ones, and old ones that changed"""
    before = json.loads((BENCHMARK / "before.json").read_text(encoding="utf-8"))["files"]
    measured = {}
    for result in sorted((BENCHMARK / "results").glob("*.json")):
        data = json.loads(result.read_text(encoding="utf-8"))
        card = BENCHMARK / "cards" / result.name
        if card.exists() and json.loads(card.read_text(encoding="utf-8")).get("retired"):
            continue        # measured, but the owner has taken it out
        if "accuracy" in data and "phone" in data:
            measured.update(dict.fromkeys(data["files"].values(), result.stem))
    problems = {}
    for asset in sorted((MAIN / "assets").glob("*.tflite")):
        sha = hashlib.sha256(asset.read_bytes()).hexdigest()
        if sha != before.get(asset.name) and sha not in measured:
            problems[f"model {asset.name} without a benchmark"] = (
                "no result in benchmark/results/ has accuracy and phone numbers for this file. "
                "Run python3 scripts/model_bench.py for it, see docs/model_benchmark.md.")
    return problems


def check_contracts():
    code = sources()
    everything = "\n".join(code.values())
    start, main = code["StartActivity.kt"], code["MainActivity.kt"]
    found = {}  # name of the problem -> what to do

    put = set(re.findall(r'putExtra\("(\w+)"', start))
    read = set(re.findall(r'get\w+Extra\("(\w+)"', main))
    for extra in sorted(put ^ read):
        side = "sent but not read" if extra in put else "read but not sent"
        found[f"intent extra {extra}"] = (f"{side}. StartActivity.kt and MainActivity.kt must use the same extras.")

    options = re.findall(r"val (?:models|inferenceMethods) = listOf\((.*?)\)", start, re.S)
    if len(options) != 2:
        found["menu lists"] = ("StartActivity.kt no longer has 'val models' and 'val inferenceMethods'. "
                               "Update check_contracts in scripts/check.py to read the menu.")
    for option in re.findall(r'"([^"]+)"', " ".join(options)):
        if not any(use in main for use in (f'== "{option}"', f'?: "{option}"', f'"{option}" ->')):
            found[f"menu option {option}"] = ("StartActivity.kt offers it, but MainActivity.kt has no branch for it. "
                                              "Add the branch or remove the option.")

    for asset in sorted(set(re.findall(r'"([\w-]+\.tflite)"', everything))):
        if not (MAIN / "assets" / asset).exists():
            found[f"model {asset}"] = "the code loads it, but it is not in app/src/main/assets/."

    found.update(unmeasured_models())

    contract = "It is a downstream contract: restore it, or get the owner's approval and update scripts/check.py."
    for cls, expected in (("Person", PERSON), ("Keypoint", KEYPOINT)):
        actual = fields(everything, cls)
        if actual != expected:
            found[f"data class {cls}"] = f"expected {expected}, found {actual}. {contract}"
    if not re.search(r"fun get3DJointPosition\([^{]*\): FloatArray\?", code["BodyMeasureEngine.kt"]):
        found["get3DJointPosition"] = f"it must return FloatArray?. {contract}"

    ui = r"^import (android\.(?:app|view|widget)\..+|androidx\.appcompat\..+|com\.google\.android\.material\..+)"
    for names, pattern, rule in (
            (ENGINE, ui, "an engine class must not depend on UI classes. Pass the value in instead."),
            (PURE, r"^import (android.*|com\.google\.ar\..+|org\.tensorflow\..+)",
             "this file stays free of Android so that its tests run on the JVM. Keep the import in the caller.")):
        for name in names:
            for imported in re.findall(pattern, code.get(name, ""), re.M):
                found[f"import {imported} in {name}"] = rule

    debt = ROOT / "docs/tech_debt.md"
    debt = debt.read_text(encoding="utf-8") if debt.exists() else ""
    fails, warns = [], []
    for name, fix in found.items():
        if name in KNOWN_GAPS:
            warns.append(f"{name}: known gap {KNOWN_GAPS[name]}")
        else:
            fails.append(f"{name}: {fix}")
    for name, entry in KNOWN_GAPS.items():
        if name not in found:
            fails.append(f"{name}: this known gap is fixed. Remove it from KNOWN_GAPS in scripts/check.py "
                         f"and close {entry} in docs/tech_debt.md.")
        elif not re.search(rf"\b{entry}\b", debt):
            fails.append(f"{name}: KNOWN_GAPS names {entry}, which is not in docs/tech_debt.md.")
    return fails, warns


# --- gradle ---------------------------------------------------------------------------------------

def gradle_env():
    env = dict(os.environ)
    jdks = [env.get("JAVA_HOME", ""), "/Applications/Android Studio.app/Contents/jbr/Contents/Home",
            "/opt/android-studio/jbr"]
    jdk = next((j for j in jdks if j and (Path(j) / "bin/java").exists()), None)
    if not jdk:
        return None, "no JDK found. Set JAVA_HOME to a JDK 17 or newer, such as the one inside Android Studio."
    env["JAVA_HOME"] = jdk
    if not (APP / "local.properties").exists() and not env.get("ANDROID_HOME"):
        sdk = next((s for s in (Path.home() / "Library/Android/sdk", Path.home() / "Android/Sdk") if s.exists()), None)
        if not sdk:
            return None, "no Android SDK found. Set ANDROID_HOME, or write sdk.dir=<path> to android_app/local.properties."
        env["ANDROID_HOME"] = str(sdk)
    return env, None


def check_gradle():
    env, problem = gradle_env()
    if problem:
        return [problem], []
    # The two caches only skip work whose inputs did not change.
    flags = ["--console=plain", "--continue", "--parallel", "--build-cache", "--configuration-cache"]
    result = subprocess.run(["./gradlew", *flags, *GRADLE_TASKS],
                            cwd=APP, env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    GRADLE_LOG.parent.mkdir(exist_ok=True)
    GRADLE_LOG.write_text(result.stdout, encoding="utf-8")
    if result.returncode == 0:
        tests = unit_tests()
        return [], [f"{tests} unit tests passed" if tests else "found no unit tests, so that part proves nothing"]
    wanted = re.compile(r"^e: |error:|Error:| FAILED$|^\s+\S*(?:Error|Exception)\b|^\s*> (?!Task|Run with|Get more)")
    lines = [line.strip() for line in result.stdout.splitlines() if wanted.search(line)]
    return [*dict.fromkeys(lines[:30]), f"Full log: {rel(GRADLE_LOG)}"], []


def unit_tests():
    reports = (APP / "app/build/test-results/testDebugUnitTest").glob("*.xml")
    return sum(int(re.search(r'<testsuite [^>]*\btests="(\d+)"', r.read_text(encoding="utf-8"))[1]) for r in reports)


# --- report ---------------------------------------------------------------------------------------

CHECKS = {"docs": check_docs, "contracts": check_contracts, "gradle": check_gradle}


def timed(check):
    start = time.monotonic()
    fails, notes = check()
    return fails, notes, time.monotonic() - start


def main():
    names = sys.argv[1:] or list(CHECKS)
    if set(names) - set(CHECKS):
        sys.exit(f"{__doc__}\nChecks: {', '.join(CHECKS)}")
    failed = False
    with ThreadPoolExecutor() as pool:
        running = {name: pool.submit(timed, CHECKS[name]) for name in CHECKS if name in names}
        for name in CHECKS:
            if name not in running:
                print(f"NOT RUN  {name}: not selected")
                continue
            fails, notes, seconds = running[name].result()
            failed = failed or bool(fails)
            print(f"{'FAIL' if fails else 'PASS':8} {name} ({seconds:.0f} s)")
            for line in fails:
                print(f"    - {line}")
            for line in notes:
                print(f"    note: {line}")
    print("NOT RUN  device: this gate does not start the app. Run python3 scripts/device_check.py for that.")
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    main()
