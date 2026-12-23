#!/usr/bin/env python3
"""TV check: open the focused check source with the remote, start its channel, inspect the panel."""
import re, subprocess, sys, time
sys.path.insert(0, "/workspace/chats/4a15090805ccd3ef8c08d65d/artifacts/phase-12.9.2/tools")
import probe_x as p

S = "emulator-5556"
p.S = S
p.ADB = ["adb", "-s", S]
SHOTS = "/workspace/chats/4a15090805ccd3ef8c08d65d/artifacts/phase-12.9.2/screens"


def shot(name):
    data = subprocess.run(p.ADB + ["exec-out", "screencap", "-p"], capture_output=True).stdout
    with open("%s/%s.png" % (SHOTS, name), "wb") as f:
        f.write(data)
    print("screenshot:", name, len(data), "bytes")


def nodes(xml):
    return re.findall(r"<node[^>]*>", xml)


def find(xml, needle, attr="content-desc"):
    for tag in nodes(xml):
        m = re.search(r'%s="([^"]*)"' % attr, tag)
        if m and needle in m.group(1):
            b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', tag)
            return (b.group(0) if b else None,
                    dict(re.findall(r'([\w-]+)="([^"]*)"', tag)))
    return None, None


def focused(xml):
    out = []
    for tag in nodes(xml):
        if 'focused="true"' in tag:
            d = re.search(r'content-desc="([^"]*)"', tag)
            t = re.search(r' text="([^"]*)"', tag)
            out.append(d.group(1) if d and d.group(1) else (t.group(1) if t else "?"))
    return out


# The check source's card holds the focus after scrolling to it.
p.sh("shell", "input keyevent 23")
time.sleep(5)
xml = p.dump()
print("library texts:", [t for t in re.findall(r'text="([^"]+)"', xml) if t][:10])

for _ in range(15):
    xml = p.dump()
    b = p.find_bounds(xml, text="Dead Stream")
    if b:
        p.tap(b)
        break
    p.sh("shell", "input keyevent 23")
    time.sleep(3)

xml = ""
for _ in range(30):
    xml = p.dump()
    if p.find_bounds(xml, text="Playback failed"):
        break
    time.sleep(2)
ok = p.find_bounds(xml, text="Playback failed") is not None
print("failure panel:", ok)
print("panel texts:", [t for t in re.findall(r'text="([^"]+)"', xml) if t][:8])
xb, attrs = find(xml, "Close playback")
print("X node:", xb, "count:", xml.count('content-desc="Close playback"'))
if attrs:
    print("X clickable=%s focusable=%s" % (attrs.get("clickable"), attrs.get("focusable")))
print("focused while the error is up:", focused(xml))
print("retry node:", find(xml, "Try again", "text")[0])
print("back node:", find(xml, "Back", "text")[0])

if ok:
    time.sleep(9)
    xml = p.dump()
    print("X after 9 s:", find(xml, "Close playback")[0])
    print("focused after 9 s:", focused(xml))
    shot("tv-failure-after-9s")
    p.sh("shell", "input keyevent 23")
    time.sleep(1.5)
    mid = p.dump()
    print("panel left the failure state after DPAD centre:",
          p.find_bounds(mid, text="Playback failed") is None)
    time.sleep(4)
    again = p.dump()
    print("failure back after the retry:", p.find_bounds(again, text="Playback failed") is not None)
    print("focused after the retry:", focused(again))
    p.sh("shell", "input keyevent 4")
    time.sleep(3)
    xml = p.dump()
    print("player closed by remote back:", "player_surface" not in xml
          and find(xml, "Close playback")[0] is None)
    print("texts after back:", [t for t in re.findall(r'text="([^"]+)"', xml) if t][:8])
