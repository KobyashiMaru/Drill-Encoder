#!/usr/bin/env python3
"""Runs the app on a Pixel 8 and checks each function as a user would see it.

    python3 scripts/device_check.py            boots a simulated Pixel 8, checks, shuts it down
    python3 scripts/device_check.py --window   the same, with the simulator on the screen
    python3 scripts/device_check.py --phone    uses a connected Pixel 8 and compares it with the last
                                               run on the simulator

Exit code 0 means every check that ran passed. Results and screenshots go to
android_app/build/device-check/. See docs/testing.md.
"""

import json
import re
import socket
import subprocess
import sys
import threading
import time
import xml.etree.ElementTree as ET
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

sys.dont_write_bytecode = True  # no __pycache__ next to the scripts
import check
import profile_summary

APP_ID = "com.example.drillencoder"
TEST_ID = f"{APP_ID}.test"
APKS = [check.APP / f"app/build/outputs/apk/{name}" for name in ("debug/app-debug.apk", "androidTest/debug/app-debug-androidTest.apk")]
OUT = check.APP / "build/device-check"
# The phones that the checks are made for: ro.product.model, and the same phone as a simulator profile.
PHONES = {"Pixel 8": "pixel_8"}

MODELS = {name: f"{name}.tflite" for name in ("yolov11n-640", "yolov11n-416", "yolov26n-640", "yolov26n-416")}
MODEL = "yolov11n-640"  # for the checks that need any model
# The solutions of Pure-Vision mode: the menu title, and the file that finds the joints. See Solution.kt
SOLUTIONS = {"Large HRNet + Transformer": "hrnetw32.tflite", "Small HRNet + Transformer": "lite30c.tflite", "YOLO Pose + Transformer": "yolov26n-640.tflite"}
SOLUTION = "YOLO Pose + Transformer"  # for the checks that need any solution. It loads fastest
BEST_SOLUTION = "Large HRNet + Transformer"
PERSON = check.ROOT / "scripts/device_check_person.png"  # drawn, hangs on a wall of the simulated room
# Where its joints are on the screen after the camera went there
PERSON_ON_WALL = {"shoulder": (483, 955), "hip": (465, 1143), "front knee": (618, 1215), "front ankle": (625, 1350), "rear knee": (449, 1288), "rear ankle": (306, 1299)}
MODE_3D, VISION = "ToF", "Pure Vision"
MODES = {MODE_3D: MODELS, VISION: SOLUTIONS}  # each mode and what the model menu offers in it
MAX_SPREAD = 2.0  # meters: twice BodyDepth.MAX_REACH
# All that the checks read from the log. A phone also logs what its owner does, and that stays out of the file.
LOG_TAGS = ["PipelineProfiler:D", "ModelRunner:I", "DrillEncoder:E", "AndroidRuntime:E", "ActivityManager:E", "libc:F"]
START_CONTROLS = ["actvModel", "actvInference", "btnOpenCamera"]

BY_EYE = """\
    1. ToF mode, one person at 1.5 to 3 m, phone moving slowly: the skeleton follows the body, and the console
       distances fit.
    2. One person at a measured 10 m: the third number of each joint is near 10, or all three are 0.00.
    3. Both landscape positions, in both modes: the skeleton still follows.
    4. Pure Vision, one person from the side at 3 to 5 m: the skeleton lies on the body, and hips and knees show angles
       that fit. After the person left and came back, the skeleton is there again within a second."""


class Failed(Exception):
    pass


class NotRun(Exception):
    pass


def wait_for(condition, seconds, problem):
    end = time.monotonic() + seconds
    while True:
        result = condition()
        if result:
            return result
        if time.monotonic() > end:
            raise Failed(f"{problem} within {seconds} s")
        time.sleep(0.3)


class Device:
    def __init__(self, adb, serial, simulated):
        self.adb, self.serial, self.simulated = adb, serial, simulated
        self.open_camera = None  # the (model, mode) that the camera screen runs, if it is open
        self.camera_since = None
        self.places = {}
        self.stopped = threading.Event()
        self.logcat = None

    def __enter__(self):
        """Collects the log from now on, because a phone keeps only the last seconds, and keeps the screen on."""
        with open(self.folder() / "log.txt", "w") as file:
            self.logcat = subprocess.Popen([self.adb, "-s", self.serial, "logcat", "-v", "threadtime", "-T", self.now(),
                                            "-s", *LOG_TAGS], stdout=file, stderr=subprocess.DEVNULL)
        if not self.simulated:
            threading.Thread(target=self.stay_awake, daemon=True).start()
        return self

    def __exit__(self, *_):
        self.stopped.set()
        self.logcat.terminate()

    def stay_awake(self):
        # Key 0 does nothing, but counts as use of the phone. So its own settings can stay as they are.
        while not self.stopped.wait(15):
            self.shell("input keyevent 0")

    def locked(self):
        return "mDreamingLockscreen=true" in self.shell("dumpsys window | grep mDreamingLockscreen")

    def run(self, *args, timeout=60, text=True):
        result = subprocess.run([self.adb, "-s", self.serial, *args], capture_output=True, timeout=timeout)
        return result.stdout.decode("utf-8", "replace") if text else result.stdout

    def shell(self, command, timeout=60):
        return self.run("shell", command, timeout=timeout).strip()

    # --- the screen

    def nodes(self):
        """Everything on the screen, open menus and dialogs included."""
        for _ in range(6):
            xml = re.search(r"<(displays|hierarchy)\b.*</\1>", self.run("exec-out", "uiautomator dump --windows /dev/tty"), re.S)
            if xml:
                return [node.attrib for node in ET.fromstring(xml[0]).iter("node")]
        raise Failed("could not read the screen")

    def find(self, name):
        """The element with this id, or None."""
        return next((n for n in self.nodes() if n["resource-id"].endswith(f":id/{name}")), None)

    def text(self, name):
        node = self.find(name)
        return node["text"] if node else ""

    def tap(self, name):
        # Reading the screen takes 2 s, and the controls of the start screen do not move.
        node = self.places.get(name) or wait_for(lambda: self.find(name), 10, f"{name} did not appear")
        if name in START_CONTROLS:
            self.places[name] = node
        self.tap_on(node)

    def tap_on(self, node):
        left, top, right, bottom = bounds(node)
        self.shell(f"input tap {(left + right) // 2} {(top + bottom) // 2}")

    def in_front(self, activity):
        return f"{APP_ID}/.{activity} " in self.shell("dumpsys activity activities | grep -m1 ResumedActivity")

    def pixels(self):
        """The screen as a function from x and y to three bytes of color, with its width and height."""
        raw = self.run("exec-out", "screencap", text=False)
        width, height = (int.from_bytes(raw[i:i + 4], "little") for i in (0, 4))
        start = len(raw) - width * height * 4

        def color(x, y):
            at = start + (y * width + x) * 4
            return raw[at:at + 3]
        return color, width, height

    def picture_varies(self):
        """Whether the middle of the screen shows a picture and not one flat color."""
        color, width, height = self.pixels()
        return len({color(x, y) for y in range(height // 4, height * 3 // 4, 40) for x in range(40, width - 40, 40)}) > 50

    def walk(self, where):
        """Moves the camera of the simulator through its room. It takes about 15 s."""
        self.run("emu", "automation", "play", str(self.adb.parent.parent / "emulator/resources/macros" / where))

    def folder(self):
        folder = OUT / ("simulator" if self.simulated else "phone")
        folder.mkdir(parents=True, exist_ok=True)
        return folder

    def screenshot(self, name):
        (self.folder() / f"{name}.png").write_bytes(self.run("exec-out", "screencap", "-p", text=False))

    # --- the app

    def now(self):
        return self.shell("date '+%m-%d %H:%M:%S.000'")

    def log(self, since):
        time.sleep(0.3)  # the last lines are still on their way
        lines = (self.folder() / "log.txt").read_text(errors="replace").splitlines()
        return "\n".join(line for line in lines if line[:1].isdigit() and line[:len(since)] >= since)

    def start(self):
        self.open_camera = None
        self.shell(f"am force-stop {APP_ID}")
        self.tap_icon()
        wait_for(lambda: self.in_front("StartActivity"), 15, "the start screen did not open")

    def tap_icon(self):
        """What the launcher does: starts the app, or brings it back as it was."""
        self.shell("am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000 "
                   f"-n {APP_ID}/.StartActivity")

    def choose(self, menu, options, option):
        """Opens a menu of the start screen, checks its options and picks one."""
        self.tap(menu)
        shown = wait_for(lambda: [n for n in self.nodes() if n["resource-id"] == "android:id/text1"], 10, f"{menu} did not open")
        names = list(dict.fromkeys(n["text"] for n in shown))
        if names != options:
            raise Failed(f"{menu} offers {names} instead of {options}")
        self.tap_on(next(n for n in shown if n["text"] == option))
        time.sleep(0.7)  # a tap while the menu closes is lost

    def check_choice(self, menu, option):
        wait_for(lambda: self.text(menu) == option, 5, f"{menu} did not take {option}")

    def press_open(self, model, mode):
        self.start()
        self.choose("actvInference", list(MODES), mode)
        self.choose("actvModel", list(MODES[mode]), model)
        self.check_choice("actvModel", model)
        self.camera_since = self.now()
        self.tap("btnOpenCamera")

    def camera(self, model, mode):
        """Makes sure the camera screen runs with this choice, and gives the IPS that it shows."""
        if self.open_camera != (model, mode):
            self.press_open(model, mode)
        ips = wait_for(self.ips, 40, "IPS stayed at 0, so no frame went through the model")
        self.open_camera = (model, mode)
        return ips

    def ips(self):
        if not self.simulated and any(n["text"] == "Got it" for n in self.nodes()):
            self.shell("input keyevent BACK")  # Android explains the full screen mode once
        found = re.search(r"\d+", self.text("tvIps"))
        return int(found[0]) if found else 0

    def visible(self, name):
        """Whether this part of the camera screen shows. Works while the screen keeps changing, unlike nodes()."""
        found = re.search(rf"\{{\w+ (\w)\S* .*app:id/{name}\}}", self.shell(f"dumpsys activity {APP_ID}/.MainActivity"))
        return bool(found) and found[1] == "V"

    def check_console(self):
        """Opens and closes the console. With a person in view its text changes too often to be read. The errors
        that it shows are in the log too, where every check looks for them."""
        button = wait_for(lambda: self.find("btnToggleConsole"), 10, "the console button did not appear")
        for wanted, problem in ((True, "the console did not open"), (False, "the console did not close")):
            self.tap_on(button)
            wait_for(lambda: self.visible("consoleScrollView") == wanted, 5, problem)

    def check_model(self, model):
        """The detector logs which file it runs, and on what."""
        wanted = {**MODELS, **SOLUTIONS}[model]
        found = dict(re.findall(r"(\S+\.tflite) runs on the (\w+)", self.log(self.camera_since)))
        if wanted not in found:
            raise Failed(f"{wanted} is not loaded, but {', '.join(found) or 'no model'}")
        if found[wanted] != "GPU" and not self.simulated:
            raise Failed(f"{wanted} runs on the {found[wanted]} instead of the GPU")
        return f"{wanted} on the {found[wanted]}"

    def work_done(self):
        """CPU seconds of the threads that run the model."""
        pid = self.shell(f"pidof {APP_ID}")
        lines = self.shell(f"top -H -b -n 1 -p {pid} -o TIME+,CMD").splitlines() if pid else []
        times = [re.match(r"\s*(\d+):(\d+\.\d+) pool-\d+-thread", line) for line in lines]
        return sum(int(t[1]) * 60 + float(t[2]) for t in times if t)

    def check_still_working(self):
        before = self.work_done()
        wait_for(lambda: self.work_done() > before + 0.05, 15, "the model did not process another frame")


def bounds(node):
    return [int(n) for n in re.findall(r"\d+", node["bounds"])]


def component_tests(d):
    """The tests in app/src/androidTest. They run inside the app and do not open the camera."""
    d.open_camera = None
    output = d.shell(f"am instrument -w {TEST_ID}/androidx.test.runner.AndroidJUnitRunner", timeout=480)
    (d.folder() / "component-tests.txt").write_text(output)
    passed = re.search(r"^OK \((\d+) tests?\)", output, re.M)
    if passed and passed[1] == "0":
        raise NotRun("there are no component tests")
    if passed:
        return f"{passed[1]} tests of single components"
    failed = [f"{owner}.{test}" for test, owner in re.findall(r"^\d+\) (\w+)\([\w.]*?(\w+)\)", output, re.M)]
    raise Failed(f"{', '.join(failed) or 'the tests did not finish'}. See component-tests.txt")


# --- the checks. Each one gives a short detail, or raises Failed or NotRun. When the app gets a new
# function that a user can see, add its check here in the same commit.

def start_screen(d):
    d.start()
    states = [d.find("btnOpenCamera")["enabled"]]
    for mode, models in MODES.items():
        d.choose("actvInference", list(MODES), mode)
        d.check_choice("actvInference", mode)
        states.append(d.find("btnOpenCamera")["enabled"])
        for model in models:
            d.choose("actvModel", list(models), model)
            d.check_choice("actvModel", model)
    states.append(d.find("btnOpenCamera")["enabled"])
    # On after the first model. The second mode then brings its own first model, so the button stays on
    if states != ["false", "false", "true", "true"]:
        raise Failed(f"Open Camera should turn on after both choices, but was {states}")
    return "all menu options work, each mode has its models, and Open Camera turns on after both choices"


def camera_vision(solution):
    def run(d):
        ips = d.camera(solution, VISION)
        loaded = d.check_model(solution)
        if not d.visible("tvHint"):
            raise Failed("the line about the test version is missing")
        d.check_console()
        wait_for(d.picture_varies, 10, "the camera picture is one flat color")
        return f"camera picture, {loaded}, IPS {ips}"
    return run


def person_in_view(d):
    """A drawn person on a wall of the simulated room, doing a lunge. The dots of the joints have to lie on it."""
    if not d.simulated:
        raise NotRun("on a phone, look at it yourself")
    d.camera(BEST_SOLUTION, VISION)
    d.walk("Walk_to_image_room")

    def missing():
        color, width, height = d.pixels()
        if (width, height) != (1080, 2400):
            raise Failed(f"the places of the joints are written down for 1080 x 2400, not {width} x {height}")
        near = range(-60, 61, 6)
        return [name for name, (x, y) in PERSON_ON_WALL.items() if not any(color(x + i, y + j) == b"\xff\0\0" for i in near for j in near)]
    try:
        wait_for(lambda: not missing(), 50, "the skeleton does not lie on the person")
    except Failed as e:
        raise Failed(f"{e}. No dot near: {', '.join(missing())}")
    finally:
        d.screenshot("person-in-view")
        d.walk("Reset_position")
    return f"{len(PERSON_ON_WALL)} joints lie on the drawn person"


def touch_focus(d):
    d.camera(SOLUTION, VISION)
    d.shell("input tap 540 1000")
    d.check_still_working()
    return "no error (the ring itself is not checked)"


def turned(d):
    if not d.simulated:
        raise NotRun("turn the phone by hand, see below")
    d.camera(SOLUTION, VISION)

    def upright():
        left, top, right, bottom = bounds(d.find("tvIps"))
        return right - left > bottom - top
    try:
        for gravity in ("9.81:0:0", "-9.81:0:0"):
            d.run("emu", "sensor", "set", "acceleration", gravity)
            wait_for(lambda: not upright(), 10, "the labels did not turn")
            d.check_still_working()
    finally:
        d.run("emu", "sensor", "set", "acceleration", "0:9.81:0")
    wait_for(upright, 10, "the labels did not turn back")
    return "labels turn both ways, and detection goes on"


def home_and_return(d):
    d.camera(SOLUTION, VISION)
    d.shell("input keyevent HOME")
    wait_for(lambda: not d.in_front("MainActivity"), 10, "the app stayed in front")
    d.tap_icon()
    wait_for(lambda: d.in_front("MainActivity"), 10, "the camera screen did not come back")
    d.check_still_working()
    return "detection goes on"


def profiler_report(d):
    d.camera(SOLUTION, VISION)
    header = wait_for(lambda: profile_summary.HEADER.search(d.log(d.camera_since)), 90, "no report in the log")
    return f"report after {header[1]} frames, IPS {header[3]}"


def back_button(d):
    d.camera(SOLUTION, VISION)
    d.tap("btnBack")
    wait_for(lambda: d.in_front("StartActivity"), 10, "the start screen did not come back")
    d.open_camera = None
    return "returns to the start screen"


def camera_3d(model):
    def run(d):
        if "com.google.ar.core" not in d.shell("pm list packages com.google.ar.core"):
            if model != MODEL:
                raise NotRun("needs a real phone")
            d.press_open(model, MODE_3D)
            wait_for(lambda: not d.in_front("StartActivity"), 15, "nothing happened")
            time.sleep(2)
            raise NotRun("needs a real phone. Here ARCore is missing, and the app asks to install it")
        ips = d.camera(model, MODE_3D)
        wait_for(lambda: not d.visible("loadingLayout"), 10, "the loading screen stayed")
        loaded = d.check_model(model)
        d.check_console()
        return f"ARCore gives frames, {loaded}, IPS {ips}"
    return run


def person_depth(d):
    if d.simulated:
        raise NotRun("needs a real phone")
    print("         Now move the phone slowly from side to side, with the person in view.", flush=True)
    d.camera(MODEL, MODE_3D)
    # There is no depth until the phone has moved. "kept" counts the joints whose depth fits the body, and "spread" is
    # the largest distance between the joints of one person. See docs/depth.md.
    reports, end = [], time.monotonic() + 40
    while time.monotonic() < end:
        reports = re.findall(r"Depth lookups: (.*kept=(\d+)%  spread=([\d.]+)m.*)", d.log(d.camera_since))
        apart = [report for report, _, spread in reports if float(spread) > MAX_SPREAD]
        if apart:
            raise Failed(f"the joints of one person are more than {MAX_SPREAD} m apart ({apart[0]})")
        good = [report for report, kept, _ in reports if int(kept) >= 50]
        if len(good) >= 3:
            return good[-1].strip()
        time.sleep(1)
    if not reports:
        raise NotRun("nobody was in view. Run it again with a person at 1.5 to 3 m")
    raise Failed(f"too few joints got a depth within 40 s ({reports[-1][0]}). A phone that stands still has no depth, "
                 "or only old depth. If it did not move, run this again and move it slowly from side to side")


def camera_permission(d):
    permission = "android.permission.CAMERA"
    d.shell(f"am force-stop {APP_ID}")
    d.shell(f"pm revoke {APP_ID} {permission}")
    d.shell(f"pm clear-permission-flags {APP_ID} {permission} user-set user-fixed")
    try:
        d.press_open(SOLUTION, VISION)
        d.tap("permission_deny_button")
        wait_for(lambda: d.in_front("StartActivity"), 10, "after \"Don't allow\" the start screen did not come back")
        d.press_open(SOLUTION, VISION)
        d.tap("permission_allow_foreground_only_button")
        wait_for(d.ips, 40, "after \"While using the app\" the camera did not start")
    finally:
        d.shell(f"pm grant {APP_ID} {permission}")
        d.open_camera = None
    return "denied: back to the start screen. Allowed: the camera starts"


CHECKS = {
    "component tests": component_tests,
    "start screen": start_screen,
    f"Pure Vision, {SOLUTION}": camera_vision(SOLUTION),
    "touch to focus": touch_focus,
    "turned phone": turned,
    "home and return": home_and_return,
    "profiler report": profiler_report,
    "back button": back_button,
    **{f"Pure Vision, {solution}": camera_vision(solution) for solution in SOLUTIONS if solution != SOLUTION},
    "Pure Vision, a person in view": person_in_view,
    "camera permission": camera_permission,
    f"3D, {MODEL}": camera_3d(MODEL),
    "3D, depth of a person": person_depth,
    **{f"3D, {model}": camera_3d(model) for model in MODELS if model != MODEL},
}


def problems_in(log):
    """Crashes, freezes and errors that the app wrote to the log."""
    found = re.findall(rf"FATAL EXCEPTION.*\n.*Process: {re.escape(APP_ID)}\b.*\n.*AndroidRuntime: (.*)", log)
    found += re.findall(rf"(ANR in {re.escape(APP_ID)})", log)
    found += re.findall(r" F libc *: (Fatal signal.*drillencoder.*)", log)
    found += re.findall(r" E DrillEncoder: (.*)", log)
    return [line.strip() for line in found]


def run_checks(d):
    results = {}
    for name, function in CHECKS.items():
        if results.get("start screen", {}).get("status") == "FAIL":
            results[name] = {"status": "NOT RUN", "detail": "needs the start screen"}
            continue
        since, start = d.now(), time.monotonic()
        try:
            status, detail = "PASS", function(d)
        except NotRun as reason:
            status, detail = "NOT RUN", str(reason)
        except Failed as reason:
            status, detail = "FAIL", str(reason)
        except (subprocess.TimeoutExpired, ET.ParseError, AttributeError, TypeError, ValueError) as error:
            status, detail = "FAIL", f"the check itself broke: {type(error).__name__}: {error}"
        problems = problems_in(d.log(since))
        if problems:
            status, detail = "FAIL", f"{problems[0]} (in the log; {detail})"
        if status == "FAIL":
            d.open_camera = None  # the next check starts the app again
            if d.locked():
                detail = f"the phone was locked. Unlock it and run this again ({detail})"
            elif d.simulated and re.search(rf"ANR in (?!{re.escape(APP_ID)})", d.log(since)):
                detail = f"the simulator was too slow, other apps on it froze too. Run this again when the Mac is less busy ({detail})"
        d.screenshot(re.sub(r"\W+", "-", name))
        results[name] = {"status": status, "detail": detail}
        print(f"{status:8} {name} ({time.monotonic() - start:.0f} s): {detail}", flush=True)
    d.shell(f"am force-stop {APP_ID}")
    return results


# --- devices

def build(env):
    result = subprocess.run(["./gradlew", "-q", "--console=plain", "assembleDebug", "assembleDebugAndroidTest"], cwd=check.APP, env=env,
                            stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    if result.returncode:
        sys.exit("The app does not build. Run python3 scripts/check.py gradle for the reason.")


def sdk_folder(env):
    properties = check.APP / "local.properties"
    written = re.search(r"^sdk\.dir=(.+)$", properties.read_text(), re.M) if properties.exists() else None
    return Path(written[1] if written else env["ANDROID_HOME"])


def boot(sdk, window):
    """Starts a throwaway copy of the Pixel 8 simulator. Its changes are gone after the run."""
    emulator = sdk / "emulator/emulator"
    names = subprocess.run([emulator, "-list-avds"], capture_output=True, text=True).stdout.split() if emulator.exists() else []
    folder = Path.home() / ".android/avd"
    profiles = "|".join(PHONES.values())
    name = next((n for n in names if (folder / f"{n}.avd/config.ini").exists() and re.search(
        rf"^hw\.device\.name\s*=\s*({profiles})\s*$", (folder / f"{n}.avd/config.ini").read_text(), re.M)), None)
    if not name:
        sys.exit("NOT RUN  There is no simulated Pixel 8. Create one in Android Studio: Device Manager, +, "
                 "Create Virtual Device, Pixel 8.")
    port = next(p for p in range(5580, 5680, 2) if all(free(q) for q in (p, p + 1)))
    OUT.mkdir(parents=True, exist_ok=True)
    options = [] if window else ["-no-window"]
    with open(OUT / "simulator.log", "w") as log:
        process = subprocess.Popen([emulator, "-avd", name, "-read-only", "-no-snapshot", "-no-audio", "-no-boot-anim",
                                    "-gpu", "host", "-port", str(port), "-virtualscene-poster", f"wall={PERSON}", *options], stdout=log, stderr=subprocess.STDOUT)
    device = Device(sdk / "platform-tools/adb", f"emulator-{port}", simulated=True)
    end = time.monotonic() + 180
    while device.shell("getprop sys.boot_completed") != "1":
        if process.poll() is not None or time.monotonic() > end:
            process.terminate()
            sys.exit(f"NOT RUN  The simulator did not start. See {check.rel(OUT / 'simulator.log')}. If {name} is "
                     "already open in Android Studio, close it first.")
        time.sleep(1)
    device.shell("settings put secure immersive_mode_confirmations confirmed")
    return device, process


def free(port):
    with socket.socket() as s:
        return s.connect_ex(("127.0.0.1", port)) != 0


def connected_phone(sdk):
    adb = sdk / "platform-tools/adb"
    lines = subprocess.run([adb, "devices"], capture_output=True, text=True).stdout.splitlines()[1:]
    states = dict(line.split("\t") for line in lines if "\t" in line and not line.startswith("emulator-"))
    for serial, state in states.items():
        if state != "device":
            sys.exit(f"NOT RUN  The phone is {state}. Unlock it and allow USB debugging.")
        phone = Device(adb, serial, simulated=False)
        model = phone.shell("getprop ro.product.model")
        if model in PHONES:
            phone.shell("input keyevent WAKEUP")
            if phone.locked():
                sys.exit("NOT RUN  The phone is locked. Unlock it and run this again.")
            return phone
        print(f"Skipped {model}. These checks are made for: {', '.join(PHONES)}.")
    sys.exit("NOT RUN  No Pixel 8 is connected. Connect it by USB and turn on USB debugging.")


def version():
    git = lambda *a: subprocess.run(["git", *a], cwd=check.ROOT, capture_output=True, text=True).stdout.strip()
    return git("rev-parse", "--short", "HEAD") + (" with local changes" if git("status", "--porcelain", "-uno") else "")


def compare(phone):
    """Prints where the phone and the last simulator run differ."""
    path = OUT / "simulator.json"
    if not path.exists():
        print("\nThere is no simulator run to compare with. Run python3 scripts/device_check.py first.")
        return True
    simulator = json.loads(path.read_text())
    if simulator["version"] != phone["version"]:
        print(f"\nnote: the simulator ran {simulator['version']}, the phone {phone['version']}.")
    both = [n for n in CHECKS if "NOT RUN" not in (simulator["checks"][n]["status"], phone["checks"][n]["status"])]
    different = [n for n in both if simulator["checks"][n]["status"] != phone["checks"][n]["status"]]
    print(f"\nPhone and simulator agree on {len(both) - len(different)} of the {len(both)} checks that ran on both.")
    for name in different:
        print(f"    - {name}: simulator {simulator['checks'][name]['status']}, phone {phone['checks'][name]['status']}")
    return not different


def main():
    options = sys.argv[1:]
    if set(options) - {"--phone", "--window"}:
        sys.exit(__doc__)
    env, problem = check.gradle_env()
    if problem:
        sys.exit(f"NOT RUN  {problem}")
    sdk, process = sdk_folder(env), None
    on_phone = "--phone" in options
    if on_phone:
        device = connected_phone(sdk)
        build(env)
    else:
        with ThreadPoolExecutor() as pool:
            building = pool.submit(build, env)
            device, process = boot(sdk, "--window" in options)
    try:
        if not on_phone:
            building.result()
        for apk in APKS:
            # adb writes the reason for a failure to stderr
            installed = subprocess.run([device.adb, "-s", device.serial, "install", "-r", "-g", "-t", apk],
                                       capture_output=True, text=True, timeout=180)
            if "Success" not in installed.stdout:
                sys.exit(f"{apk.name} could not be installed: {(installed.stdout + installed.stderr).strip()}")
        name = f"{device.shell('getprop ro.product.model')}, Android {device.shell('getprop ro.build.version.release')}"
        print(f"{'Phone' if on_phone else 'Simulated Pixel 8'}: {name}, app version {version()}")
        with device:
            report = {"device": name, "version": version(), "checks": run_checks(device)}
    finally:
        if on_phone:
            device.run("uninstall", TEST_ID)
        if process:
            device.run("emu", "kill")
            try:
                process.wait(30)
            except subprocess.TimeoutExpired:
                process.terminate()
    (OUT / f"{'phone' if on_phone else 'simulator'}.json").write_text(json.dumps(report, indent=2))
    print(f"Screenshots: {check.rel(OUT / ('phone' if on_phone else 'simulator'))}/")
    ok = all(c["status"] != "FAIL" for c in report["checks"].values())
    if on_phone:
        ok = compare(report) and ok
        print(f"\nStill to check by eye:\n{BY_EYE}")
    else:
        print("\nNEXT: a real Pixel 8. The simulator has no ARCore depth and a made-up camera. Connect the phone and run\n"
              f"    python3 scripts/device_check.py --phone\nThen check by eye:\n{BY_EYE}")
    sys.exit(0 if ok else 1)


if __name__ == "__main__":
    main()
