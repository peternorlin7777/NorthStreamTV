#!/usr/bin/env python3
"""Phase 9.7 verification harness for NorthStream TV.

phone <label> <WxH> <dpi> [swipe|delete]
    Start screen on the stacked (touch) arrangement: where the profiles sit, whether the delete
    control is reachable (scrolling if needed), and whether the phone shell's five tabs still open
    from a saved profile.

tv <label> <WxH> <dpi>
    Start screen on the receiver arrangement: the two columns and their widths, whether the demo
    action is on screen without scrolling, and the D-pad path to it (DOWN until focused, OK opens
    the demo, BACK returns).

Every screen is dumped as XML (and a screenshot for the first one) under the label's folder, and the
report is printed as text: node text with bounds, plus overflow flags.
"""

import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

ADB = os.path.expanduser("~/android-sdk/platform-tools/adb")
PKG = "com.northstream.tv"
OUT_ROOT = os.path.dirname(os.path.abspath(__file__))

START = "Lägg till Xtream Codes"
DEMO = "Öppna demokanaler"
PROFILES = "Dina profiler"
DELETE = "Ta bort"
TABS = ["Hem", "Live-TV", "Filmer", "Serier", "Sök", "Inställningar"]
TRUST = "Säkerhet"


class Device:
    def __init__(self, serial):
        self.serial = serial

    def adb(self, *args, timeout=120):
        return subprocess.run(
            [ADB, "-s", self.serial, *args], capture_output=True, text=True, timeout=timeout
        )

    def bytes(self, *args, timeout=180):
        return subprocess.run(
            [ADB, "-s", self.serial, *args], capture_output=True, timeout=timeout
        ).stdout

    def sh(self, cmd, timeout=120):
        return self.adb("shell", cmd, timeout=timeout)

    def key(self, code, wait=2.0):
        self.sh(f"input keyevent {code}")
        time.sleep(wait)

    def tap(self, node, wait=3.0):
        self.sh(f"input tap {(node['l'] + node['r']) // 2} {(node['t'] + node['b']) // 2}")
        time.sleep(wait)

    def swipe_up(self):
        size = self.sh("wm size").stdout
        m = re.search(r"(\d+)x(\d+)", size)
        w, h = int(m.group(1)), int(m.group(2))
        self.sh(f"input swipe {w // 2} {int(h * 0.78)} {w // 2} {int(h * 0.28)} 400")
        time.sleep(2)


def nodes(xml):
    root = ET.fromstring(xml)
    out = []
    for node in root.iter("node"):
        b = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds", ""))
        if not b:
            continue
        out.append(
            {
                "text": (node.get("text") or "").strip(),
                "desc": (node.get("content-desc") or "").strip(),
                "focused": node.get("focused") == "true",
                "l": int(b.group(1)),
                "t": int(b.group(2)),
                "r": int(b.group(3)),
                "b": int(b.group(4)),
            }
        )
    return out


def find(ns, text):
    hits = [n for n in ns if n["text"] == text] or [n for n in ns if n["desc"] == text]
    return hits[0] if hits else None


def dump(dev, out_dir, name, shot=False):
    xml, ns = None, []
    for _ in range(4):
        dev.sh("uiautomator dump /sdcard/s.xml")
        r = dev.sh("cat /sdcard/s.xml")
        if r.stdout.startswith("<?xml"):
            xml = r.stdout
            break
        time.sleep(1)
    if xml is None:
        return []
    with open(os.path.join(out_dir, name + ".xml"), "w", encoding="utf-8") as fh:
        fh.write(xml)
    if shot:
        with open(os.path.join(out_dir, name + ".png"), "wb") as fh:
            fh.write(dev.bytes("exec-out", "screencap", "-p"))
    return nodes(xml)


def flags(ns, w, h):
    out = []
    for n in ns:
        label = n["text"] or n["desc"]
        if n["r"] > w + 1:
            out.append(f"OVERFLOW-RIGHT {label!r} r={n['r']} > {w}")
        if n["b"] > h + 1:
            out.append(f"OVERFLOW-BOTTOM {label!r} b={n['b']} > {h}")
        if label and (n["r"] - n["l"] <= 0 or n["b"] - n["t"] <= 0):
            out.append(f"ZERO-SIZE {label!r} {n['l']},{n['t']}-{n['r']},{n['b']}")
    return out


def show(ns, limit=40):
    for n in sorted(ns, key=lambda n: (n["t"], n["l"]))[:limit]:
        if n["text"] or n["desc"]:
            label = n["text"] or "<" + n["desc"] + ">"
            print(f"     {label[:52]!r:56} {n['l']},{n['t']} - {n['r']},{n['b']}"
                  + ("  FOCUSED" if n["focused"] else ""))


def launch(dev):
    dev.sh(f"am force-stop {PKG}")
    dev.sh(f"monkey -p {PKG} -c android.intent.category.LAUNCHER 1")
    time.sleep(7)


def focused_over(ns, target):
    """The focused node whose box contains the centre of [target] (Compose puts focus on the button,
    not on its text node, so text alone is not enough to recognise the focused action)."""
    cx, cy = (target["l"] + target["r"]) // 2, (target["t"] + target["b"]) // 2
    for n in ns:
        if n["focused"] and n["l"] <= cx <= n["r"] and n["t"] <= cy <= n["b"]:
            return n
    return None


def px2dp(v, dpi):
    return v * 160 / float(dpi)


def phone(label, size, dpi, action, shot):
    dev = Device("emulator-5554")
    w, h = (int(x) for x in size.split("x"))
    out_dir = os.path.join(OUT_ROOT, label)
    os.makedirs(out_dir, exist_ok=True)

    dev.sh(f"wm size {size}")
    dev.sh(f"wm density {dpi}")
    time.sleep(2)
    launch(dev)

    print(f"=== {label}: {size} px @ {dpi} dpi = {px2dp(w, dpi):.0f} x {px2dp(h, dpi):.0f} dp")
    ns = dump(dev, out_dir, "01-start", shot=shot)
    if not ns:
        print("  start dump failed")
        return
    show(ns)
    header, demo, title = find(ns, PROFILES), find(ns, DEMO), find(ns, "NorthStream TV")
    if header and demo and title:
        stacked = header["t"] >= demo["b"]
        print(f"  layout: {'STACKED (one column)' if stacked else 'TWO COLUMNS'}"
              f"  header=({px2dp(header['l'], dpi):.0f},{px2dp(header['t'], dpi):.0f})"
              f" dp  demo.bottom={px2dp(demo['b'], dpi):.0f} dp"
              f"  title.left={px2dp(title['l'], dpi):.0f} dp")
        if stacked:
            print(f"  margins: content left={px2dp(min(n['l'] for n in ns), dpi):.0f} dp"
                  f" content right={px2dp(max(n['r'] for n in ns), dpi):.0f} dp"
                  f" of {px2dp(w, dpi):.0f} dp")
    print("  flags:", flags(ns, w, h) or "none")

    # Reachability of the profile row: it must be on screen or one swipe away.
    swipes = 0
    while find(ns, DELETE) is None and swipes < 4:
        dev.swipe_up()
        swipes += 1
        ns = dump(dev, out_dir, f"0{1 + swipes}-scrolled-{swipes}")
    delete = find(ns, DELETE)
    print(f"  delete control after {swipes} swipe(s): "
          + (f"{delete['l']},{delete['t']} - {delete['r']},{delete['b']} "
             f"({px2dp(delete['b'] - delete['t'], dpi):.0f} dp tall, inside window)"
             if delete else "NOT FOUND"))
    if delete:
        print(f"     fully on screen: t={delete['t']} b={delete['b']} h={h} -> "
              f"{delete['t'] >= 0 and delete['b'] <= h}")
    print("  flags:", flags(ns, w, h) or "none")

    if "tabs" in action:
        profile = find(ns, "QA-panel")
        if profile:
            dev.tap(profile)
        else:
            dev.key(23, wait=4)
        ns = []
        for _ in range(6):
            ns = dump(dev, out_dir, "03-library", shot=shot)
            if any(n["text"] in TABS for n in ns):
                break
            time.sleep(3)
        print("  library:", "opened" if ns else "failed")
        for tab in TABS[1:]:
            # Re-read the tree before every tap: switching a tab changes the page behind it.
            ns = dump(dev, out_dir, f"04-before-{tab.replace('/', '_')}")
            hit = find(ns, tab)
            if hit is None:
                print(f"     {tab}: not found")
                continue
            dev.tap(hit)
            time.sleep(1)
            tab_ns = dump(dev, out_dir, f"05-tab-{tab.replace('/', '_')}", shot=(tab == "Serier"))
            labels = [n["text"] for n in tab_ns if n["text"]][:8]
            print(f"     {tab}: {len([n for n in tab_ns if n['text']])} text nodes -> {labels}")
        dev.sh(f"am force-stop {PKG}")

    if "delete" in action:
        launch(dev)
        ns = dump(dev, out_dir, "05-before-delete")
        swipes = 0
        while find(ns, DELETE) is None and swipes < 4:
            dev.swipe_up()
            swipes += 1
            ns = dump(dev, out_dir, f"05-before-delete-{swipes}")
        delete = find(ns, DELETE)
        if delete:
            dev.tap(delete, wait=4)
            after = dump(dev, out_dir, "06-after-delete", shot=True)
            print(f"  delete tapped after {swipes} swipe(s): profile gone="
                  f"{find(after, 'QA-panel') is None}"
                  f" delete control gone={find(after, DELETE) is None}")
            print(f"     remaining texts: {[n['text'] for n in after if n['text']][:10]}")
        else:
            print("  delete control not found")

    dev.sh("wm size reset")
    dev.sh("wm density reset")


def tv(label, size, dpi, shot):
    dev = Device("emulator-5558")
    w, h = (int(x) for x in size.split("x"))
    out_dir = os.path.join(OUT_ROOT, label)
    os.makedirs(out_dir, exist_ok=True)

    if size != "1920x1080":
        dev.sh(f"wm size {size}")
    dev.sh(f"wm density {dpi}")
    time.sleep(2)
    launch(dev)

    print(f"=== {label}: {size} px @ {dpi} dpi = {px2dp(w, dpi):.0f} x {px2dp(h, dpi):.0f} dp")
    ns = dump(dev, out_dir, "01-start", shot=shot)
    if not ns:
        print("  start dump failed")
        return
    show(ns)
    header = find(ns, PROFILES)
    demo = find(ns, DEMO)
    title = find(ns, "NorthStream TV")
    profile_nodes = [n for n in ns if n["l"] > (header["l"] - 1) and n["t"] >= header["t"]]
    if header and title:
        left = px2dp(header["l"], dpi)
        right = px2dp(max(n["r"] for n in profile_nodes), dpi)
        print(f"  layout: {'TWO COLUMNS' if left > px2dp(title['l'], dpi) + 100 else 'STACKED'}")
        print(f"  profile column: left={left:.0f} dp right={right:.0f} dp"
              f" width={right - left:.0f} dp")
        print(f"  welcome column: left={px2dp(title['l'], dpi):.0f} dp"
              f" right={left - 32:.0f} dp width={left - 32 - px2dp(title['l'], dpi):.0f} dp")
    if demo:
        print(f"  demo action: top={px2dp(demo['t'], dpi):.0f} dp bottom={px2dp(demo['b'], dpi):.0f} dp"
              f" on screen without scrolling={demo['b'] <= h}")
    print("  flags:", flags(ns, w, h) or "none")

    presses = 0
    focus = next((n for n in ns if n["focused"]), None)
    print(f"  initial focus: {'a button' if focus else None}"
          + (f" bounds={focus['l']},{focus['t']} - {focus['r']},{focus['b']}" if focus else "")
          + f" (demo {DEMO!r}: {focused_over(ns, demo) is not None if demo else False})")
    while presses < 4 and demo and focused_over(ns, demo) is None:
        dev.key(20)
        presses += 1
        ns = dump(dev, out_dir, f"0{1 + presses}-down-{presses}")
        current = next((n for n in ns if n["focused"]), None)
        print(f"     after DOWN {presses}: focus on demo={focused_over(ns, demo) is not None}"
              + (f" bounds={current['l']},{current['t']} - {current['r']},{current['b']}"
                 if current else ""))
    if demo:
        landed = focused_over(ns, demo)
        print(f"  demo focusable by DPAD after {presses} press(es), inside window="
              f"{bool(landed) and landed['b'] <= h}")
        dev.key(23, wait=5)
        demo_ns = dump(dev, out_dir, "02-demo", shot=True)
        print(f"  OK on demo: start screen gone={find(demo_ns, START) is None}"
              f" texts={[n['text'] for n in demo_ns if n['text']][:8]}")
        dev.key(4, wait=3)
        back_ns = dump(dev, out_dir, "03-back")
        print(f"  BACK: start screen back={find(back_ns, START) is not None}"
              f" profiles back={find(back_ns, PROFILES) is not None}"
              f" demo back={find(back_ns, DEMO) is not None}")
        print("  flags:", flags(back_ns, w, h) or "none")
    else:
        print("  demo never focused")

    dev.sh("wm size reset")


def main():
    mode, label, size, dpi = sys.argv[1], sys.argv[2], sys.argv[3], int(sys.argv[4])
    action = sys.argv[5] if len(sys.argv) > 5 else "tabs"
    shot = len(sys.argv) <= 6 or sys.argv[6] == "1"
    if mode == "phone":
        phone(label, size, dpi, action, shot)
    else:
        tv(label, size, dpi, shot)


if __name__ == "__main__":
    main()
