#!/usr/bin/env python3
"""Phone check of the Xtream login form at one font scale.

Usage: check_xtream_phone.py 1.5

1 open the form, 2 check fields and buttons, 3 type in the profile name,
4 move with the keyboard and keep the values, 5 BACK closes only the keyboard,
6 Connect with the keyboard open, 7 keyboard closes and the account is checked,
8 no focus left in a hidden field, 9 the action row stays usable.
"""
import re, subprocess, sys, time
sys.path.insert(0, "/workspace/chats/4a15090805ccd3ef8c08d65d/artifacts/phase-12.9.2/tools")
import probe_x as p

S = "emulator-5558"
p.S = S
p.ADB = ["adb", "-s", S]
SHOTS = "/workspace/chats/4a15090805ccd3ef8c08d65d/artifacts/phase-12.9.2/screens"
SCALE = sys.argv[1] if len(sys.argv) > 1 else "1.5"
TAG = "phone-%sx" % SCALE.replace(".", "")
URL = "http://10.0.2.2:8089"


def shot(name):
    data = subprocess.run(p.ADB + ["exec-out", "screencap", "-p"], capture_output=True).stdout
    with open("%s/%s-%s.png" % (SHOTS, TAG, name), "wb") as f:
        f.write(data)
    print("  screenshot:", "%s-%s.png" % (TAG, name))


def sh(*a):
    return p.sh(*a)


def keyboard_up():
    m = re.findall(r"mInputShown=(\w+)", sh("shell", "dumpsys input_method"))
    return m[-1] == "true" if m else False


def nodes(xml):
    return re.findall(r"<node[^>]*>", xml)


def texts(xml):
    return [t for t in re.findall(r'text="([^"]+)"', xml) if t]


def bounds_of(tag):
    b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', tag)
    return tuple(int(v) for v in b.groups()) if b else None


def find(xml, needle, attr="text", exact=False):
    for tag in nodes(xml):
        m = re.search(r' %s="([^"]*)"' % attr, tag)
        if not m:
            continue
        value = m.group(1)
        if (value == needle) if exact else (needle.lower() in value.lower()):
            return bounds_of(tag)
    return None


def edit_fields(xml):
    out = []
    for tag in nodes(xml):
        if 'class="android.widget.EditText"' in tag:
            t = re.search(r' text="([^"]*)"', tag)
            out.append((t.group(1) if t else "", bounds_of(tag)))
    return out


def focused(xml):
    for tag in nodes(xml):
        if 'focused="true"' in tag:
            t = re.search(r' text="([^"]*)"', tag)
            c = re.search(r'class="([^"]*)"', tag)
            d = re.search(r'content-desc="([^"]*)"', tag)
            return "text=%r desc=%r class=%s" % (t.group(1) if t else "",
                                                 d.group(1) if d else "",
                                                 c.group(1) if c else "")
    return "none"


def focused_edit(xml):
    for tag in nodes(xml):
        if 'focused="true"' in tag and 'class="android.widget.EditText"' in tag:
            return bounds_of(tag)
    return None


def type_text(text):
    for ch in text:
        if ch == " ":
            sh("shell", "input keyevent 62")
        else:
            sh("shell", "input text '%s'" % ch)
        time.sleep(0.08)


def step(msg):
    print("\n== " + msg)


def open_form():
    xml = p.dump()
    if not find(xml, "Add Xtream Codes"):
        for _ in range(6):
            b = find(xml, "Back to sources")
            if b:
                p.tap(b)
            time.sleep(3)
            xml = p.dump()
            if find(xml, "Add Xtream Codes"):
                break
    p.tap(find(xml, "Add Xtream Codes"))
    time.sleep(3)
    return p.dump()


# --- setup -------------------------------------------------------------------
sh("shell", "settings put system font_scale %s" % SCALE)
sh("shell", "am force-stop com.northstream.tv")
sh("shell", "am start -n com.northstream.tv/.MainActivity")
time.sleep(8)
print("font scale on device:", sh("shell", "settings get system font_scale").strip())

# --- 1. open the form --------------------------------------------------------
step("1. open Add Xtream Codes")
xml = open_form()
print("  title and intro:", texts(xml)[:2])
shot("1-open")

# --- 2. every field and button is there --------------------------------------
step("2. fields and buttons in the opened form")
for label in ("PROFILE NAME", "SERVER ADDRESS", "USERNAME", "PASSWORD"):
    print("  label %-15s %s" % (label, find(xml, label)))
for label in ("Cancel", "Save", "Connect"):
    print("  button %-8s %s" % (label, find(xml, label, exact=True)))
print("  edit fields visible:", len(edit_fields(xml)))

# --- 3. open the keyboard and type the profile name --------------------------
step("3. type in the profile name field")
p.tap(edit_fields(xml)[0][1])
time.sleep(1.2)
print("  keyboard shown:", keyboard_up())
type_text("Min profil")
time.sleep(1)
xml = p.dump()
print("  name field:", edit_fields(xml)[0])
print("  keyboard shown:", keyboard_up())

# --- 4. move with the keyboard; every value is kept --------------------------
step("4. move with the keyboard")
values = [(URL, "server"), ("tvtest", "username"), ("tvtest", "password")]
for value, label in values:
    sh("shell", "input keyevent 61")   # TAB to the next field
    time.sleep(1.0)
    fx = focused_edit(p.dump())
    if fx is None:
        print("  %-8s focus left the fields" % label)
        continue
    type_text(value)
    time.sleep(0.6)
    xml = p.dump()
    got = [f for f in edit_fields(xml) if f[1] == fx]
    print("  %-8s typed %-22r field shows %r focused=%s"
          % (label, value, got[0][0] if got else "?", focused_edit(xml) == fx))
print("  fields in view now:", edit_fields(p.dump()))
print("  password label visible:", find(p.dump(), "PASSWORD") is not None)
shot("4-after-typing")

# --- 5. BACK closes the keyboard, not the dialog -----------------------------
step("5. BACK")
sh("shell", "input keyevent 4")
time.sleep(1.5)
xml = p.dump()
print("  keyboard shown:", keyboard_up())
print("  dialog still up:", find(xml, "Connect", exact=True) is not None)
print("  fields in view after BACK:", edit_fields(xml))

# --- 6. Connect with the keyboard open ---------------------------------------
step("6. reopen the keyboard and press Connect with it open")
fx = focused_edit(xml) or edit_fields(xml)[-1][1]
p.tap(fx)
time.sleep(1.2)
print("  keyboard shown:", keyboard_up())
xml = p.dump()
connect = find(xml, "Connect", exact=True)
print("  connect bounds with the keyboard up:", connect)
shot("6-keyboard-up")
p.tap(connect)
time.sleep(5)

# --- 7. keyboard closed, account checked -------------------------------------
step("7. after Connect")
xml = p.dump()
print("  keyboard shown:", keyboard_up())
print("  status:", [t for t in texts(xml) if "Connected" in t or "Could not" in t][:2])
print("  focused:", focused(xml))
shot("7-after-connect")

# --- 8. no focus left in a hidden field --------------------------------------
step("8. focus and keyboard after Connect")
time.sleep(2)
xml = p.dump()
print("  focused:", focused(xml))
print("  focused field:", focused_edit(xml))
print("  keyboard shown:", keyboard_up())

# --- 9. action row, then Save proves the name survived -----------------------
step("9. action row at this text size")
for label in ("Cancel", "Save", "Connect"):
    print("  %-8s %s" % (label, find(xml, label, exact=True)))
print("  window:", sh("shell", "wm size").strip())
shot("9-actions")

step("Save with the keyboard closed")
b = find(xml, "Save", exact=True)
p.tap(b)
time.sleep(4)
xml = p.dump()
print("  texts after Save:", texts(xml)[:10])
print("  saved profile named 'Min profil':", "Min profil" in xml)

step("Cancel closes the form")
xml = open_form()
print("  form reopened:", find(xml, "Connect", exact=True) is not None)
p.tap(find(xml, "Cancel", exact=True))
time.sleep(2)
xml = p.dump()
print("  form gone:", find(xml, "Connect", exact=True) is None
      and find(xml, "PROFILE NAME") is None)
