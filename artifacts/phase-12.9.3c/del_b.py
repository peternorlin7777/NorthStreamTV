"""Del B (V2 + V6) emulator verification: read-only, sends keys and reads the screen.

Every step is printed as  start control -> key -> end control  and screenshotted.
"""
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import audit as a

COLUMN_X2 = 700  # the group column ends near x=628 at 320 dpi


def in_column(node, slack=700):
    x1, y1, x2, y2 = node["bounds"]
    return x1 >= 200 and x2 <= slack


def goto_column(max_left=14):
    print("-- into the group column")
    for _ in range(max_left):
        f = a.focus()
        if f and in_column(f):
            return True
        before = a.focus_text()
        a.key(a.KEY_LEFT, 0.6)
        print("   LEFT  %-46s -> %s" % (before, a.focus_text()))
    f = a.focus()
    return bool(f and in_column(f))


def matches(label, needles):
    text = (label or "").lower()
    return any(n.lower() in text for n in needles)


def goto_label(needles, keys=(a.KEY_DOWN,), limit=14):
    if isinstance(needles, str):
        needles = [needles]
    for _ in range(limit):
        f = a.focus()
        if f and matches(f["label"], needles):
            return True
        before = a.focus_text()
        a.key(keys[0], 0.55)
        print("   %-6s%-46s -> %s" % (a.KEY_NAMES[keys[0]], before, a.focus_text()))
    f = a.focus()
    return bool(f and matches(f["label"], needles))


FILTER = ("group", "grupper")
SEARCH = ("search", "sök")


def step(name, code):
    start = a.focus_text()
    a.key(code, 0.9)
    end = a.focus_text()
    a.shot(name)
    print("%-26s %-52s --%s--> %s" % (name, start, a.KEY_NAMES[code], end))
    return end


def main():
    a.p.sh("shell", "am force-stop com.northstream.tv")
    a.p.sh("shell", "am start -n com.northstream.tv/.MainActivity")
    time.sleep(11)
    print("start:", a.focus_text())
    print("nav:", a.nav_to("Live TV"))
    found = goto_label(FILTER, keys=(a.KEY_UP,), limit=18) or goto_label(
        FILTER, keys=(a.KEY_DOWN,), limit=18
    )
    if not found:
        print("!! could not reach the group filter")
        return 1
    a.shot("b2-start-filter")

    print()
    print("=== V2: UP from the group filter")
    step("b2-filter-up", a.KEY_UP)
    step("b2-filter-down", a.KEY_DOWN)

    print()
    print("=== V6: RIGHT from the group filter")
    step("b6-filter-right", a.KEY_RIGHT)
    step("b6-row-left", a.KEY_LEFT)
    step("b6-filter-left", a.KEY_LEFT)

    print()
    print("=== V2: the header star is still reachable and no longer a dead end")
    if not goto_label(SEARCH, keys=(a.KEY_UP,), limit=18):
        print("!! could not reach the channel search field")
    a.shot("b2-search-start")
    step("b2-search-up", a.KEY_UP)
    step("b2-star-up", a.KEY_UP)
    step("b2-search-right", a.KEY_RIGHT)

    print()
    print("=== V1 regression: a group star still takes the focus in the rail")
    end = a.focus_text()
    print("grid row:", end)
    goto_column()
    if goto_label(FILTER, keys=(a.KEY_UP,), limit=18):
        step("v1-filter-down", a.KEY_DOWN)  # Alla grupper
        step("v1-filter-fav", a.KEY_DOWN)  # Favoriter
        step("v1-group", a.KEY_DOWN)  # the first group row
        step("v1-star-right", a.KEY_RIGHT)  # the group's star
        step("v1-star-ok", a.KEY_OK)
    return 0


if __name__ == "__main__":
    sys.exit(main())
