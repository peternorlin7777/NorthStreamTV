#!/usr/bin/env python3
"""Tiny uiautomator driver for the profile-edit check (phase 10.1)."""
import os
import re
import subprocess
import sys
import xml.etree.ElementTree as ET

ADB = "/workspace/homes/4a15090805ccd3ef8c08d65d/android-sdk/platform-tools/adb"
SERIAL = os.environ.get("SERIAL", "emulator-5554")


def adb(*args, timeout=90):
    return subprocess.run([ADB, "-s", SERIAL, *args], capture_output=True, text=True, timeout=timeout).stdout


def dump():
    adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
    out = adb("shell", "cat", "/sdcard/ui.xml")
    start = out.find("<?xml")
    return ET.fromstring(out[start:]) if start >= 0 else None


def nodes(root):
    for n in root.iter("node"):
        text = (n.get("text") or "").strip()
        desc = (n.get("content-desc") or "").strip()
        if text or desc:
            yield n, text or desc


def bounds(node):
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds") or "")
    x1, y1, x2, y2 = map(int, m.groups())
    return (x1 + x2) // 2, (y1 + y2) // 2


def main():
    cmd = sys.argv[1]
    arg = sys.argv[2] if len(sys.argv) > 2 else ""
    if cmd == "dump":
        root = dump()
        if root is None:
            print("no dump")
            return 1
        for n, t in nodes(root):
            print(f"{t!r:60} {n.get('bounds')} class={n.get('class')} clickable={n.get('clickable')}")
    elif cmd == "tap":
        root = dump()
        hits = [(n, t) for n, t in nodes(root) if arg in t]
        if not hits:
            print("no node containing", arg)
            return 1
        x, y = bounds(hits[0][0])
        adb("shell", "input", "tap", str(x), str(y))
        print("tapped", hits[0][1], x, y)
    elif cmd == "type":
        adb("shell", "input", "text", arg)
        print("typed", arg)
    elif cmd == "taplabel":
        # Some text fields carry no text of their own: tap just under the label.
        root = dump()
        hits = [(n, t) for n, t in nodes(root) if t == arg]
        if not hits:
            print("no node named", arg)
            return 1
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", hits[0][0].get("bounds"))
        x1, y1, x2, y2 = map(int, m.groups())
        adb("shell", "input", "tap", str((x1 + x2) // 2), str(y2 + 55))
        print("tapped under", arg)
    elif cmd == "key":
        adb("shell", "input", "keyevent", arg)
        print("key", arg)
    elif cmd == "ime":
        adb("shell", "input", "keyevent", "111")
        print("ime hidden")
    return 0


if __name__ == "__main__":
    sys.exit(main())
