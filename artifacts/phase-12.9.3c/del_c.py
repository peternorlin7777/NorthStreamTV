"""Del C (V3): the focus on Update now while the catalogue download runs.

Read-only: the script sends keys and reads the screen. The mock in many_groups_mock.py makes the
download slow with MOCK_DELAY, so the busy window is long enough to read.
"""
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import audit as a

UPDATE = ("update now", "hämta nu")
UPDATING = ("updating", "hämtar")
FILTER = ("filter groups", "filtrera grupper")
SEARCH = ("search channel", "sök kanal")


def label():
    hit = a.focus()
    return (hit["label"] or "") if hit else ""


def matches(needles):
    text = label().lower()
    return any(n in text for n in needles)


def wait_for(needles, limit=30, pause=0.7):
    for _ in range(limit):
        if matches(needles):
            return True
        time.sleep(pause)
    return False


def goto_refresh():
    """Walk the column down from the channel search field to the refresh button."""
    if not matches(UPDATE):
        for _ in range(10):
            if matches(UPDATE):
                break
            a.key(a.KEY_DOWN, 0.5)
    return matches(UPDATE)


def main(mode):
    print("start:", a.focus_text())
    if not goto_refresh():
        print("!! Update now was not reached:", a.focus_text())
        return 1
    print("1  fokus före:        ", a.focus_text())
    a.shot("v3-before-%s" % mode)

    a.key(a.KEY_OK, 0.3)
    print("2  direkt efter OK:   ", a.focus_text())
    a.shot("v3-during-%s" % mode)

    busy_seen = matches(UPDATING)
    print("3  pagaende:          ", a.focus_text(), "(updating-label: %s)" % busy_seen)

    done = wait_for(UPDATE, limit=40, pause=0.7)
    print("4  klar:              ", a.focus_text(), "(tillbaka till Update now: %s)" % done)
    a.shot("v3-after-%s" % mode)

    # A second press must work again (retry after a failure, new run after a success).
    a.key(a.KEY_OK, 0.3)
    print("5  andra tryckningen: ", a.focus_text())
    a.shot("v3-second-%s" % mode)
    again = wait_for(UPDATE, limit=40, pause=0.7)
    print("6  klar igen:         ", a.focus_text(), "(tillbaka: %s)" % again)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1] if len(sys.argv) > 1 else "ok"))
