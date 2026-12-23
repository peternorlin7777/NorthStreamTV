#!/usr/bin/env python3
"""Phone check: the X must appear when the failure arrives after the overlay has hidden.

1. start normal playback
2. wait >= 9 s without any touch
3. the X is hidden
4. the stream then fails, with no touch in between
5. the X is there as soon as the failure is, and stays past 9 s
6. one named, clickable node; a tap closes the player
"""
import re, subprocess, sys, time
sys.path.insert(0, "/workspace/chats/4a15090805ccd3ef8c08d65d/artifacts/phase-12.9.2/tools")
import probe_x as p

S = "emulator-5558"
p.S = S
p.ADB = ["adb", "-s", S]
SHOTS = "/workspace/chats/4a15090805ccd3ef8c08d65d/artifacts/phase-12.9.2/screens"
X_DESC = "Close playback"


def shot(name):
    data = subprocess.run(p.ADB + ["exec-out", "screencap", "-p"], capture_output=True).stdout
    with open("%s/%s.png" % (SHOTS, name), "wb") as f:
        f.write(data)
    print("screenshot:", name, len(data), "bytes")


def x_node(xml):
    for tag in re.findall(r"<node[^>]*>", xml):
        if 'content-desc="%s"' % X_DESC in tag:
            b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', tag)
            c = re.search(r'clickable="(\w+)"', tag)
            return (tuple(int(v) for v in b.groups()) if b else None,
                    c.group(1) if c else "?")
    return None, None


# --- 1. start normal playback ------------------------------------------------
p.sh("shell", "am force-stop com.northstream.tv")
p.sh("shell", "am start -n com.northstream.tv/.MainActivity")
time.sleep(6)
xml = p.dump()
print("app texts:", [t for t in re.findall(r'text="([^"]+)"', xml) if t][:8])

channel = None
for _ in range(12):
    xml = p.dump()
    channel = p.find_bounds(xml, text="Slow Stream")
    if channel:
        break
    back = p.find_bounds(xml, text="Back to sources")
    if back:
        p.tap(back)
    time.sleep(2)
if not channel:
    sys.exit("no channel found")
p.tap(channel)
opened = time.time()
print("channel tapped")

# --- 2./3. no touch; the normal auto-hide runs out ---------------------------
xml = ""
for _ in range(20):
    xml = p.dump()
    if p.find_bounds(xml, desc=X_DESC):
        break
    time.sleep(0.4)
print("player up, X visible at t=%.1fs: %s" % (time.time() - opened,
                                               p.find_bounds(xml, desc=X_DESC) is not None))

while time.time() - opened < 10:
    time.sleep(0.5)
xml = p.dump()
idle_x, idle_click = x_node(xml)
print("t=%.1fs idle X nodes: %d bounds: %s clickable=%s"
      % (time.time() - opened, xml.count('content-desc="%s"' % X_DESC), idle_x, idle_click))
print("error seen at this point:", p.find_bounds(xml, text="Playback failed") is not None)
shot("phone-delayed-1-x-hidden")

# --- 4./5. poll until the failure shows up; the X must be there at once ------
first = None
start = time.time()
while time.time() - start < 90:
    xml = p.dump()
    if p.find_bounds(xml, text="Playback failed"):
        first = xml
        print("failure appeared at t=%.1fs" % (time.time() - opened))
        break
    time.sleep(0.5)
if first is None:
    sys.exit("no failure panel")
xb, click = x_node(first)
print("in the first failure dump: X count=%d bounds=%s clickable=%s"
      % (first.count('content-desc="%s"' % X_DESC), xb, click))
print("first failure texts:", [t for t in re.findall(r'text="([^"]+)"', first) if t][:6])
shot("phone-delayed-2-failure-first")

time.sleep(10)
xml = p.dump()
xb, click = x_node(xml)
print("after 10 s more: X count=%d bounds=%s clickable=%s"
      % (xml.count('content-desc="%s"' % X_DESC), xb, click))
print("error still up:", p.find_bounds(xml, text="Playback failed") is not None)
shot("phone-delayed-3-x-after-10s")

# --- 6. one named clickable node; a tap closes the player --------------------
if xb:
    p.sh("shell", "input tap %d %d" % ((xb[0] + xb[2]) // 2, (xb[1] + xb[3]) // 2))
    time.sleep(3)
    xml = p.dump()
    print("after the tap: X nodes=%d player surface gone=%s"
          % (xml.count('content-desc="%s"' % X_DESC), "player_surface" not in xml))
    print("texts after the tap:", [t for t in re.findall(r'text="([^"]+)"', xml) if t][:8])
