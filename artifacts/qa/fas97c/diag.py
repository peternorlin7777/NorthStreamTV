#!/usr/bin/env python3
"""Phase 9.7c diagnostic harness (read-only; drives the installed APK, changes nothing).

For a D-pad key sequence it records, after every press:
  * the focused node's box (what uiautomator reports as focused),
  * the position of a landmark (so a scroll of the container is visible even when focus is not),
and then presses OK and reports which action actually ran. The OK probe is the decisive check for
"did focus really stay, or is the accessibility flag just stale?".

Usage: diag.py <label> <serial> <WxH> <dpi> <keys,comma,separated> [ok_probe=1]
Keys: 19 up, 20 down, 21 left, 22 right, 23 centre, 4 back.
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
M3U_BTN = "Lägg till M3U/M3U8"
DEMO = "Öppna demokanaler"
PROFILES = "Dina profiler"
DELETE = "Ta bort"
WORDMARK = "NorthStream TV"


class Dev:
    def __init__(self, serial):
        self.serial = serial

    def sh(self, cmd, timeout=120):
        return subprocess.run(
            [ADB, "-s", self.serial, "shell", cmd], capture_output=True, text=True, timeout=timeout
        ).stdout

    def bytes(self, *args):
        return subprocess.run(
            [ADB, "-s", self.serial, *args], capture_output=True, timeout=180
        ).stdout

    def key(self, code, wait=1.5):
        self.sh(f"input keyevent {code}")
        time.sleep(wait)


def nodes(xml):
    out = []
    for node in ET.fromstring(xml).iter("node"):
        b = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds") or "")
        if not b:
            continue
        out.append(
            {
                "text": (node.get("text") or "").strip(),
                "desc": (node.get("content-desc") or "").strip(),
                "focused": node.get("focused") == "true",
                "clickable": node.get("clickable") == "true",
                "cls": (node.get("class") or "").split(".")[-1],
                "l": int(b.group(1)), "t": int(b.group(2)),
                "r": int(b.group(3)), "b": int(b.group(4)),
            }
        )
    return out


def dump(dev, out_dir, name, shot=False):
    os.makedirs(out_dir, exist_ok=True)
    xml = None
    for _ in range(4):
        dev.sh("uiautomator dump /sdcard/s.xml")
        r = dev.sh("cat /sdcard/s.xml")
        if r.startswith("<?xml"):
            xml = r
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


def find(ns, text):
    hits = [n for n in ns if n["text"] == text] or [n for n in ns if n["desc"] == text]
    return hits[0] if hits else None


def label_for(ns, box):
    cx, cy = (box["l"] + box["r"]) // 2, (box["t"] + box["b"]) // 2
    best = None
    for n in ns:
        if not (n["text"] or n["desc"]):
            continue
        if n["l"] <= cx <= n["r"] and n["t"] <= cy <= n["b"]:
            best = n
    return (best["text"] or "<" + best["desc"] + ">") if best else "<no label>"


def frame(ns, dev):
    """Focused node, its label, the wordmark position and the first text (scroll landmarks)."""
    focused = [n for n in ns if n["focused"]]
    f = focused[0] if focused else None
    mark = find(ns, WORDMARK)
    return {
        "focus": f,
        "label": label_for(ns, f) if f else None,
        "mark": mark,
    }


def describe(state, d):
    if not state["focus"]:
        return "no focused node"
    f = state["focus"]
    mark = state["mark"]
    mark_txt = f", wordmark top={mark['t']} px" if mark else ", wordmark off-screen (scrolled)"
    return (f"{state['label']!r} box={f['l']},{f['t']} - {f['r']},{f['b']} px"
            f" ({f['r'] - f['l']}x{f['b'] - f['t']} px = "
            f"{(f['r'] - f['l']) * 160 / d:.0f}x{(f['b'] - f['t']) * 160 / d:.0f} dp)"
            f"{mark_txt}")


def main():
    label, serial, size, dpi_s, seq = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4], sys.argv[5]
    ok_probe = len(sys.argv) <= 6 or sys.argv[6] == "1"
    d = int(dpi_s)
    out_dir = os.path.join(OUT_ROOT, label)
    dev = Dev(serial)

    dev.sh(f"wm size {size}")
    dev.sh(f"wm density {dpi_s}")
    time.sleep(2)
    dev.sh(f"am force-stop {PKG}")
    dev.sh(f"monkey -p {PKG} -c android.intent.category.LAUNCHER 1")
    time.sleep(8)

    w, h = (int(x) for x in size.split("x"))
    print(f"=== {label} ({serial}): {size} px @ {d} dpi = {w * 160 // d} x {h * 160 // d} dp"
          f"   keys={seq}")
    ns = dump(dev, out_dir, "00-start", shot=True)
    st = frame(ns, dev)
    print(f"  start: {describe(st, d)}")
    prev = st
    for i, code in enumerate(seq.split(","), start=1):
        dev.key(int(code))
        ns = dump(dev, out_dir, f"0{i}-key-{code}")
        st = frame(ns, dev)
        moved = (prev["focus"] and st["focus"]
                 and (prev["focus"]["l"], prev["focus"]["t"]) != (st["focus"]["l"], st["focus"]["t"]))
        scrolled = (prev["mark"] and st["mark"]
                    and prev["mark"]["t"] != st["mark"]["t"])
        same_box = (prev["focus"] and st["focus"] and
                    (prev["focus"]["l"], prev["focus"]["t"], prev["focus"]["r"], prev["focus"]["b"]) ==
                    (st["focus"]["l"], st["focus"]["t"], st["focus"]["r"], st["focus"]["b"]))
        print(f"  key {code}: {describe(st, d)}"
              f"  [focus box changed={bool(moved and not same_box)}"
              f" same box={bool(same_box)} landmark moved={bool(scrolled)}]")
        prev = st

    if ok_probe:
        dev.key(23, wait=4)
        after = dump(dev, out_dir, "99-after-ok", shot=True)
        texts = [n["text"] for n in after if n["text"]]
        print(f"  OK probe -> {texts[:10]}")
        upper = [t.upper() for t in texts]
        start_still = find(after, START) is not None
        if any("SPELLISTANS URL" in t for t in upper):
            print("     => M3U dialog opened: focus was on the M3U action before OK")
        elif any("SERVER (HTTP" in t for t in upper) or any("ANVÄNDARNAMN" in t for t in upper):
            print("     => Xtream dialog opened: focus was on the Xtream action before OK")
        elif any(t == "DEMO" for t in upper) and not start_still:
            print("     => demo opened: focus was on the demo action before OK")
        elif not start_still:
            print("     => some other screen opened (profile?): focus was on a profile card before OK")
        else:
            print("     => nothing happened: OK had no effect on the start screen")
        print(f"     texts: {texts[:12]}")

    dev.sh("wm size reset")
    dev.sh("wm density reset")


if __name__ == "__main__":
    main()
