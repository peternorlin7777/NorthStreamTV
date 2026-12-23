#!/usr/bin/env python3
"""Phone check, playback failure: X survives the auto-hide, closes the player, and the
error panel's own buttons still work. Read-only apart from everyday taps."""
import re, subprocess, sys, time
sys.path.insert(0, "/workspace/chats/4a15090805ccd3ef8c08d65d/artifacts/phase-12.9.2/tools")
import probe_x as p

S = "emulator-5558"
p.S = S
p.ADB = ["adb", "-s", S]
SHOTS = "/workspace/chats/4a15090805ccd3ef8c08d65d/artifacts/phase-12.9.2/screens"
X_DESC = "Close playback"


def shot(name):
    data = subprocess.run(p.ADB + ["exec-out", "screencap", "-p"],
                          capture_output=True).stdout
    with open("%s/%s.png" % (SHOTS, name), "wb") as f:
        f.write(data)
    print("screenshot:", name, len(data), "bytes")


def node(xml, desc):
    for m in re.finditer(r"<node[^>]*>", xml):
        tag = m.group(0)
        if 'content-desc="%s"' % desc in tag:
            b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', tag)
            cl = re.search(r'clickable="(\w+)"', tag)
            return (tuple(int(v) for v in b.groups()) if b else None,
                    cl.group(1) if cl else "?")
    return None, None


def wait_for(texts, timeout):
    end = time.time() + timeout
    while time.time() < end:
        xml = p.dump()
        for t in texts:
            b = p.find_bounds(xml, text=t)
            if b:
                return t, b, xml
        time.sleep(1.5)
    return None, None, p.dump()


# The saved check profile serves one channel, "Dead Stream", whose URL refuses the
# connection, so the player always ends on the failure panel.
p.sh("shell", "am force-stop com.northstream.tv")
p.sh("shell", "am start -n com.northstream.tv/.MainActivity")
time.sleep(6)

for _ in range(10):
    xml = p.dump()
    if p.find_bounds(xml, text="Playback failed"):
        break
    b = None
    for t in ("Dead Stream", "Back to sources"):
        b = p.find_bounds(xml, text=t)
        if b:
            break
    if b:
        p.tap(b)
    time.sleep(3)

hit, bounds, xml = wait_for(["Playback failed"], 60)
print("failure panel:", hit)
if not hit:
    print("texts seen:", re.findall(r'text="([^"]+)"', xml)[:20])
    sys.exit("no failure panel")

print("error buttons still present:",
      "Try again" if p.find_bounds(xml, text="Try again") else "MISSING",
      "/", "Back" if p.find_bounds(xml, text="Back") else "MISSING")
xb, clickable = node(xml, X_DESC)
print("X right away:", xb, "clickable=", clickable)

# Longer than the 6.5 s auto-hide, with no touches at all.
time.sleep(9)
xml = p.dump()
xb, clickable = node(xml, X_DESC)
print("X after 9 s of failure:", xb, "clickable=", clickable,
      "count=", xml.count('content-desc="%s"' % X_DESC))
print("error buttons after 9 s:",
      p.find_bounds(xml, text="Try again") is not None,
      p.find_bounds(xml, text="Back") is not None)
shot("phone-failure-x-after-9s")

if xb:
    p.sh("shell", "input tap %d %d" % ((xb[0] + xb[2]) // 2, (xb[1] + xb[3]) // 2))
    time.sleep(3)
    xml = p.dump()
    print("X after the tap:", node(xml, X_DESC)[0],
          "player surface gone:", "player_surface" not in xml)
    print("texts after the tap:", re.findall(r'text="([^"]+)"', xml)[:10])
    shot("phone-closed-by-x")
