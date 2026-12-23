"""Styr Xtream-dialogen på TV-emulatorn vid 1,5x med DPAD.

Döljer tangentbordet med BACK *endast* när IME faktiskt visas (annars stängs dialogen).
"""
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

DEV = "emulator-5556"
SHOTS = "artifacts/phase-12.9.1-final/screenshots"


def sh(c):
    return subprocess.run(c, shell=True, capture_output=True, text=True).stdout


def key(code):
    sh(f"adb -s {DEV} shell input keyevent {code}")


def ime_shown():
    out = sh(f"adb -s {DEV} shell dumpsys input_method")
    return "mWindowVisible=true" in out


def hide_ime():
    if ime_shown():
        key("KEYCODE_BACK")
        time.sleep(1.0)
        return True
    return False


def nodes():
    for _ in range(4):
        sh(f"adb -s {DEV} shell rm -f /sdcard/u.xml")
        sh(f"adb -s {DEV} shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1")
        raw = sh(f"adb -s {DEV} shell cat /sdcard/u.xml")
        if raw.strip().startswith("<?xml"):
            return ET.fromstring(raw)
        time.sleep(1.5)
    return ET.fromstring("<hierarchy><node class='Ingen' bounds='-'/></hierarchy>")


def focused():
    root = nodes()
    edits = [n for n in root.iter("node")
             if (n.get("class") or "").endswith("EditText")]
    for n in root.iter("node"):
        if n.get("focused") == "true":
            cls = (n.get("class") or "").split(".")[-1]
            ix = ""
            if cls == "EditText" and n in edits:
                ix = f" (fält {edits.index(n) + 1}/4)"
            return (f'{cls}{ix} {n.get("bounds")} '
                    f'text={(n.get("text") or "")[:40]!r}')
    return "INGEN"


def fields():
    out = []
    for n in nodes().iter("node"):
        cls = (n.get("class") or "").split(".")[-1]
        if cls in ("EditText", "Button"):
            out.append(f'{cls} {n.get("bounds")} focused={n.get("focused")} '
                       f'text={(n.get("text") or "")[:40]!r}')
    return out


def shot(name):
    sh(f"adb -s {DEV} exec-out screencap -p > {SHOTS}/{name}.png")


def move(code, label):
    hid = hide_ime()
    key(code)
    time.sleep(1.1)
    print(f"  {label}{' (IME dold först)' if hid else ''}: {focused()}")


def text(value):
    hide_ime()
    sh(f'adb -s {DEV} shell input text "{value}"')
    time.sleep(0.6)


if __name__ == "__main__":
    step = sys.argv[1]
    if step == "nav":
        print("IME visas:", ime_shown())
        hide_ime()
        print("Fält vid 1,5x utan tangentbord:")
        for f in fields():
            print("   ", f)
        shot("tv-xtream-dialog-1.5x-utan-ime")
        print("DPAD-navigering:")
        for i in range(3):
            move("KEYCODE_DPAD_UP", f"UP {i + 1}")
    elif step == "fill":
        # fokus ska stå på första fältet
        print("start:", focused())
        vals = ["qa15", "http://10.0.2.2:8089", "save15", "save15"]
        for i, v in enumerate(vals):
            if i:
                move("KEYCODE_DPAD_DOWN", f"DOWN till fält {i + 1}")
            text(v)
            print(f"  fält {i + 1} = {v} -> {focused()}")
        shot("tv-xtream-dialog-1.5x-ifylld")
        for f in fields():
            print("   ", f)
    elif step == "buttons":
        for i in range(5):
            move("KEYCODE_DPAD_DOWN", f"DOWN {i + 1}")
        shot("tv-xtream-dialog-1.5x-knappar")
    elif step == "focus":
        for i in range(3):
            move("KEYCODE_DPAD_RIGHT", f"RIGHT {i + 1}")
            shot(f"tv-xtream-dialog-1.5x-{['save', 'connect', 'extra'][i]}-fokus")
    elif step == "enter":
        print("före ENTER:", focused())
        shot("tv-xtream-dialog-1.5x-enter-fore")
        hide_ime()
        key("KEYCODE_DPAD_CENTER")
        time.sleep(4)
        print("efter ENTER:", focused())
    elif step == "state":
        print("IME:", ime_shown(), "| fokus:", focused())
        for f in fields():
            print("   ", f)
