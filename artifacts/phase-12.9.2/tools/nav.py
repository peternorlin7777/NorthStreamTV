#!/usr/bin/env python3
"""Robust navigation helper: dumps, finds a node by text/desc, taps it, waits."""
import re, subprocess, sys, time

S = "emulator-5554"
ADB = ["adb", "-s", S]

def sh(*args):
    return subprocess.run(ADB + list(args), capture_output=True, text=True).stdout

def dump(retries=8):
    for _ in range(retries):
        sh("shell", "uiautomator dump /sdcard/nav.xml")
        xml = sh("shell", "cat /sdcard/nav.xml")
        if "<node" in xml:
            return xml
        time.sleep(1)
    return ""

def find(xml, text=None, desc=None):
    for m in re.finditer(r"<node[^>]*>", xml):
        tag = m.group(0)
        t = re.search(r' text="([^"]*)"', tag)
        d = re.search(r' content-desc="([^"]*)"', tag)
        b = re.search(r' bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', tag)
        if not b:
            continue
        if text is not None and (t is None or t.group(1) != text):
            continue
        if desc is not None and (d is None or d.group(1) != desc):
            continue
        x1, y1, x2, y2 = (int(v) for v in b.groups())
        return (x1, y1, x2, y2)
    return None

def wait_for(text=None, desc=None, timeout=40):
    end = time.time() + timeout
    while time.time() < end:
        xml = dump()
        b = find(xml, text=text, desc=desc)
        if b:
            return b
        time.sleep(1.5)
    return None

def tap_box(b):
    sh("shell", "input tap %d %d" % ((b[0] + b[2]) // 2, (b[1] + b[3]) // 2))

def open_player():
    sh("shell", "am force-stop com.northstream.tv")
    sh("shell", "am start -n com.northstream.tv/.MainActivity")
    b = wait_for(text="M3U playlist")
    if not b:
        print("profilsidan hittades inte")
        return False
    tap_box(b)
    b = wait_for(text="Lokal demo")
    if not b:
        print("kanallistan hittades inte")
        return False
    tap_box(b)
    b = wait_for(desc="Close playback", timeout=40)
    if not b:
        print("spelaren hittades inte")
        return False
    return True

def overlay_dump():
    """Taps the picture to show the overlay and dumps while it is up."""
    for _ in range(6):
        sh("shell", "input tap 1000 400; uiautomator dump /sdcard/ov.xml")
        xml = sh("shell", "cat /sdcard/ov.xml")
        if find(xml, desc="Close playback") and find(xml, text="LIVE"):
            return xml
        time.sleep(1)
    return xml

if __name__ == "__main__":
    if open_player():
        xml = overlay_dump()
        for m in re.finditer(r"<node[^>]*>", xml):
            tag = m.group(0)
            t = re.search(r' text="([^"]*)"', tag)
            d = re.search(r' content-desc="([^"]*)"', tag)
            c = re.search(r' clickable="([^"]*)"', tag)
            b = re.search(r' bounds="([^"]*)"', tag)
            if (t and t.group(1)) or (d and d.group(1)):
                print(b.group(1), "clickable=" + (c.group(1) if c else "?"),
                      repr((t.group(1) if t else "")[:18]), repr((d.group(1) if d else "")[:20]))
