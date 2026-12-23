import re, subprocess, sys
import xml.etree.ElementTree as ET
dev = sys.argv[1]
mode = sys.argv[2] if len(sys.argv) > 2 else "all"
def sh(c): return subprocess.run(c, shell=True, capture_output=True, text=True).stdout
sh(f"adb -s {dev} shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1")
xml = ET.fromstring(sh(f"adb -s {dev} shell cat /sdcard/u.xml"))


def label(n):
    cls = (n.get("class") or "").split(".")[-1]
    txt = (n.get("text") or "")[:60].replace("\n", "\\n")
    return f'{n.get("bounds")} class={cls} focused={n.get("focused")} text={txt!r}'


if mode in ("all", "focused"):
    for n in xml.iter("node"):
        if n.get("focused") == "true":
            print("FOKUS:", label(n))
if mode in ("all", "fields"):
    for n in xml.iter("node"):
        cls = (n.get("class") or "").split(".")[-1]
        if cls in ("EditText", "Button"):
            print("FALT/KNAPP:", label(n))
