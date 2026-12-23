#!/usr/bin/env python3
"""Phase 9.6 measurement harness for NorthStream TV.

Drives the phone emulator through one window/density combination at a time, dumps the UI at each
screen and prints a compact report: every text node with its bounds, plus overflow and clipping
flags. Screenshots are written next to the dumps.

Usage: measure.py <label> <WxH> <dpi> [screenshots 0|1]
"""

import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

ADB = os.path.expanduser("~/android-sdk/platform-tools/adb")
DEVICE = "emulator-5554"
PKG = "com.northstream.tv"
OUT_ROOT = os.path.dirname(os.path.abspath(__file__))

START_BUTTONS = ["Add Xtream Codes", "Add M3U/M3U8", "Open demo channels"]
TABS = ["Hem", "Live-TV", "Filmer", "Serier", "Sök"]
SETTINGS = "Inställningar"


def adb(*args, timeout=120):
    return subprocess.run(
        [ADB, "-s", DEVICE, *args], capture_output=True, text=True, timeout=timeout
    )


def adb_bytes(*args, timeout=180):
    return subprocess.run(
        [ADB, "-s", DEVICE, *args], capture_output=True, timeout=timeout
    ).stdout


def shell(cmd, timeout=120):
    return adb("shell", cmd, timeout=timeout)


def launch():
    shell(f"am force-stop {PKG}")
    shell(f"monkey -p {PKG} -c android.intent.category.LAUNCHER 1")
    time.sleep(6)


def dump(out_dir, name, screenshot=False):
    xml = None
    for _ in range(3):
        shell("uiautomator dump /sdcard/s.xml")
        r = shell("cat /sdcard/s.xml")
        if r.stdout.startswith("<?xml"):
            xml = r.stdout
            break
        time.sleep(1)
    if xml is None:
        return None, None
    with open(os.path.join(out_dir, name + ".xml"), "w", encoding="utf-8") as fh:
        fh.write(xml)
    png = None
    if screenshot:
        png = os.path.join(out_dir, name + ".png")
        with open(png, "wb") as fh:
            fh.write(adb_bytes("exec-out", "screencap", "-p"))
    return xml, png


def nodes(xml):
    root = ET.fromstring(xml)
    out = []
    for node in root.iter("node"):
        b = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds", ""))
        if not b:
            continue
        out.append(
            {
                "text": node.get("text", ""),
                "desc": node.get("content-desc", ""),
                "focused": node.get("focused") == "true",
                "l": int(b.group(1)),
                "t": int(b.group(2)),
                "r": int(b.group(3)),
                "b": int(b.group(4)),
            }
        )
    return out


def tap(node):
    shell(f"input tap {(node['l'] + node['r']) // 2} {(node['t'] + node['b']) // 2}")
    time.sleep(3)


def find(ns, text, bottom_most=False):
    hits = [n for n in ns if n["text"] == text]
    if not hits:
        hits = [n for n in ns if n["desc"] == text]
    if not hits:
        return None
    return max(hits, key=lambda n: n["t"]) if bottom_most else hits[0]


def flags(ns, w, h):
    """Overflow and clipping evidence for one screen."""
    out = []
    for n in ns:
        if n["r"] > w + 1:
            out.append(f"OVERFLOW-RIGHT {n['text'] or n['desc']!r} r={n['r']} > {w}")
        if n["b"] > h + 1:
            out.append(f"OVERFLOW-BOTTOM {n['text'] or n['desc']!r} b={n['b']} > {h}")
        if (n["text"] or n["desc"]) and (n["r"] - n["l"] <= 0 or n["b"] - n["t"] <= 0):
            out.append(f"ZERO-SIZE {n['text'] or n['desc']!r} {n['l']},{n['t']}-{n['r']},{n['b']}")
    return out


def report(ns, w, h, label):
    print(f"  [{label}] flags:")
    fs = flags(ns, w, h)
    for f in fs:
        print("     " + f)
    if not fs:
        print("     none")
    return fs


def main():
    label, size, dpi = sys.argv[1], sys.argv[2], sys.argv[3]
    shots = (len(sys.argv) < 5) or sys.argv[4] == "1"
    w, hgt = (int(x) for x in size.split("x"))
    inset = {"l": 0, "t": 0, "r": w, "b": hgt}

    out_dir = os.path.join(OUT_ROOT, label)
    os.makedirs(out_dir, exist_ok=True)

    shell(f"wm size {size}")
    shell(f"wm density {dpi}")
    time.sleep(2)
    launch()

    print(f"=== {label}: {size} px @ {dpi} dpi")
    print(f"    window: {w / int(dpi) * 160:.0f} x {hgt / int(dpi) * 160:.0f} dp")

    # 1) Start screen.
    xml, _ = dump(out_dir, "01-start", screenshot=False)
    if xml is None:
        print("  start screen dump failed")
        return
    ns = nodes(xml)
    print("  start screen nodes:")
    for n in sorted(ns, key=lambda n: (n["t"], n["l"])):
        if n["text"] or n["desc"]:
            print(f"     {(n['text'] or '<' + n['desc'] + '>')[:52]!r:56} "
                  f"{n['l']},{n['t']} - {n['r']},{n['b']}" +
                  ("  FOCUSED" if n["focused"] else ""))
    report(ns, w, hgt, "start")
    if shots:
        dump(out_dir, "01-start", screenshot=True)

    # 2) D-pad down from the M3U action: does the demo action become focusable?
    shell("input keyevent 20")
    time.sleep(2)
    xml, _ = dump(out_dir, "02-dpad-down", screenshot=False)
    if xml is not None:
        ns2 = nodes(xml)
        foc = [n for n in ns2 if n["focused"]]
        print("  after DPAD_DOWN focused nodes:")
        for n in foc:
            print(f"     {n['text'] or n['desc']!r} {n['l']},{n['t']} - {n['r']},{n['b']}")
        report(ns2, w, hgt, "dpad-down")

    # 3) Open the saved Xtream profile, which lands on the phone workspace with its five tabs.
    # ("Open demo channels" goes to the shared [BrowseScreen] instead, so it is measured apart.)
    profile = find(ns, "QA-panel") or find(ns, "Öppna demokanaler")
    if profile is None:
        shell("input keyevent 23")
    else:
        tap(profile)
    time.sleep(3)
    xml, ns = None, []
    for attempt in range(5):
        xml, _ = dump(out_dir, "03-library-home", screenshot=shots and attempt == 0)
        ns = nodes(xml) if xml else []
        if any(n["text"] in TABS for n in ns):
            break
        time.sleep(3)
    if not ns:
        print("  library dump failed")
        return
    print("  library (home) text nodes:")
    for n in sorted(ns, key=lambda n: (n["t"], n["l"]))[:25]:
        if n["text"] or n["desc"]:
            print(f"     {(n['text'] or '<' + n['desc'] + '>')[:52]!r:56} "
                  f"{n['l']},{n['t']} - {n['r']},{n['b']}")
    report(ns, w, hgt, "library-home")

    # 4) Every tab, and settings.
    for tab in TABS[1:]:
        node = find(nodes(xml) if xml else [], tab, bottom_most=True)
        if node is None:
            print(f"  tab {tab!r} not found on screen")
            continue
        tap(node)
        xml, _ = dump(out_dir, "04-tab-" + tab.replace(" ", "-").lower())
        if xml is None:
            print(f"  tab {tab!r} dump failed")
            continue
        ns = nodes(xml)
        header = [n["text"] for n in ns if n["text"]][:6]
        print(f"  tab {tab!r}: {header}")
        report(ns, w, hgt, "tab-" + tab)
        # Return to Home so the next tab is reached from the same place.
        home = find(nodes(xml), TABS[0], bottom_most=True)
        if home:
            tap(home)
            xml, _ = dump(out_dir, "04-back-home")

    ns = nodes(xml) if xml else []
    gear = find(ns, SETTINGS)
    if gear:
        tap(gear)
        xml, _ = dump(out_dir, "05-settings", screenshot=True if shots else False)
        if xml is not None:
            ns = nodes(xml)
            print("  settings text nodes:")
            for n in sorted(ns, key=lambda n: (n["t"], n["l"]))[:25]:
                if n["text"] or n["desc"]:
                    print(f"     {(n['text'] or '<' + n['desc'] + '>')[:52]!r:56} "
                          f"{n['l']},{n['t']} - {n['r']},{n['b']}")
            report(ns, w, hgt, "settings")
        shell("input keyevent 4")
        time.sleep(2)
    else:
        print("  settings gear not found")

    print()


if __name__ == "__main__":
    main()
