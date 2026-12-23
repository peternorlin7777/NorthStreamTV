#!/usr/bin/env python3
"""Phone check, playback failure: Try again retries, and Back closes the player."""
import re, sys, time
sys.path.insert(0, "/workspace/chats/4a15090805ccd3ef8c08d65d/artifacts/phase-12.9.2/tools")
import probe_x as p

S = "emulator-5558"
p.S = S
p.ADB = ["adb", "-s", S]


def texts(xml):
    return re.findall(r'text="([^"]+)"', xml)


def open_failure():
    p.sh("shell", "am force-stop com.northstream.tv")
    p.sh("shell", "am start -n com.northstream.tv/.MainActivity")
    time.sleep(6)
    for _ in range(12):
        xml = p.dump()
        if p.find_bounds(xml, text="Playback failed"):
            return xml
        b = None
        for t in ("Dead Stream", "Back to sources"):
            b = p.find_bounds(xml, text=t)
            if b:
                break
        if b:
            p.tap(b)
        time.sleep(3)
    return None


xml = open_failure()
print("failure panel first:", xml is not None)
retry = p.find_bounds(xml, text="Try again")
back = p.find_bounds(xml, text="Back")
print("retry:", retry, "back:", back)

# Try again: the panel must leave the failure state. The stream itself still
# refuses, so the panel comes back once the new attempt has failed.
p.tap(retry)
time.sleep(1.0)
mid = p.dump()
print("after Try again, panel still up:", p.find_bounds(mid, text="Playback failed") is not None)
print("texts after Try again:", texts(mid)[:8])
again = None
for _ in range(20):
    time.sleep(2)
    again = p.dump()
    if p.find_bounds(again, text="Playback failed"):
        break
print("failure came back after the retry:", again is not None
      and p.find_bounds(again, text="Playback failed") is not None)
print("retry focus still offered:", p.find_bounds(again, text="Try again") is not None)

# Back on the error panel closes the player, exactly as before.
b = p.find_bounds(again, text="Back")
if b:
    p.tap(b)
    time.sleep(3)
    xml = p.dump()
    print("player closed by Back:", "player_surface" not in xml
          and p.find_bounds(xml, desc="Close playback") is None)
    print("texts after Back:", texts(xml)[:8])
