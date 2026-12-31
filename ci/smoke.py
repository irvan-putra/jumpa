"""Synthetic-data smoke test for jumpa on an emulator.

Drives the real UI over adb and saves screenshots into ci/shots. Covers the
demo people list, a person detail with affiliation history, notes and
promises, adding a person through its dialog, archive and restore, and the
demo-mode toggle. The contact picker is a system UI and is not driven here.
"""
import re, subprocess, sys, time
import xml.etree.ElementTree as ET

PKG = "com.vanipy.jumpa"
OUT = "ci/shots"
subprocess.run(["mkdir", "-p", OUT])


def adb(*a, **k):
    return subprocess.run(["adb", *a], capture_output=True, **k)


def shot(name):
    time.sleep(1.0)
    data = adb("exec-out", "screencap", "-p").stdout
    open(f"{OUT}/{name}.png", "wb").write(data)


def settle(seconds=10):
    # uiautomator refuses to dump while the screen keeps changing: it gives up
    # with "could not get idle state" and writes no XML. Two identical frames
    # in a row mean the window has stopped moving, so the dump has a still
    # screen to read. A loaded runner is the case this exists for; a still
    # screen costs one extra screenshot.
    last = None
    for _ in range(seconds):
        frame = adb("exec-out", "screencap", "-p").stdout
        if frame and frame == last:
            return True
        last = frame
        time.sleep(1)
    return False


def nodes():
    settle()
    last = ""
    for attempt in range(15):
        adb("shell", "rm", "-f", "/sdcard/ui.xml")
        dump = adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
        raw = adb("exec-out", "cat", "/sdcard/ui.xml")
        xml = raw.stdout.decode("utf-8", "replace")
        try:
            if dump.returncode or raw.returncode:
                raise ET.ParseError("UI dump command failed")
            result = [n.attrib for n in ET.fromstring(xml).iter("node")]
            if any("Pixel Launcher isn't responding" in n.get("text", "") for n in result):
                wait = next((n for n in result if n.get("text") == "Wait"), None)
                if wait:
                    x, y = center(wait["bounds"])
                    adb("shell", "input", "tap", str(x), str(y))
                    time.sleep(1)
                    continue
            return result
        except ET.ParseError:
            last = repr(xml) + dump.stdout.decode("utf-8", "replace") + dump.stderr.decode("utf-8", "replace")
            # A sleeping display makes the bridge return a null root node and no XML at all.
            # Wake it and read again: the screen state is the fault, not the assertion.
            if "null root node" in last or "No such file" in last:
                adb("shell", "input", "keyevent", "KEYCODE_WAKEUP")
                adb("shell", "svc", "power", "stayon", "true")
            time.sleep(2)
    focus = adb("shell", "dumpsys", "window", "displays").stdout.decode("utf-8", "replace")
    focus = "\n".join(l for l in focus.splitlines() if "mCurrentFocus" in l or "mFocusedApp" in l)
    open(f"{OUT}/ui-dump-failure.txt", "w").write(last + "\n\n--- focused window ---\n" + focus)
    shot("FAILED-ui-dump")
    raise RuntimeError("No valid UIAutomator XML after 15 attempts; raw dump, focused window "
                       "and a screenshot are saved in ci/shots")


def center(b):
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", b)
    x1, y1, x2, y2 = map(int, m.groups())
    return (x1 + x2) // 2, (y1 + y2) // 2


def find(text, exact=False):
    for n in nodes():
        t = ((n.get("text") or "") + " " + (n.get("content-desc") or "")).strip().lower()
        if (t == text.lower()) if exact else (text.lower() in t):
            return n
    return None


def present(text, exact=False):
    return find(text, exact) is not None


def dismiss_anr():
    # on a loaded CI runner the launcher itself can pop an "isn't responding"
    # ANR dialog over the app; tapping Wait keeps the app in front
    ns = nodes()
    if any("isn't responding" in (n.get("text") or "") for n in ns):
        for n in ns:
            if (n.get("text") or "") == "Wait":
                x, y = center(n["bounds"])
                adb("shell", "input", "tap", str(x), str(y))
                time.sleep(1)
                return True
    return False


def tap(text, exact=False, tries=6):
    for _ in range(tries):
        n = find(text, exact)
        if n:
            x, y = center(n["bounds"])
            adb("shell", "input", "tap", str(x), str(y))
            time.sleep(0.8)
            return
        adb("shell", "input", "swipe", "540", "1700", "540", "700", "300")
        time.sleep(1)
    shot("FAILED-" + re.sub(r"\W+", "_", text)[:30])
    print("NOT FOUND:", text)
    sys.exit(1)


def longpress(text, exact=False):
    n = find(text, exact)
    if not n:
        shot("FAILED-lp-" + re.sub(r"\W+", "_", text)[:30])
        print("NOT FOUND (long press):", text)
        sys.exit(1)
    x, y = center(n["bounds"])
    adb("shell", "input", "swipe", str(x), str(y), str(x), str(y), "1200")
    time.sleep(1)


def need(text, exact=False):
    for i in range(6):
        if present(text, exact):
            return
        if i >= 2:
            adb("shell", "input", "swipe", "540", "700", "540", "1800", "300")
        time.sleep(1)
    shot("FAILED-need-" + re.sub(r"\W+", "_", text)[:30])
    print("EXPECTED ON SCREEN:", text)
    sys.exit(1)


def type_text(s):
    time.sleep(1)
    for attempt in range(3):
        if attempt:
            adb("shell", "input", "keyevent", "--longpress", "KEYCODE_CTRL_LEFT", "KEYCODE_A")
            adb("shell", "input", "keyevent", "KEYCODE_DEL")
        adb("shell", "input", "text", s.replace(" ", "%s"))
        # `input text` injects key events and returns before the field has taken all of them, so
        # the read waits for the field instead of sleeping once: on a loaded runner the three
        # attempts at a fixed second each read a half-typed field (run 52990815442).
        for _ in range(20):
            if any(n.get("class") == "android.widget.EditText" and n.get("text") == s
                   for n in nodes()):
                return
            time.sleep(0.5)
    raise AssertionError("text input did not match the intended synthetic fixture")


# fresh start
adb("shell", "pm", "clear", PKG)
adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
# cold emulator starts vary a lot; give the first screen a patient window
for _ in range(40):
    if present("demo people"):
        break
    dismiss_anr()
    time.sleep(2)
else:
    shot("FAILED-launch")
    print("app did not reach the demo list")
    sys.exit(1)

# demo list: banner, seed people, affiliation subtitle
need("demo people")
need("Nadia Kusuma")
need("product designer at PT Maju Bersama")
need("1 promise open")
shot("01-list-demo")

# person detail: affiliation history, note, promise
tap("Nadia Kusuma")
need("companies and organizations")
need("CV Kreatif Nusantara")
need("2021-2022")
need("Met at a design meetup")
need("Send her the accessibility checklist")
shot("02-person-detail")

# link the seeded phone contact through the system picker
tap("link a contact")
time.sleep(2)
shot("03a-contact-picker")
tap("Uji")
time.sleep(2)
need("Uji")
need("linked read-only", exact=False)
need("unlink")
shot("03b-contact-linked")

# unlink again so the stored state stays clean
tap("unlink")
need("link a contact")

# add a promise through the dialog
tap("+ promise")
need("new promise")
tap("what did you promise?")
type_text("Share the meetup slides")
tap("add", exact=True)
need("Share the meetup slides")
shot("03c-promise-added")

# back to list, add a person
adb("shell", "input", "keyevent", "4")
time.sleep(1)
tap("+ person")
need("new person")
tap("name", exact=True)
type_text("Dewi Anggraini")
tap("add", exact=True)
need("Dewi Anggraini")
shot("04-person-added")

# archive her, verify she moves, restore
longpress("Dewi Anggraini")
time.sleep(1)
if present("Dewi Anggraini"):
    print("archived person still on the active list")
    sys.exit(1)
tap("archive", exact=True)
need("Dewi Anggraini")
shot("05-archive")
longpress("Dewi Anggraini")
time.sleep(1)
tap("active", exact=True)
need("Dewi Anggraini")

# demo off: real file is empty and separate
tap("demo: on")
need("no people yet")
if present("Nadia Kusuma"):
    print("demo data leaked into real mode")
    sys.exit(1)
shot("06-real-empty")
tap("demo: off")
need("Nadia Kusuma")

print("jumpa smoke OK")
