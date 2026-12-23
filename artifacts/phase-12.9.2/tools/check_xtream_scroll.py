#!/usr/bin/env python3
"""Phone check: at 2x text, can a finger scroll reach the fields below the fold?"""
import re, subprocess, sys, time
sys.path.insert(0, "/workspace/chats/4a15090805ccd3ef8c08d65d/artifacts/phase-12.9.2/tools")
import probe_x as p

S = "emulator-5558"
p.S = S
p.ADB = ["adb", "-s", S]
SHOTS = "/workspace/chats/4a15090805ccd3ef8c08d65d/artifacts/phase-12.9.2/screens"


def sh(*a):
    return p.sh(*a)


def nodes(xml):
    return re.findall(r"<node[^>]*>", xml)


def bounds_of(tag):
    b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', tag)
    return tuple(int(v) for v in b.groups()) if b else None


def find(xml, needle, exact=False):
    for tag in nodes(xml):
        m = re.search(r' text="([^"]*)"', tag)
        if m and ((m.group(1) == needle) if exact else (needle in m.group(1))):
            return bounds_of(tag)
    return None


def fields(xml):
    return [bounds_of(tag) for tag in nodes(xml) if 'class="android.widget.EditText"' in tag]


def texts(xml):
    return [t for t in re.findall(r'text="([^"]+)"', xml) if t]


def shot(name):
    data = subprocess.run(p.ADB + ["exec-out", "screencap", "-p"], capture_output=True).stdout
    with open("%s/%s.png" % (SHOTS, name), "wb") as f:
        f.write(data)
    print("  screenshot:", name)


sh("shell", "settings put system font_scale 2.0")
sh("shell", "am force-stop com.northstream.tv")
sh("shell", "am start -n com.northstream.tv/.MainActivity")
time.sleep(8)
xml = p.dump()
for _ in range(6):
    if find(xml, "Add Xtream Codes"):
        break
    b = find(xml, "Back to sources")
    if b:
        p.tap(b)
    time.sleep(3)
    xml = p.dump()
p.tap(find(xml, "Add Xtream Codes"))
time.sleep(3)
xml = p.dump()
print("fields before:", fields(xml))
print("password label before:", find(xml, "PASSWORD") is not None)
shot("phone-20x-scroll-before")

# A finger drag on the form's own text area, not on a field and not on the scrim.
anchor = find(xml, "SERVER ADDRESS") or find(xml, "Enter the details")
print("drag from:", anchor)
x = (anchor[0] + anchor[2]) // 2
y = (anchor[1] + anchor[3]) // 2
sh("shell", "input swipe %d %d %d %d 350" % (x, y, x, max(120, y - 420)))
time.sleep(1.5)
xml = p.dump()
print("fields after:", fields(xml))
print("password label after:", find(xml, "PASSWORD") is not None)
print("dialog still up:", find(xml, "Connect", exact=True) is not None)
shot("phone-20x-scroll-after")

# And the row of actions is still there after the scroll.
print("actions:", find(xml, "Cancel", exact=True), find(xml, "Save", exact=True),
      find(xml, "Connect", exact=True))
