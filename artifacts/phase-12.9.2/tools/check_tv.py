#!/usr/bin/env python3
"""TV check, playback failure: X node and remote focus stay as before.

Starts the check M3U (one channel whose stream refuses) on the television AVD,
opens the channel, and reports the failure panel, the X node, the focused node,
and what DPAD centre and remote back do.
"""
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


def all_nodes(xml):
    return re.findall(r"<node[^>]*>", xml)


def node_with(xml, needle, attr="content-desc"):
    for tag in all_nodes(xml):
        m = re.search(r'%s="([^"]*)"' % attr, tag)
        if m and needle in m.group(1):
            b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', tag)
            return tag.strip("<node ").rstrip(">"), tuple(int(v) for v in b.groups()) if b else None
    return None, None


def focused(xml):
    out = []
    for tag in all_nodes(xml):
        if 'focused="true"' in tag:
            d = re.search(r'content-desc="([^"]*)"', tag)
            t = re.search(r' text="([^"]*)"', tag)
            out.append(d.group(1) if d and d.group(1) else (t.group(1) if t else "?"))
    return out


def tap(desc_or_text, by="text", timeout=30):
    end = time.time() + timeout
    while time.time() < end:
        xml = p.dump()
        b = p.find_bounds(xml, **({by: desc_or_text}))
        if b:
            p.tap(b)
            return True
        time.sleep(1.5)
    return False


# Add the check M3U as a source (the television had no source that fails).
if tap("Add M3U/M3U8"):
    time.sleep(2)
xml = p.dump()
fields = [re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', tag)
          for tag in all_nodes(xml) if 'class="android.widget.EditText"' in tag]
fields = [tuple(int(v) for v in m.groups()) for m in fields if m]
print("text fields:", fields)
fb = fields[1] if len(fields) > 1 else (fields[0] if fields else None)
print("url field bounds:", fb)
if not fb:
    print("no M3U dialog; texts:", re.findall(r'text="([^"]+)"', xml)[:15])
    sys.exit("cannot add source")
p.tap(fb)
time.sleep(1)
p.sh("shell", "input text 'http://10.0.2.2:8090/fail.m3u'")
time.sleep(2)
if not tap("Save"):
    p.sh("shell", "input keyevent 111")  # escape a soft keyboard, then try again
    time.sleep(1)
    tap("Save")

# The new source loads one channel.
for _ in range(15):
    xml = p.dump()
    b = p.find_bounds(xml, text="Dead Stream")
    if b:
        p.tap(b)
        break
    if p.find_bounds(xml, text="Back to sources"):
        p.sh("shell", "input keyevent 4")
    time.sleep(2)

hit = None
for _ in range(30):
    xml = p.dump()
    if p.find_bounds(xml, text="Playback failed"):
        hit = xml
        break
    time.sleep(2)
print("failure panel:", hit is not None)
if hit:
    x, xb = node_with(hit, "Close playback")
    print("X node:", xb, "focusable in node:", x is not None and 'focusable="true"' in x)
    print("focused while the error is up:", focused(hit))
    r = p.find_bounds(hit, text="Try again")
    print("retry bounds:", r)
    print("back bounds:", p.find_bounds(hit, text="Back"))
    time.sleep(9)
    xml = p.dump()
    print("X after 9 s:", node_with(xml, "Close playback")[1])
    shot("tv-failure-after-9s")
    # DPAD centre on the focused retry button: the new attempt fails again.
    p.sh("shell", "input keyevent 23")
    time.sleep(1.2)
    mid = p.dump()
    print("panel left the failure state after DPAD centre:",
          p.find_bounds(mid, text="Playback failed") is None)
    time.sleep(3)
    # Remote back closes the player, as before.
    p.sh("shell", "input keyevent 4")
    time.sleep(3)
    xml = p.dump()
    print("player closed by remote back:", "player_surface" not in xml
          and node_with(xml, "Close playback")[1] is None)
