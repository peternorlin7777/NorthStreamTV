"""Del B, final pass: a fresh start, the filter's four arrows, the star loop and V1."""
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import audit as a
from del_b import FILTER, SEARCH, goto_label, matches, step


def main():
    a.p.sh("shell", "am force-stop com.northstream.tv")
    a.p.sh("shell", "am start -n com.northstream.tv/.MainActivity")
    time.sleep(11)
    print("nav:", a.nav_to("Live TV"))
    if not goto_label(FILTER, keys=(a.KEY_UP,), limit=18):
        print("!! no group filter")
        return 1
    a.shot("b6-filter-start")

    print()
    print("=== V2: UP off the group filter")
    step("b2-filter-up", a.KEY_UP)
    step("b2-filter-down", a.KEY_DOWN)

    print()
    print("=== V6: RIGHT off the group filter, and LEFT back")
    step("b6-filter-right", a.KEY_RIGHT)
    step("b6-row-left", a.KEY_LEFT)
    step("b6-col-left", a.KEY_LEFT)

    print()
    print("=== V2: the header star is reachable from the search field and is no dead end")
    if not goto_label(SEARCH, keys=(a.KEY_UP,), limit=12):
        print("!! no channel search field")
        return 1
    a.shot("b2-search-start")
    step("b2-search-up", a.KEY_UP)
    step("b2-star-up", a.KEY_UP)
    step("b2-search-right", a.KEY_RIGHT)
    step("b2-row-left", a.KEY_LEFT)

    print()
    print("=== V1 regression: the group star keeps the focus in the rail")
    if not goto_label(FILTER, keys=(a.KEY_DOWN,), limit=18):
        print("!! no group filter on the way back")
        return 1
    for name, code in (
        ("v1-all-groups", a.KEY_DOWN),
        ("v1-favorites", a.KEY_DOWN),
        ("v1-first-group", a.KEY_DOWN),
        ("v1-star", a.KEY_RIGHT),
        ("v1-star-ok", a.KEY_OK),
    ):
        step(name, code)
    return 0


if __name__ == "__main__":
    sys.exit(main())
