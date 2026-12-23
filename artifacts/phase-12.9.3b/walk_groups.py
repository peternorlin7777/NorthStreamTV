"""Fas 12.9.3B: walk the group column with the D-pad at a text scale and photograph each stop."""
import re
import subprocess
import sys
import time

sys.path.insert(0, "/workspace/chats/4a15090805ccd3ef8c08d65d/artifacts/phase-12.9.2/tools")
import probe_x as p  # noqa: E402

SERIAL = sys.argv[1] if len(sys.argv) > 1 else "emulator-5556"
SCALE = sys.argv[2] if len(sys.argv) > 2 else "1.0"
TAG = sys.argv[3] if len(sys.argv) > 3 else "1920"
DOWN_STEPS = int(sys.argv[4]) if len(sys.argv) > 4 else 9
SHOT_DIR = "/workspace/chats/4a15090805ccd3ef8c08d65d/artifacts/phase-12.9.3b/screens"

p.S = SERIAL
p.ADB = ["adb", "-s", SERIAL]


def focused():
    xml = p.dump()
    nodes = re.findall(r"<node[^>]*focused=\"true\"[^>]*>", xml)
    out = []
    for node in nodes:
        text = re.search(r'text="([^"]*)"', node)
        bounds = re.search(r'bounds="(\[[0-9,]+\]\[[0-9,]+\])"', node)
        out.append(((text.group(1) if text else ""), (bounds.group(1) if bounds else "")))
    return out


def shot(name):
    data = subprocess.run(
        ["adb", "-s", SERIAL, "exec-out", "screencap", "-p"], capture_output=True
    ).stdout
    path = f"{SHOT_DIR}/{TAG}-{SCALE}-{name}.png"
    with open(path, "wb") as handle:
        handle.write(data)
    return path


p.sh("shell", "settings put system font_scale " + SCALE)
time.sleep(2)
p.sh("shell", "am force-stop com.northstream.tv")
p.sh("shell", "am start -n com.northstream.tv/.MainActivity")
time.sleep(9)

card = p.find_bounds(p.dump(), text="tvtest · http://10.0.2.2:8089")
if card is None:
    print("no profile card; texts:", re.findall(r'text="([^"]*)"', p.dump())[:8])
    sys.exit(1)
p.tap(card)
time.sleep(7)
if "Go to Live TV" in p.dump():
    p.tap(p.find_bounds(p.dump(), text="Go to Live TV"))
    time.sleep(5)

print("live pane:", "live" if "Live TV" in p.dump() else "MISSING")
shot("live")

field = p.find_bounds(p.dump(), text="Filter groups…")
if field is None:
    print("filter field is not on screen")
    shot("nofilter")
    sys.exit(2)
p.tap(field)
time.sleep(1.5)
print("filter focused:", focused())
shot("filter")

for step in range(1, DOWN_STEPS + 1):
    p.sh("shell", "input keyevent 20")  # DPAD_DOWN
    time.sleep(0.9)
    print("down", step, focused())
    shot("down%02d" % step)
