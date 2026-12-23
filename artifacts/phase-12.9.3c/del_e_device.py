"""Del E: emulator scenarios for the V3 focus hand-over. Read-only for the app.

Each scenario starts the app fresh, walks to Update now, starts an update, presses one key on
the loading status, and reports the focus before the press, right after it, and when the update
has ended. Usage: python3 del_e_device.py [scenario ...]
"""
import subprocess
import sys
import time

sys.path.insert(0, "artifacts/phase-12.9.3c")
import audit as a  # noqa: E402

ADB = ["adb", "-s", "emulator-5556"]
RAIL_LIVE_Y = 244


def t():
    f = a.focus()
    return (f["label"] or "") if f else ""


def adb(*args):
    subprocess.run(ADB + list(args), capture_output=True)


def fresh_start():
    adb("shell", "am", "force-stop", "com.northstream.tv")
    adb("shell", "am", "start", "-n", "com.northstream.tv/.MainActivity")
    time.sleep(26)


def to_button():
    for _ in range(14):
        f = a.focus()
        if f and f["bounds"][0] < 20 and f["bounds"][1] == RAIL_LIVE_Y:
            break
        if not (f and f["bounds"][0] < 20):
            a.key(a.KEY_LEFT, 0.7)
        else:
            a.key(a.KEY_UP if f["bounds"][1] > RAIL_LIVE_Y else a.KEY_DOWN, 0.6)
    a.key(a.KEY_OK, 2.5)
    a.key(a.KEY_RIGHT, 1.5)
    a.key(a.KEY_DOWN, 0.5)
    a.key(a.KEY_DOWN, 0.5)
    return "Update now" in t()


def run(name, key):
    print("== %s" % name, flush=True)
    fresh_start()
    if not to_button():
        print("   HOPPAD: Update now nåddes inte (%s)" % t(), flush=True)
        return
    print("   1 startfokus: %s" % a.focus_text(), flush=True)
    a.key(a.KEY_OK, 0.4)
    seen = False
    for _ in range(50):
        if "load" in t().lower():
            seen = True
            break
        time.sleep(0.3)
    if not seen:
        print("   HOPPAD: laddningsvyn kom inte", flush=True)
        return
    print("   2 laddningsvyn: %s" % a.focus_text(), flush=True)
    if key is not None:
        a.key(key, 0.8)
        print("   3 efter tangent: %s" % a.focus_text(), flush=True)
    else:
        print("   3 ingen tangent", flush=True)
    for _ in range(90):
        time.sleep(2)
        if "Update now" in t() or "Try again" in t():
            break
    time.sleep(2)
    print("   4 slutligt fokus: %s" % a.focus_text(), flush=True)
    a.shot("i-%s" % name.split()[0].lower())


SCENARIOS = {
    "right": ("RIGHT", a.KEY_RIGHT),
    "down": ("DOWN", a.KEY_DOWN),
    "left": ("LEFT", a.KEY_LEFT),
    "up": ("UP", a.KEY_UP),
    "none": ("INGEN", None),
}

if __name__ == "__main__":
    for arg in sys.argv[1:]:
        name, key = SCENARIOS[arg]
        run(name, key)
    print("KLAR", flush=True)
