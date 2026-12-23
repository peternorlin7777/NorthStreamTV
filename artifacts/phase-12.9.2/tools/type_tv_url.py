#!/usr/bin/env python3
"""Types the check playlist URL into the open M3U dialog on the television.

`input text` repeats and drops characters on this TV image, so the URL is typed one
character at a time and checked against what the field shows.
"""
import re, sys, time
sys.path.insert(0, "/workspace/chats/4a15090805ccd3ef8c08d65d/artifacts/phase-12.9.2/tools")
import probe_x as p

S = "emulator-5556"
p.S = S
p.ADB = ["adb", "-s", S]
URL = "http://10.0.2.2:8090/fail.m3u"


def fields(xml):
    out = []
    for tag in re.findall(r"<node[^>]*>", xml):
        if 'class="android.widget.EditText"' in tag:
            t = re.search(r' text="([^"]*)"', tag)
            b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', tag)
            out.append((t.group(1) if t else "", tuple(int(v) for v in b.groups()) if b else None))
    return out


xml = p.dump()
f = fields(xml)
print("fields:", f)
if len(f) < 2:
    sys.exit("no M3U dialog open")

fb = f[1][1]
p.tap(fb)
time.sleep(0.8)
# Clear whatever is there: select all, then delete.
p.sh("shell", "input keyevent 123")            # move to end
for _ in range(len(f[1][0]) + 8):
    p.sh("shell", "input keyevent 67")          # DEL
    time.sleep(0.05)
time.sleep(0.5)

for ch in URL:
    p.sh("shell", "input text '%s'" % ch)
    time.sleep(0.25)
time.sleep(1)

xml = p.dump()
got = fields(xml)[1][0] if len(fields(xml)) > 1 else ""
print("typed:", repr(got))
print("match:", got == URL)
