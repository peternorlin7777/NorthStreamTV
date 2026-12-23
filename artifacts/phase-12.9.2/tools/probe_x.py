#!/usr/bin/env python3
"""Dump the close button's node path on a given emulator (read-only on the device)."""
import re, subprocess, sys, time, xml.etree.ElementTree as ET

S = sys.argv[1] if len(sys.argv) > 1 else "emulator-5558"
ADB = ["adb", "-s", S]

def sh(*a):
    return subprocess.run(ADB + list(a), capture_output=True, text=True).stdout

def dump():
    for _ in range(10):
        sh("shell", "uiautomator dump /sdcard/p.xml")
        x = sh("shell", "cat /sdcard/p.xml")
        if "<node" in x:
            return x
        time.sleep(1)
    return ""

def find_bounds(xml, text=None, desc=None):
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
        return tuple(int(v) for v in b.groups())
    return None

def tap(b):
    sh("shell", "input tap %d %d" % ((b[0]+b[2])//2, (b[1]+b[3])//2))

def wait(text=None, desc=None, timeout=40):
    end = time.time() + timeout
    while time.time() < end:
        x = dump()
        b = find_bounds(x, text=text, desc=desc)
        if b:
            return b
        time.sleep(1.5)
    return None

def open_player():
    sh("shell", "am force-stop com.northstream.tv")
    sh("shell", "am start -n com.northstream.tv/.MainActivity")
    time.sleep(5)
    for _ in range(10):
        xml = dump()
        if find_bounds(xml, desc="Close playback"):
            return True
        for text in ("Back to sources", "Open demo channels", "Big Buck Bunny (Mux)", "‹ Back"):
            b = find_bounds(xml, text=text)
            if b:
                tap(b)
                time.sleep(3)
                break
        else:
            time.sleep(2)
    print("player not reached")
    return False

def show(xml, needle="Close playback"):
    root = ET.fromstring(xml)
    parent = {c: p for p in root.iter() for c in p}
    found = False
    for n in root.iter("node"):
        d = n.get("content-desc", "")
        if needle in d:
            found = True
            chain = []
            cur = n
            while cur is not None:
                chain.append(
                    "cls=%s clickable=%s focusable=%s desc=%r bounds=%s"
                    % (cur.get("class"), cur.get("clickable"), cur.get("focusable"),
                       cur.get("content-desc", ""), cur.get("bounds"))
                )
                cur = parent.get(cur)
            print("---- node with %r" % needle)
            for line in reversed(chain):
                print("   ", line)
    if not found:
        print("no node with %r" % needle)

if __name__ == "__main__":
    if open_player():
        # overlay auto-hides; tap the picture and dump while it is up
        xml = ""
        for _ in range(8):
            sh("shell", "input tap 1000 400; uiautomator dump /sdcard/p.xml")
            xml = sh("shell", "cat /sdcard/p.xml")
            if find_bounds(xml, desc="Close playback"):
                break
            time.sleep(1)
        show(xml)
        print(subprocess.run(ADB + ["shell", "dumpsys window displays | grep -m1 'init=.*cur='"],
                             capture_output=True, text=True).stdout.strip())
