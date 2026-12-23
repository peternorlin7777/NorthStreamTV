"""Del B, second pass: the exact V6 case (RIGHT off the group filter) and V1 regression."""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import audit as a
from del_b import FILTER, SEARCH, goto_label, matches, step


def main():
    print("start:", a.focus_text())
    if not goto_label(SEARCH, keys=(a.KEY_DOWN,), limit=14):
        print("!! no channel search field")
        return 1

    print("-- down the column from the search field")
    for _ in range(9):
        f = a.focus()
        if f and matches(f["label"], FILTER):
            break
        before = a.focus_text()
        a.key(a.KEY_DOWN, 0.6)
        print("   DOWN  %-46s -> %s" % (before, a.focus_text()))
    f = a.focus()
    if not (f and matches(f["label"], FILTER)):
        print("!! no group filter")
        return 1
    a.shot("b6-filter-focused")

    print()
    print("=== V2: UP off the group filter (the channel keys sit above it)")
    step("b2-filter-up-exact", a.KEY_UP)
    step("b2-filter-back-down", a.KEY_DOWN)

    print()
    print("=== V6: RIGHT off the group filter goes to the channel list")
    row = step("b6-filter-right-exact", a.KEY_RIGHT)
    step("b6-row-left-back", a.KEY_LEFT)

    print()
    print("=== V1 regression: a group star keeps the focus in the rail")
    for name, code in (("v1-all-groups", a.KEY_DOWN), ("v1-favorites", a.KEY_DOWN)):
        step(name, code)
    # One more DOWN only if the filter is still focused.
    f = a.focus()
    if f and matches(f["label"], FILTER):
        step("v1-first-group", a.KEY_DOWN)
    step("v1-star", a.KEY_RIGHT)
    step("v1-star-ok", a.KEY_OK)
    print("last row seen:", row)
    return 0


if __name__ == "__main__":
    sys.exit(main())
