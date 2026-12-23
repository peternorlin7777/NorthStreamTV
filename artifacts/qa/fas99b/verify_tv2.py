#!/usr/bin/env python3
"""Phase 9.7b verification harness (read-only: drives the installed APK, changes nothing).

Commands
    m3u <label>                 save one M3U profile through the UI (so a profile row exists)
    start <label> <WxH> <dpi>   set the window, launch, dump the start screen
    scroll <label> <WxH> <dpi>  swipe up until `Ta bort` is on screen, dumping every step
    dpad <label> <WxH> <dpi> [delete]
                                walk the D-pad down and report every focused object; with
                                `delete`, press OK on the delete control and report where focus
                                went after the row disappeared
    resize <label> <WxH:dpi>... set each window in turn and report the branch, flags and focus

Every dump is written as XML and (optionally) PNG under the label folder. Bounds are printed in
pixels and in dp, using the density the device reports for the override in effect.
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
PHONE = "emulator-5558"

START = "Lägg till Xtream Codes"
M3U_BTN = "Lägg till M3U/M3U8"
DEMO = "Öppna demokanaler"
PROFILES = "Dina profiler"
DELETE = "Ta bort"
WORDMARK = "NorthStream TV"


def adb(*args, timeout=120):
    return subprocess.run([ADB, "-s", PHONE, *args], capture_output=True, text=True, timeout=timeout)


def adb_bytes(*args, timeout=180):
    return subprocess.run([ADB, "-s", PHONE, *args], capture_output=True, timeout=timeout).stdout


def sh(cmd, timeout=120):
    return adb("shell", cmd, timeout=timeout)


def density():
    out = sh("wm density").stdout
    m = re.search(r"Override density: (\d+)", out) or re.search(r"Physical density: (\d+)", out)
    return int(m.group(1))


def window():
    out = sh("wm size").stdout
    m = re.search(r"Override size: (\d+)x(\d+)", out) or re.search(r"Physical size: (\d+)x(\d+)", out)
    return int(m.group(1)), int(m.group(2))


def set_window(size, dpi):
    sh(f"wm size {size}")
    sh(f"wm density {dpi}")
    time.sleep(2)
    return window(), density()


def launch():
    sh(f"am force-stop {PKG}")
    sh(f"monkey -p {PKG} -c android.intent.category.LAUNCHER 1")
    time.sleep(7)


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
                "clickable": node.get("clickable") == "true",
                "cls": (node.get("class") or "").split(".")[-1],
                "l": int(b.group(1)), "t": int(b.group(2)),
                "r": int(b.group(3)), "b": int(b.group(4)),
            }
        )
    return out


def dump(out_dir, name, shot=False):
    os.makedirs(out_dir, exist_ok=True)
    xml = None
    for _ in range(4):
        sh("uiautomator dump /sdcard/s.xml")
        r = sh("cat /sdcard/s.xml")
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
            fh.write(adb_bytes("exec-out", "screencap", "-p"))
    return nodes(xml)


def find(ns, text):
    hits = [n for n in ns if n["text"] == text] or [n for n in ns if n["desc"] == text]
    return hits[0] if hits else None


def tap(node, wait=3.0):
    sh(f"input tap {(node['l'] + node['r']) // 2} {(node['t'] + node['b']) // 2}")
    time.sleep(wait)


def key(code, wait=1.5):
    sh(f"input keyevent {code}")
    time.sleep(wait)


def swipe(w, h):
    sh(f"input swipe {w // 2} {int(h * 0.75)} {w // 2} {int(h * 0.30)} 400")
    time.sleep(2)


def dp(v, d):
    return v * 160 / float(d)


def label_for(ns, box):
    """The text whose centre sits inside [box]: Compose focuses the button, not its text node."""
    cx, cy = (box["l"] + box["r"]) // 2, (box["t"] + box["b"]) // 2
    best = None
    for n in ns:
        if not (n["text"] or n["desc"]):
            continue
        if n["l"] <= cx <= n["r"] and n["t"] <= cy <= n["b"]:
            best = n
    return (best["text"] or "<" + best["desc"] + ">") if best else "<no label>"


def flags(ns, w, h):
    out = []
    for n in ns:
        label = n["text"] or n["desc"] or "<clickable>"
        if n["r"] > w + 1:
            out.append(f"OVERFLOW-RIGHT {label!r} r={n['r']} > {w}")
        if n["b"] > h + 1:
            out.append(f"OVERFLOW-BOTTOM {label!r} b={n['b']} > {h}")
        if n["l"] < -1 or n["t"] < -1:
            out.append(f"OFFSCREEN-LEFT/TOP {label!r} {n['l']},{n['t']}")
        if (n["text"] or n["desc"]) and (n["r"] - n["l"] <= 0 or n["b"] - n["t"] <= 0):
            out.append(f"ZERO-SIZE {label!r} {n['l']},{n['t']}-{n['r']},{n['b']}")
    return out


def classify(ns, d):
    header, demo, mark = find(ns, PROFILES), find(ns, DEMO), find(ns, WORDMARK)
    if not (header and demo and mark):
        return "UNKNOWN (missing landmark)"
    if header["t"] >= demo["b"] and header["l"] <= mark["l"] + 8:
        branch = "ONE COLUMN (profiles below the actions)"
    elif header["l"] > mark["l"] + int(100 / 160 * d):
        branch = "TWO COLUMNS (profiles beside the welcome copy)"
    else:
        branch = f"UNCLEAR header=({header['l']},{header['t']}) demo.b={demo['b']} mark.l={mark['l']}"
    return branch


def viewport(ns, h):
    """The scrollable page's visible box (`ScrollView`), or the whole window when there is none."""
    for n in ns:
        if n["cls"] in ("LinearLayout", "FrameLayout") and n["l"] == 0 and n["t"] == 0:
            return 0, n["b"]
    return 0, h


def delete_box(ns):
    text = find(ns, DELETE)
    if not text:
        return None
    for n in ns:
        if n["clickable"] and n["l"] <= text["l"] and n["r"] >= text["r"] \
                and n["t"] <= text["t"] and n["b"] >= text["b"]:
            return n
    return None


def report(ns, d):
    mark, header, demo = find(ns, WORDMARK), find(ns, PROFILES), find(ns, DEMO)
    delete = find(ns, DELETE)
    click_delete = None
    for n in ns:
        if n["clickable"] and delete and n["l"] <= delete["l"] and n["r"] >= delete["r"] \
                and n["t"] <= delete["t"] and n["b"] >= delete["b"]:
            click_delete = n
    print(f"  wordmark:      {mark['l']},{mark['t']} - {mark['r']},{mark['b']} px"
          f"  ({dp(mark['l'], d):.0f},{dp(mark['t'], d):.0f} - {dp(mark['r'], d):.0f},"
          f"{dp(mark['b'], d):.0f} dp)" if mark else "  wordmark: missing")
    for label, node in ((DEMO, demo), (PROFILES, header)):
        if node:
            print(f"  {label:14} {node['l']},{node['t']} - {node['r']},{node['b']} px"
                  f"  ({dp(node['l'], d):.0f},{dp(node['t'], d):.0f} - {dp(node['r'], d):.0f},"
                  f"{dp(node['b'], d):.0f} dp)")
    for name in (START, M3U_BTN):
        node = find(ns, name)
        if node:
            print(f"  {name[:14]:14} {node['l']},{node['t']} - {node['r']},{node['b']} px"
                  f"  ({dp(node['l'], d):.0f},{dp(node['t'], d):.0f} - "
                  f"{dp(node['r'], d):.0f},{dp(node['b'], d):.0f} dp)")
    sv = [n for n in ns if n["cls"] == "ScrollView"]
    for n in ns:
        if n["cls"] in ("LinearLayout", "FrameLayout") and n["l"] == 0 and n["t"] == 0:
            print(f"  app area:      {n['l']},{n['t']} - {n['r']},{n['b']} px"
                  f"  ({dp(n['r'] - n['l'], d):.0f} x {dp(n['b'] - n['t'], d):.0f} dp,"
                  f" window is {n['r']}x{n['b']} px of the reported size)")
            break
    if sv:
        print(f"  scroll node:   {sv[0]['l']},{sv[0]['t']} - {sv[0]['r']},{sv[0]['b']} px")
    if delete and click_delete:
        print(f"  delete box:    {click_delete['l']},{click_delete['t']} - "
              f"{click_delete['r']},{click_delete['b']} px"
              f"  ({dp(click_delete['r'] - click_delete['l'], d):.0f} x "
              f"{dp(click_delete['b'] - click_delete['t'], d):.0f} dp)")
    elif delete:
        print(f"  delete text:   {delete['l']},{delete['t']} - {delete['r']},{delete['b']} px"
              f"  ({dp(delete['b'] - delete['t'], d):.0f} dp tall)")


def cmd_m3u(label):
    out_dir = os.path.join(OUT_ROOT, label)
    launch()
    ns = dump(out_dir, "01-start", shot=True)
    btn = find(ns, M3U_BTN)
    if not btn:
        print("M3U button missing")
        return
    tap(btn)
    ns = dump(out_dir, "02-m3u-form", shot=True)
    # The URL field takes focus by itself; typing goes straight into it.
    sh('input text "http://10.0.2.2:8089/qa2.m3u"')
    time.sleep(1)
    # The soft keyboard covers the action row, so a tap down there lands on a key: hide the IME and
    # walk to `Spara` with the D-pad, the way the dialog is designed to be used.
    sh("input keyevent 111")
    time.sleep(1)
    for code in (20, 20, 22):
        key(code)
    ns = dump(out_dir, "03-m3u-ready", shot=True)
    save = find(ns, "Spara")
    if save is None:
        print("save button missing:", [n["text"] for n in ns if n["text"]][:20])
        return
    key(23, wait=4)
    ns = dump(out_dir, "04-after-save", shot=True)
    print("saved profile present:", find(ns, "M3U/M3U8") is not None)
    print("texts:", [n["text"] for n in ns if n["text"]][:14])


def cmd_start(label, size, dpi):
    out_dir = os.path.join(OUT_ROOT, label)
    (w, h), d = set_window(size, dpi)
    launch()
    print(f"=== {label}: window override {size} @ {dpi} dpi -> device reports {w}x{h} px @ {d} dpi"
          f" = {dp(w, d):.0f} x {dp(h, d):.0f} dp")
    ns = dump(out_dir, "01-start", shot=True)
    print("  branch:", classify(ns, d))
    report(ns, d)
    print("  flags:", flags(ns, w, h) or "none")
    print("  visible texts:", [n["text"] for n in ns if n["text"]][:16])


def cmd_scroll(label, size, dpi):
    out_dir = os.path.join(OUT_ROOT, label)
    (w, h), d = set_window(size, dpi)
    launch()
    print(f"=== {label}: {w}x{h} px @ {d} dpi = {dp(w, d):.0f} x {dp(h, d):.0f} dp")
    ns = dump(out_dir, "01-before", shot=True)
    print("  BEFORE scroll — branch:", classify(ns, d))
    report(ns, d)
    print("  BEFORE texts:", [n["text"] for n in ns if n["text"]][:18])
    print("  BEFORE flags:", flags(ns, w, h) or "none")
    for step in range(1, 5):
        box = delete_box(ns)
        sv_top, sv_bottom = viewport(ns, h)
        if box and box["t"] >= sv_top and box["b"] <= sv_bottom:
            print("  delete control fully inside the viewport already")
            break
        swipe(w, h)
        ns = dump(out_dir, f"0{1 + step}-after-swipe-{step}", shot=True)
        box = delete_box(ns)
        print(f"  AFTER swipe {step} — delete box="
              f"{box['l']},{box['t']} - {box['r']},{box['b']} px"
              f" ({dp(box['b'] - box['t'], d):.0f} dp tall)" if box else "  AFTER swipe: no row")
        report(ns, d)
        print(f"  AFTER swipe {step} texts:", [n["text"] for n in ns if n["text"]][:18])
        print(f"  AFTER swipe {step} flags:", flags(ns, w, h) or "none")


def cmd_dpad(label, size, dpi, delete_ok=False):
    out_dir = os.path.join(OUT_ROOT, label)
    (w, h), d = set_window(size, dpi)
    launch()
    print(f"=== {label}: {w}x{h} px @ {d} dpi = {dp(w, d):.0f} x {dp(h, d):.0f} dp")
    ns = dump(out_dir, "01-start", shot=True)
    print("  branch:", classify(ns, d))

    def show_focus(ns, step):
        focused = [n for n in ns if n["focused"]]
        if not focused:
            print(f"     {step}: no focused node")
            return None
        f = focused[0]
        sv_top, sv_bottom = viewport(ns, h)
        inside = f["t"] >= sv_top and f["b"] <= sv_bottom and f["l"] >= 0 and f["r"] <= w
        print(f"     {step}: focus={label_for(ns, f)!r} box={f['l']},{f['t']} - {f['r']},{f['b']} px"
              f" ({dp(f['l'], d):.0f},{dp(f['t'], d):.0f} - {dp(f['r'], d):.0f},{dp(f['b'], d):.0f} dp)"
              f" entirely inside window={inside}")
        return f

    show_focus(ns, "initial")
    for i in range(1, 9):
        key(20)
        ns = dump(out_dir, f"02-down-{i}")
        f = show_focus(ns, f"DOWN {i}")
        if f is None:
            break
    print("  flags after walk:", flags(ns, w, h) or "none")

    if delete_ok:
        before = find(ns, DELETE)
        if before:
            tap(before, wait=4)
            ns = dump(out_dir, "03-after-delete", shot=True)
            print("  after OK on delete: profile row gone=", find(ns, DELETE) is None)
            show_focus(ns, "focus after delete")
            print("  texts:", [n["text"] for n in ns if n["text"]][:14])
        else:
            print("  delete control not reachable in the walk")


def cmd_keys(label, size, dpi, seq):
    """Press a D-pad key sequence (20 down, 21 up, 22 right, 23 OK, 4 back) and report focus."""
    out_dir = os.path.join(OUT_ROOT, label)
    (w, h), d = set_window(size, dpi)
    launch()
    print(f"=== {label}: {w}x{h} px @ {d} dpi = {dp(w, d):.0f} x {dp(h, d):.0f} dp")
    ns = dump(out_dir, "00-start", shot=True)
    print("  branch:", classify(ns, d))

    def show(ns, step):
        focused = [n for n in ns if n["focused"]]
        if not focused:
            print(f"     {step}: NO focused node")
            return None
        f = focused[0]
        print(f"     {step}: focus={label_for(ns, f)!r} box={f['l']},{f['t']} - {f['r']},{f['b']} px"
              f" ({dp(f['l'], d):.0f},{dp(f['t'], d):.0f} - {dp(f['r'], d):.0f},{dp(f['b'], d):.0f} dp)"
              f" inside window={f['t'] >= 0 and f['b'] <= h}")
        return f

    show(ns, "initial")
    for i, code in enumerate(seq.split(","), start=1):
        key(int(code))
        ns = dump(out_dir, f"0{i}-key-{code}")
        show(ns, f"key {code}")
    print("  flags:", flags(ns, w, h) or "none")
    print("  texts:", [n["text"] for n in ns if n["text"]][:14])


def cmd_nav(label, size, dpi, size2, dpi2):
    """Open a saved profile, then change the window: where does the app come back to?"""
    out_dir = os.path.join(OUT_ROOT, label)
    (w, h), d = set_window(size, dpi)
    launch()
    ns = dump(out_dir, "01-start", shot=True)
    profile = find(ns, "M3U-spellista")
    if not profile:
        print("no saved profile on screen")
        return
    tap(profile, wait=5)
    ns = dump(out_dir, "02-opened", shot=True)
    tabs = [n["text"] for n in ns if n["text"] in
            ("Hem", "Live-TV", "Filmer", "Serier", "Sök", "Inställningar")]
    print(f"=== {label}: opened profile -> library tabs={tabs}")
    (w2, h2), d2 = set_window(size2, dpi2)
    time.sleep(3)
    ns = dump(out_dir, "03-after-resize", shot=True)
    texts = [n["text"] for n in ns if n["text"]]
    print(f"  after resize to {size2} @ {dpi2} dpi = {dp(w2, d2):.0f} x {dp(h2, d2):.0f} dp:")
    print(f"    start screen={find(ns, START) is not None}"
          f" profiles header={find(ns, PROFILES) is not None}"
          f" library tabs={[t for t in texts if t in ('Hem','Live-TV','Filmer','Serier','Sök')]}")
    print(f"    texts: {texts[:12]}")
    print(f"    branch: {classify(ns, d2)}")
    log = sh("logcat -d -b crash -t 40").stdout
    print("    crash lines:", [l for l in log.splitlines() if "FATAL" in l] or "none")
    (w3, h3), d3 = set_window(size, dpi)
    time.sleep(3)
    ns = dump(out_dir, "04-back", shot=True)
    texts = [n["text"] for n in ns if n["text"]]
    print(f"  back to {size} @ {dpi} dpi: start screen={find(ns, START) is not None}"
          f" library tabs={[t for t in texts if t in ('Hem','Live-TV','Filmer','Serier','Sök')]}"
          f" texts={texts[:8]}")


def cmd_resize(label, stages):
    out_dir = os.path.join(OUT_ROOT, label)
    launch()
    crashes = []
    for i, stage in enumerate(stages):
        size, dpi = stage.split(":")
        (w, h), d = set_window(size, dpi)
        time.sleep(3)
        ns = dump(out_dir, f"0{i + 1}-{size.replace('x', '_')}", shot=True)
        print(f"=== {label} stage {i + 1}: {size} @ {dpi} dpi = {dp(w, d):.0f} x {dp(h, d):.0f} dp")
        if not ns:
            print("  dump failed")
            continue
        print("  branch:", classify(ns, d))
        report(ns, d)
        print("  flags:", flags(ns, w, h) or "none")
        print("  texts:", [n["text"] for n in ns if n["text"]][:14])
        focused = [n for n in ns if n["focused"]]
        if focused:
            f = focused[0]
            print(f"  focus: {label_for(ns, f)!r} at {f['l']},{f['t']} - {f['r']},{f['b']} px")
        log = sh("logcat -d -b crash -t 40").stdout
        hits = [line for line in log.splitlines() if PKG in line or "FATAL" in line]
        if hits:
            crashes += hits
            print("  CRASH LINES:", hits[-3:])
        print("  pid alive:", sh(f"pidof {PKG}").stdout.strip())
    print("  crash buffer mentions:", crashes or "none")


def main():
    cmd = sys.argv[1]
    if cmd == "m3u":
        cmd_m3u(sys.argv[2])
    elif cmd == "start":
        cmd_start(sys.argv[2], sys.argv[3], int(sys.argv[4]))
    elif cmd == "scroll":
        cmd_scroll(sys.argv[2], sys.argv[3], int(sys.argv[4]))
    elif cmd == "dpad":
        cmd_dpad(sys.argv[2], sys.argv[3], int(sys.argv[4]), len(sys.argv) > 5)
    elif cmd == "nav":
        cmd_nav(sys.argv[2], sys.argv[3], int(sys.argv[4]), sys.argv[5], int(sys.argv[6]))
    elif cmd == "keys":
        cmd_keys(sys.argv[2], sys.argv[3], int(sys.argv[4]), sys.argv[5])
    elif cmd == "resize":
        cmd_resize(sys.argv[2], sys.argv[3:])
    else:
        raise SystemExit(__doc__)


if __name__ == "__main__":
    main()
