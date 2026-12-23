"""Del B: the group filter's own UP and RIGHT, measured exactly on the filter field."""
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import audit as a
from del_b import step


def main():
    a.p.sh("shell", "am force-stop com.northstream.tv")
    a.p.sh("shell", "am start -n com.northstream.tv/.MainActivity")
    time.sleep(11)
    print("nav:", a.nav_to("Live TV"))
    for _ in range(8):
        f = a.focus()
        if f and (f["label"] or "").startswith("Filter"):
            break
        before = a.focus_text()
        a.key(a.KEY_UP, 0.6)
        print("   UP    %-46s -> %s" % (before, a.focus_text()))
    f = a.focus()
    if not (f and (f["label"] or "").startswith("Filter")):
        print("!! the filter field was not focused:", a.focus_text())
        return 1
    a.shot("b4-filter-focused")

    print("=== V2: UP off the filter field")
    step("b4-filter-up", a.KEY_UP)
    step("b4-back-down", a.KEY_DOWN)

    print("=== V6: RIGHT off the filter field")
    step("b4-filter-right", a.KEY_RIGHT)
    step("b4-row-left", a.KEY_LEFT)

    print("=== V6: the same field's LEFT after a wrong turn is still a column control")
    step("b4-col-left", a.KEY_LEFT)
    return 0


if __name__ == "__main__":
    sys.exit(main())
