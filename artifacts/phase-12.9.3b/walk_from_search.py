"""Fas 12.9.3B: walk the group column from the channel search field with the D-pad."""
import re
import subprocess
import sys
import time

sys.path.insert(0, "/workspace/chats/4a15090805ccd3ef8c08d65d/artifacts/phase-12.9.2/tools")
import probe_x as p  # noqa: E402

SERIAL = sys.argv[1]
SCALE = sys.argv[2]
TAG = sys.argv[3]
STEPS = int(sys.argv[4]) if len(sys.argv) > 4 else 12
SHOT_DIR = "/workspace/chats/4a15090805ccd3ef8c08d65d/artifacts/phase-12.9.3b/screens"

p.S = SERIAL
p.ADB = ["adb", "-s", SERIAL]


def focused():
    xml = p.dump()
    out = []
    for node in re.findall(r"<node[^>]*focused=\"true\"[^>]*>", xml):
        bounds = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
        out.append(tuple(int(v) for v in bounds.groups()) if bounds else None)
    return out


def shot(name):
    data = subprocess.run(
        ["adb", "-s", SERIAL, "exec-out", "screencap", "-p"], capture_output=True
    ).stdout
    with open(f"{SHOT_DIR}/{TAG}-{SCALE}-{name}.png", "wb") as handle:
        handle.write(data)


p.sh("shell", "settings put system font_scale " + SCALE)
time.sleep(2)
p.sh("shell", "am force-stop com.northstream.tv")
p.sh("shell", "am start -n com.northstream.tv/.MainActivity")
time.sleep(9)

p.tap(p.find_bounds(p.dump(), text="tvtest · http://10.0.2.2:8089"))
time.sleep(7)
if "Go to Live TV" in p.dump():
    p.tap(p.find_bounds(p.dump(), text="Go to Live TV"))
    time.sleep(5)

search = p.find_bounds(p.dump(), text="Search channel…")
print("search field:", search)
if search is None:
    sys.exit("search field is not on screen")
p.tap(search)
time.sleep(1.5)
print("start:", focused())

for step in range(1, STEPS + 1):
    p.sh("shell", "input keyevent 20")
    time.sleep(0.9)
    print("down", step, focused())
    shot("walk%02d" % step)
