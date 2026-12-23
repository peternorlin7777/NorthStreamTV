#!/usr/bin/env python3
"""Phone check, normal playback: the overlay still auto-hides and a tap brings it back."""
import sys, time
sys.path.insert(0, "/workspace/chats/4a15090805ccd3ef8c08d65d/artifacts/phase-12.9.2/tools")
import probe_x as p

p.S = "emulator-5558"
p.ADB = ["adb", "-s", p.S]

if not p.open_player():
    sys.exit("could not reach the player")

# Let the normal 6.5 s auto-hide run out; do not touch the screen.
time.sleep(9)
xml = p.dump()
print("X nodes after 9 s idle:", xml.count('content-desc="Close playback"'))
print("X bounds after 9 s idle:", p.find_bounds(xml, desc="Close playback"))
print("play/pause still present:", p.find_bounds(xml, desc="Pause") is not None
      or "btn_play_pause" in xml)

# A tap on the picture must bring the overlay back, as before.
p.sh("shell", "input tap 540 700")
time.sleep(1.5)
xml = p.dump()
print("X nodes after a tap:", xml.count('content-desc="Close playback"'))
print("X bounds after a tap:", p.find_bounds(xml, desc="Close playback"))
