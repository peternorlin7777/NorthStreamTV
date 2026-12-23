#!/usr/bin/env bash
# Tiny adb helper used to drive the emulator while rendering the MYTVOnline+ screens.
set -euo pipefail
ADB=${ADB:-$HOME/android-sdk/platform-tools/adb}
DEV=${DEV:-emulator-5554}
OUT=${OUT:-/workspace/chats/4a15090805ccd3ef8c08d65d/artifacts/mytv-screens}
A=("$ADB" -s "$DEV")

case "${1:-}" in
  shot)
    "${A[@]}" exec-out screencap -p > "$OUT/$2.png"
    echo "saved $2.png"
    ;;
  tap)
    "${A[@]}" shell input tap "$2" "$3"
    sleep "${4:-1.2}"
    ;;
  swipe)
    "${A[@]}" shell input swipe "$2" "$3" "$4" "$5" "${6:-300}"
    sleep "${7:-1.5}"
    ;;
  key)
    "${A[@]}" shell input keyevent "$2"
    sleep "${3:-1.0}"
    ;;
  type)
    "${A[@]}" shell input text "$2"
    sleep "${3:-1.5}"
    ;;
  dump)
    "${A[@]}" shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
    "${A[@]}" pull /sdcard/ui.xml "$OUT/ui.xml" >/dev/null 2>&1 || true
    python3 - "$OUT/ui.xml" "${2:-}" <<'PY'
import sys, re, xml.etree.ElementTree as ET
path, needle = sys.argv[1], (sys.argv[2] if len(sys.argv) > 2 else "")
try:
    root = ET.parse(path).getroot()
except Exception as e:
    print("no dump", e); sys.exit(0)
for n in root.iter("node"):
    t = n.attrib.get("text", ""); d = n.attrib.get("content-desc", "")
    label = (t or d).replace("\n", " ")
    if not label: continue
    if needle and needle.lower() not in label.lower(): continue
    print(f"{label!r:58} {n.attrib.get('bounds')}")
PY
    ;;
  tapfind)
    # tap the first node whose text/desc contains $2
    "$0" dump "$2" > "$OUT/.find.txt"
    line=$(head -1 "$OUT/.find.txt")
    [ -z "$line" ] && { echo "not found: $2"; exit 1; }
    b=$(echo "$line" | sed -E 's/.*\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\].*/\1 \2 \3 \4/')
    set -- $b
    x=$(( ($1 + $3) / 2 )); y=$(( ($2 + $4) / 2 ))
    "$A" shell input tap "$x" "$y"
    sleep "${3:-1.2}"
    ;;
  *) echo "usage: $0 shot|tap|swipe|key|type|dump|tapfind"; exit 1;;
esac
