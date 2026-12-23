#!/usr/bin/env python3
"""Small UI helper for the 2.3.0 emulator check.

Usage: python3 ui.py <serial> dump | texts | shot <name> | tap <exact text> | key <code>
"""
import re
import subprocess
import sys
import time

SERIAL = sys.argv[1] if len(sys.argv) > 1 else "emulator-5554"
ADB = ["adb", "-s", SERIAL]
SHOTS = "/workspace/chats/4a15090805ccd3ef8c08d65d/artifacts/release-2.3.0-verification"


def sh(*args):
    return subprocess.run(ADB + list(args), capture_output=True, text=True).stdout


def dump():
    for _ in range(10):
        sh("shell", "uiautomator dump /sdcard/ui.xml")
        xml = sh("shell", "cat /sdcard/ui.xml")
        if "<node" in xml:
            return xml
        time.sleep(1)
    return ""


def nodes(xml):
    for m in re.finditer(r"<node[^>]*>", xml):
        tag = m.group(0)
        t = re.search(r' text="([^"]*)"', tag)
        d = re.search(r' content-desc="([^"]*)"', tag)
        b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', tag)
        if not b:
            continue
        yield (t.group(1) if t else ""), (d.group(1) if d else ""), tuple(int(v) for v in b.groups())


def texts(xml):
    return [t for t, _, _ in nodes(xml) if t]


def find(xml, needle, exact=False):
    for t, d, b in nodes(xml):
        for value in (t, d):
            if not value:
                continue
            if (value == needle) if exact else (needle.lower() in value.lower()):
                return b
    return None


def tap(box):
    x, y = (box[0] + box[2]) // 2, (box[1] + box[3]) // 2
    sh("shell", "input tap %d %d" % (x, y))


def key(code):
    sh("shell", "input keyevent %s" % code)


def shot(name):
    data = subprocess.run(ADB + ["exec-out", "screencap", "-p"], capture_output=True).stdout
    path = "%s/%s.png" % (SHOTS, name)
    with open(path, "wb") as f:
        f.write(data)
    print("shot:", path)


if __name__ == "__main__":
    command = sys.argv[2]
    if command == "dump":
        print(dump())
    elif command == "texts":
        for t in texts(dump()):
            print(repr(t))
    elif command == "shot":
        shot(sys.argv[3])
    elif command == "tap":
        xml = dump()
        box = find(xml, sys.argv[3])
        print("box:", box)
        if box:
            tap(box)
    elif command == "key":
        key(sys.argv[3])
