#!/usr/bin/env python3
"""TV check of the Xtream login form with the remote only.

The emulator's soft keyboard is disabled first, so the DPAD keys reach the form as they do
on a television. Order: focus up/down the fields, right across the action row, OK on Connect
and Save with an empty form (the validation text proves the press), then BACK.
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
    with open("%s/tv-xtream-%s.png" % (SHOTS, name), "wb") as f:
        f.write(data)
    print("  screenshot: tv-xtream-%s.png" % name)


def sh(*a):
    return p.sh(*a)


def key(code, wait=0.9):
    sh("shell", "input keyevent %d" % code)
    time.sleep(wait)


def nodes(xml):
    return re.findall(r"<node[^>]*>", xml)


def texts(xml):
    return [t for t in re.findall(r'text="([^"]+)"', xml) if t]


def bounds_of(tag):
    b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', tag)
    return tuple(int(v) for v in b.groups()) if b else None


def find(xml, needle, attr="text", exact=False):
    for tag in nodes(xml):
        m = re.search(r' %s="([^"]*)"' % attr, tag)
        if not m:
            continue
        v = m.group(1)
        if (v == needle) if exact else (needle.lower() in v.lower()):
            return bounds_of(tag)
    return None


def step(msg):
    print("\n== " + msg)


def open_form():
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
    return p.dump()


step("open the form")
xml = open_form()
print("  title:", find(xml, "Add Xtream Codes", exact=True))
print("  fields present:", all(find(xml, l) for l in ("PROFILE NAME", "SERVER ADDRESS")))
print("  buttons present:", all(find(xml, b, exact=True) for b in ("Cancel", "Save", "Connect")))
shot("1-open")

step("DPAD up from the server field: the profile name field")
key(19)
shot("2-up-name")

step("DPAD down the fields: server, username, password, show password, cancel")
for i in range(1, 6):
    key(20)
    shot("3-down-%d" % i)

step("DPAD right across the action row: Save, Connect")
key(22)
shot("4-right-save")
key(22)
shot("4-right-connect")

step("OK on Connect with an empty form")
key(23, 1.2)
xml = p.dump()
print("  validation text shown:", find(xml, "Enter a server address") is not None)
print("  texts:", texts(xml)[-3:])
shot("5-ok-connect")

step("DPAD left to Save, then OK with an empty form")
key(21)
key(23, 1.2)
xml = p.dump()
print("  validation text shown:", find(xml, "Enter a server address") is not None)
print("  texts:", texts(xml)[-3:])
shot("6-ok-save")

step("BACK closes the form")
key(4, 1.5)
xml = p.dump()
print("  form gone:", find(xml, "Connect", exact=True) is None
      and find(xml, "PROFILE NAME") is None)
print("  texts now:", texts(xml)[:6])
shot("7-back-closed")
