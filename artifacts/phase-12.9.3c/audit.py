"""Helpers for the phase 12.9.3C read-only focus audit.

Nothing here touches the app: it only sends keys and reads the screen.
"""
import re
import subprocess
import sys
import time

sys.path.insert(0, "/workspace/chats/4a15090805ccd3ef8c08d65d/artifacts/phase-12.9.2/tools")
import probe_x as p  # noqa: E402

SERIAL = "emulator-5556"
SHOT_DIR = "/workspace/chats/4a15090805ccd3ef8c08d65d/artifacts/phase-12.9.3c/screens"

p.S = SERIAL
p.ADB = ["adb", "-s", SERIAL]

KEY_UP, KEY_DOWN, KEY_LEFT, KEY_RIGHT, KEY_OK, KEY_BACK = 19, 20, 21, 22, 23, 4


def key(code, wait=0.8):
    p.sh("shell", "input keyevent %d" % code)
    time.sleep(wait)


def tap_text(text, wait=2.0):
    bounds = p.find_bounds(p.dump(), text=text)
    if bounds is None:
        return False
    p.tap(bounds)
    time.sleep(wait)
    return True


def nodes():
    xml = p.dump()
    out = []
    for match in re.finditer(r"<node[^>]*>", xml):
        tag = match.group(0)
        text = re.search(r' text="([^"]*)"', tag)
        desc = re.search(r' content-desc="([^"]*)"', tag)
        bounds = re.search(r' bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', tag)
        focused = ' focused="true"' in tag
        clickable = ' clickable="true"' in tag
        if not bounds:
            continue
        out.append({
            "text": text.group(1) if text else "",
            "desc": desc.group(1) if desc else "",
            "bounds": tuple(int(v) for v in bounds.groups()),
            "focused": focused,
            "clickable": clickable,
        })
    return out


def focused():
    return [n for n in nodes() if n["focused"]]


def describe(node):
    x1, y1, x2, y2 = node["bounds"]
    label = node["text"] or node["desc"] or "(no label)"
    return "%s @ [%d,%d][%d,%d]" % (label, x1, y1, x2, y2)


def focus():
    """The focused node plus the label of the text inside it.

    Compose puts the focus on a container (a row or a card), so the focused node itself has no
    text. The label is the text node that sits inside the focused bounds.
    """
    all_nodes = nodes()
    hit = [n for n in all_nodes if n["focused"]]
    if not hit:
        return None
    node = hit[0]
    x1, y1, x2, y2 = node["bounds"]
    inside = [
        n for n in all_nodes
        if n["text"] and n["bounds"][0] >= x1 and n["bounds"][1] >= y1
        and n["bounds"][2] <= x2 and n["bounds"][3] <= y2
    ]
    label = node["text"] or node["desc"]
    if not label and inside:
        label = " / ".join(n["text"] for n in inside)
    return {"bounds": node["bounds"], "label": label or "(no label)"}


def focus_text():
    hit = focus()
    if hit is None:
        return "(no focused node)"
    x1, y1, x2, y2 = hit["bounds"]
    return "%s @ [%d,%d][%d,%d]" % (hit["label"], x1, y1, x2, y2)


def nav_to(label, wait=0.8):
    """Move the focus into the side rail, then select one of its items."""
    for _ in range(6):
        hit = focus()
        if hit is None or hit["bounds"][0] < 170:
            break
        key(KEY_LEFT, wait)
    key(KEY_UP, wait)
    for _ in range(12):
        key(KEY_UP, 0.4)
    for _ in range(12):
        hit = focus()
        if hit and label in (hit["label"] or ""):
            break
        key(KEY_DOWN, 0.5)
    key(KEY_OK, 2.0)
    return focus_text()


def walk(name, codes, wait=1.0):
    """Press a list of keys and print the focused label after each one."""
    print("==", name)
    for code in codes:
        key(code, wait)
        print("  %-6s %s" % (KEY_NAMES.get(code, code), focus_text()))


KEY_NAMES = {19: "UP", 20: "DOWN", 21: "LEFT", 22: "RIGHT", 23: "OK", 4: "BACK"}


def shot(name):
    data = subprocess.run(
        ["adb", "-s", SERIAL, "exec-out", "screencap", "-p"], capture_output=True
    ).stdout
    path = "%s/%s.png" % (SHOT_DIR, name)
    with open(path, "wb") as handle:
        handle.write(data)
    return path


def step(name, code=None):
    """Press one key, then report the focused node and save a screenshot."""
    if code is not None:
        key(code)
    nodes_now = focused()
    label = describe(nodes_now[0]) if nodes_now else "(no focused node)"
    shot(name)
    print("%-28s %s" % (name, label))
    return nodes_now[0] if nodes_now else None


def open_live(profile_text):
    p.sh("shell", "am force-stop com.northstream.tv")
    p.sh("shell", "am start -n com.northstream.tv/.MainActivity")
    time.sleep(9)
    if not tap_text(profile_text, wait=7):
        print("profile card not found:", profile_text)
        return False
    if "Go to Live TV" in p.dump():
        tap_text("Go to Live TV", wait=5)
    return "Filter groups…" in p.dump() or "Filtrera grupper…" in p.dump()
