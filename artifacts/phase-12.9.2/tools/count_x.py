#!/usr/bin/env python3
"""Measure the close button node(s) on a device: count, bounds, description, clickable."""
import sys, time, re
sys.path.insert(0, __file__.rsplit("/", 1)[0])
import probe_x as p

S = sys.argv[1] if len(sys.argv) > 1 else "emulator-5558"
p.S = S
p.ADB = ["adb", "-s", S]

if not p.open_player():
    sys.exit(1)

xml = ""
for _ in range(10):
    p.sh("shell", "input tap 1000 900")
    time.sleep(1.2)
    xml = p.dump()
    if p.find_bounds(xml, desc="Close playback"):
        break

nodes = [m.group(0) for m in re.finditer(r"<node[^>]*>", xml) if "Close playback" in m.group(0)]
print("device:", S)
print("X nodes with desc:", len(nodes))
for n in nodes:
    print(" ", n)

print("app:", p.sh("shell", "dumpsys window displays | grep -m1 'init=.*cur='").strip())
