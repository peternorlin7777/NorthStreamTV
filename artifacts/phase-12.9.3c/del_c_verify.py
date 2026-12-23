"""Del C, komplettering: read-only check of what happens when the viewer moves the focus away
from the loading view before the download finishes.

Sends keys and reads the screen. Changes no code.
"""
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import audit as a

UPDATE = ("update now", "hämta nu")
UPDATING = ("updating", "hämtar")
LOADING = ("loading", "hämtar")


def label():
    hit = a.focus()
    return (hit["label"] or "") if hit else ""


def matches(needles):
    text = label().lower()
    return any(n in text for n in needles)


def wait_for(needles, limit=40, pause=0.5):
    for _ in range(limit):
        if matches(needles):
            return True
        time.sleep(pause)
    return False


def goto_refresh():
    if not matches(UPDATE):
        for _ in range(14):
            if matches(UPDATE):
                break
            a.key(a.KEY_UP, 0.4)
    if not matches(UPDATE):
        for _ in range(14):
            if matches(UPDATE):
                break
            a.key(a.KEY_DOWN, 0.5)
    return matches(UPDATE)


def watch(seconds, name):
    """Print the focused node once a second, so a forced focus move is visible."""
    seen = []
    for i in range(seconds):
        time.sleep(1.0)
        print("   t=%2ds %s" % (i + 1, a.focus_text()))
        seen.append(a.focus_text())
    a.shot(name)
    return seen


def main(key_name, key_code, kill_mock=False):
    print("fokus före:        ", a.focus_text())
    if not goto_refresh():
        print("!! Update now nåddes inte:", a.focus_text())
        return 1
    print("1 fokus före OK:   ", a.focus_text())

    a.key(a.KEY_OK, 0.3)
    print("2 direkt efter OK: ", a.focus_text())
    took = wait_for(LOADING, limit=20)
    print("3 laddningsvyn har fokus:", took, a.focus_text())
    a.shot("v3v-%s-loading" % key_name)

    before = a.focus_text()
    a.key(key_code, 0.5)
    print("4 %-5s: %s -> %s" % (key_name, before, a.focus_text()))
    a.shot("v3v-%s-away" % key_name)

    if kill_mock:
        # Break the download mid-flight: the answer then fails while the loading view is up.
        try:
            pids = [int(x) for x in open("/tmp/mockpids").read().split()]
        except Exception as exc:  # noqa: BLE001
            print("   kunde inte läsa /tmp/mockpids:", exc)
            pids = []
        for pid in pids:
            try:
                os.kill(pid, 15)
            except Exception:  # noqa: BLE001
                pass
        print("   mock stoppad mitt i hämtningen (pid %s)" % pids)

    print("5 fokus varje sekund medan hämtningen slutförs:")
    watch(30, "v3v-%s-end" % key_name)
    return 0


if __name__ == "__main__":
    mode = sys.argv[1] if len(sys.argv) > 1 else "LEFT"
    codes = {"LEFT": a.KEY_LEFT, "RIGHT": a.KEY_RIGHT, "UP": a.KEY_UP, "DOWN": a.KEY_DOWN}
    sys.exit(main(mode, codes[mode], kill_mock="--kill" in sys.argv))
