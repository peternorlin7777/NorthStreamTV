#!/usr/bin/env python3
"""Read-only probe: does a tap at coordinate C close the player overlay?

Usage: probe.py <device> <x> <y> <label> [<font_scale>]
Prints a one-line verdict per attempt and saves before/after screenshots.
"""
import os
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

DEV = sys.argv[1]
TX = int(sys.argv[2])
TY = int(sys.argv[3])
LABEL = sys.argv[4]
TAG = sys.argv[5] if len(sys.argv) > 5 else "1x"
OUT = "artifacts/phase-12.9-corrections/hit-test"
os.makedirs(OUT, exist_ok=True)


def sh(cmd):
    return subprocess.run(cmd, shell=True, capture_output=True, text=True).stdout


def dump():
    sh(f"adb -s {DEV} shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1")
    raw = sh(f"adb -s {DEV} shell cat /sdcard/u.xml")
    return ET.fromstring(raw)


def state():
    xml = dump()
    texts = []
    descs = []
    for n in xml.iter("node"):
        t = (n.get("text") or "").strip()
        d = (n.get("content-desc") or "").strip()
        if t:
            texts.append(t)
        if d:
            descs.append(d)
    return {
        "live_header": any("LIVE TV" in t for t in texts),
        "channel_list": any("Nyhetskanalen" in t for t in texts),
        "player_close": any("Close playback" in d for d in descs),
        "dialog": any("Playback failed" in t for t in texts),
        "buffering": any("Buffering" in t for t in texts),
        "home_nav": sum(1 for t in texts if t in ("Home", "Live TV", "Movies", "Series", "Search")),
        "texts": texts,
        "descs": descs,
    }


def shot(name):
    path = f"{OUT}/{name}"
    with open(path, "wb") as fh:
        fh.write(subprocess.run(
            f"adb -s {DEV} exec-out screencap -p",
            shell=True, capture_output=True).stdout)
    return path


def corner_brightness(path):
    try:
        from PIL import Image
    except Exception:
        return None
    im = Image.open(path).convert("RGB")
    px = im.load()
    W, H = im.size
    return max(min(px[x, y]) for y in range(20, 220) for x in range(2100, W))


def back_to_live():
    for _ in range(4):
        st = state()
        if st["live_header"] and st["channel_list"] and not st["player_close"]:
            return True
        sh(f"adb -s {DEV} shell input keyevent KEYCODE_BACK")
        time.sleep(1.5)
    st = state()
    return st["live_header"] and not st["player_close"]


def open_channel():
    xml = dump()
    for n in xml.iter("node"):
        if (n.get("text") or "").strip() == "Nyhetskanalen":
            b = n.get("bounds")
            x0, y0 = b.split("][")[0].strip("[").split(",")
            x1, y1 = b.split("][")[1].strip("]").split(",")
            sh(f"adb -s {DEV} shell input tap {(int(x0)+int(x1))//2} {(int(y0)+int(y1))//2}")
            return True
    return False


if not back_to_live():
    print("FEL: kunde inte återgå till Live-listan")
    sys.exit(1)

if not open_channel():
    print("FEL: hittade ingen kanalrad")
    sys.exit(1)

time.sleep(2.0)
before_shot = shot(f"{TAG}-{LABEL}-before.png")
st_before = state()
bright_before = corner_brightness(before_shot)

sh(f"adb -s {DEV} shell input tap {TX} {TY}")
time.sleep(1.5)
after_shot = shot(f"{TAG}-{LABEL}-after.png")
st_after = state()
bright_after = corner_brightness(after_shot)

closed = (not st_after["player_close"]) and st_after["live_header"]
print(f"[{TAG}] {LABEL}: tryck ({TX},{TY})")
print(f"   före:  X-ljusstyrka={bright_before} close={st_before['player_close']} "
      f"dialog={st_before['dialog']} buffering={st_before['buffering']}")
print(f"   efter: X-ljusstyrka={bright_after} close={st_after['player_close']} "
      f"dialog={st_after['dialog']} live_header={st_after['live_header']}")
print(f"   SLUTSATS: {'spelaren STÄNGDES (X tog träffen)' if closed else 'spelaren är KVAR (träffen gick inte till X)'}")
