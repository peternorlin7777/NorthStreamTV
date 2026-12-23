#!/usr/bin/env python3
"""Sends a sequence of remote keys and records, per step, the keyboard state and a screenshot.

Usage: tv_keys.py NAME left up down ok ...
Each step writes screens/NAME-<n>-<key>.png and prints the step, keyboard state and texts.
"""
import re, subprocess, sys, time
sys.path.insert(0, "/workspace/chats/4a15090805ccd3ef8c08d65d/artifacts/phase-12.9.2/tools")
import probe_x as p

S = "emulator-5556"
p.S = S
p.ADB = ["adb", "-s", S]
SHOTS = "/workspace/chats/4a15090805ccd3ef8c08d65d/artifacts/phase-12.9.3/screens"
KEYS = {"up": 19, "down": 20, "left": 21, "right": 22, "ok": 23, "back": 4, "enter": 66}


def sh(*a):
    return p.sh(*a)


def keyboard():
    return "mInputShown=true" in sh("shell", "dumpsys input_method")


def texts(xml):
    return [t for t in re.findall(r'text="([^"]+)"', xml) if t]


def shot(name):
    data = subprocess.run(p.ADB + ["exec-out", "screencap", "-p"], capture_output=True).stdout
    with open("%s/%s.png" % (SHOTS, name), "wb") as f:
        f.write(data)


name = sys.argv[1]
steps = sys.argv[2:]
for i, k in enumerate(steps, start=1):
    sh("shell", "input keyevent %d" % KEYS.get(k, k))
    time.sleep(1.2)
    xml = p.dump()
    label = "%s-%d-%s" % (name, i, k)
    shot(label)
    print("%-22s keyboard=%-5s  texts=%s" % (label, keyboard(), texts(xml)[:6]))
