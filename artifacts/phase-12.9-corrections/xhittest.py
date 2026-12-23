#!/usr/bin/env python3
"""Read-only hit test for the player's X button in landscape.

Run: xhittest.py <device> <scale 1x|2x> <label> <x> <y> [<x> <y> ...]
Each attempt: go to Live list, open a channel, confirm the player is up,
tap the given point, then classify the screen as player-open or player-closed.
"""
import os
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

from PIL import Image

DEV = sys.argv[1]
SCALE = sys.argv[2]
LABEL = sys.argv[3]
POINTS = [(int(sys.argv[i]), int(sys.argv[i + 1])) for i in range(4, len(sys.argv), 2)]
OUT = "artifacts/phase-12.9-corrections/hit-test"
os.makedirs(OUT, exist_ok=True)


def sh(cmd):
    return subprocess.run(cmd, shell=True, capture_output=True, text=True).stdout


def dump():
    sh(f"adb -s {DEV} shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1")
    return ET.fromstring(sh(f"adb -s {DEV} shell cat /sdcard/u.xml"))


def texts():
    xml = dump()
    out = []
    for n in xml.iter("node"):
        t = (n.get("text") or "").strip()
        d = (n.get("content-desc") or "").strip()
        out.append((t, d, n.get("bounds")))
    return out


def screen_metric(name):
    path = f"{OUT}/{name}.png"
    with open(path, "wb") as fh:
        fh.write(subprocess.run(f"adb -s {DEV} exec-out screencap -p",
                                shell=True, capture_output=True).stdout)
    im = Image.open(path).convert("L")
    px = im.get_flattened_data() if hasattr(im, "get_flattened_data") else im.getdata()
    px = list(px)
    return sum(1 for v in px if v > 70) / len(px) * 100, path


def tap_text(needle):
    for t, d, b in texts():
        if needle.lower() in (t + d).lower() and b and b != "[0,0][0,0]":
            x0, y0 = b.split("][")[0].strip("[").split(",")
            x1, y1 = b.split("][")[1].strip("]").split(",")
            sh(f"adb -s {DEV} shell input tap {(int(x0)+int(x1))//2} {(int(y0)+int(y1))//2}")
            return True
    return False


def go_to_live():
    for _ in range(6):
        t = texts()
        flat = [x[0] + x[1] for x in t]
        if any("LIVE TV" in s for s in flat) and not any("Close playback" in s for s in flat):
            return True
        if any("Live TV" == s.strip() for s in flat) and any("Home" == s.strip() for s in flat):
            tap_text("Live TV")
            time.sleep(2.0)
            continue
        sh(f"adb -s {DEV} shell input keyevent KEYCODE_BACK")
        time.sleep(1.0)
    return False


def open_channel():
    return tap_text("Nyhetskanalen")


if not go_to_live():
    sh(f"adb -s {DEV} shell am start -n com.northstream.tv/.MainActivity")
    time.sleep(3)
    go_to_live()

live_metric, _ = screen_metric(f"{SCALE}-{LABEL}-live-reference")
print(f"[{SCALE}] {LABEL}: kalibrering Live-lista = {live_metric:.2f}% ljusa pixlar")

for (px, py) in POINTS:
    if not go_to_live():
        print("  hoppar över: kunde inte nå Live-listan")
        continue
    if not open_channel():
        print("  hoppar över: ingen kanalrad")
        continue
    time.sleep(1.1)
    player_metric, _ = screen_metric(f"{SCALE}-{LABEL}-{px}-{py}-before")
    sh(f"adb -s {DEV} shell input tap {px} {py}")
    time.sleep(0.9)
    after_metric, after_path = screen_metric(f"{SCALE}-{LABEL}-{px}-{py}-after")
    opened = player_metric < live_metric / 2
    closed = after_metric > live_metric / 2
    verdict = ("STÄNGDE spelaren -> träffen gick till X" if closed
               else "spelaren KVAR -> träffen gick inte till X")
    print(f"  tryck ({px},{py}): före={player_metric:.2f}% efter={after_metric:.2f}% "
          f"(player uppe={opened}) -> {verdict}")
    sh(f"adb -s {DEV} shell input keyevent KEYCODE_BACK")
    time.sleep(1.2)
