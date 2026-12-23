#!/usr/bin/env python3
"""Small TV helper: open the check source, send remote keys, dump text and screenshot.

Usage: tv_probe.py open            -> open the saved check profile and show the live pane
       tv_probe.py key 20 20 22    -> send key events, screenshot after each
       tv_probe.py shot NAME       -> screenshot to phase-12.9.3/screens/NAME.png
       tv_probe.py dump            -> print the texts on screen
"""
import re, subprocess, sys, time
sys.path.insert(0, "/workspace/chats/4a15090805ccd3ef8c08d65d/artifacts/phase-12.9.2/tools")
import probe_x as p

S = "emulator-5556"
p.S = S
p.ADB = ["adb", "-s", S]
SHOTS = "/workspace/chats/4a15090805ccd3ef8c08d65d/artifacts/phase-12.9.3/screens"

KEYS = {"up": 19, "down": 20, "left": 21, "right": 22, "ok": 23, "back": 4,
        "enter": 66, "chup": 166, "chdown": 167}


def sh(*a):
    return p.sh(*a)


def shot(name):
    data = subprocess.run(p.ADB + ["exec-out", "screencap", "-p"], capture_output=True).stdout
    with open("%s/%s.png" % (SHOTS, name), "wb") as f:
        f.write(data)
    print("shot:", name)


def texts(xml):
    return [t for t in re.findall(r'text="([^"]+)"', xml) if t]


def find(xml, needle, exact=False):
    for tag in re.findall(r"<node[^>]*>", xml):
        m = re.search(r' text="([^"]*)"', tag)
        if m and ((m.group(1) == needle) if exact else (needle in m.group(1))):
            b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', tag)
            return tuple(int(v) for v in b.groups()) if b else None
    return None


def key(k, wait=1.0):
    sh("shell", "input keyevent %d" % KEYS.get(k, k))
    time.sleep(wait)


def open_source():
    sh("shell", "am force-stop com.northstream.tv")
    sh("shell", "am start -n com.northstream.tv/.MainActivity")
    time.sleep(8)
    for _ in range(10):
        xml = p.dump()
        b = find(xml, "10.0.2.2:8090/fail.m3u")
        if b:
            for _ in range(6):
                key("down", 0.5)
            key("ok", 3)
            return p.dump()
        key("down", 0.5)
    return p.dump()


def open_xtream():
    sh("shell", "am force-stop com.northstream.tv")
    sh("shell", "am start -n com.northstream.tv/.MainActivity")
    time.sleep(8)
    # The sources list is the start; a screen left open in the last run goes back first.
    for _ in range(3):
        xml = p.dump()
        if find(xml, "Add Xtream Codes"):
            break
        key("back", 2)
    xml = p.dump()
    print("sources screen:", find(xml, "Add Xtream Codes") is not None)
    for _ in range(12):
        xml = p.dump()
        if find(xml, "tvtest ·"):
            break
        key("down", 1.0)
    key("ok", 4)
    return p.dump()


if __name__ == "__main__":
    cmd = sys.argv[1] if len(sys.argv) > 1 else "dump"
    if cmd == "openxtream":
        xml = open_xtream()
        print("texts:", texts(xml)[:30])
    elif cmd == "open":
        xml = open_source()
        print("texts:", texts(xml)[:20])
    elif cmd == "key":
        for k in sys.argv[2:]:
            key(k)
            shot("key-%s" % k)
    elif cmd == "shot":
        shot(sys.argv[2])
    elif cmd == "dump":
        xml = p.dump()
        print("texts:", texts(xml)[:30])
        print("tags:", re.findall(r'content-desc="([^"]+)"', xml)[:10])
