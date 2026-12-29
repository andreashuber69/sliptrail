"""Reads a `uiautomator dump` (XML on stdin) and prints what Maestro can use on that screen: one line for every element
that has a text, a description or an id, or that can be checked, with its depth in the tree, its bounds and its flags
(C clickable, K checkable, X checked, F focused, - disabled). What is in the notification shade is left out: its texts
are private, and the output ends up in logs and issues.
`ui-screen.py --tap ID` prints instead the center of the element with that resource id, as "x y", or fails if there is none."""
import re
import sys
import xml.etree.ElementTree as ET

FLAGS = (("C", "clickable", True), ("K", "checkable", True), ("X", "checked", True), ("F", "focused", True), ("-", "enabled", False))
root = ET.parse(sys.stdin).getroot()

if len(sys.argv) == 3 and sys.argv[1] == "--tap":
    for node in root.iter("node"):
        a = node.attrib
        if a.get("resource-id") == sys.argv[2]:
            x1, y1, x2, y2 = map(int, re.findall(r"\d+", a["bounds"]))
            print((x1 + x2) // 2, (y1 + y2) // 2)
            sys.exit(0)
    sys.exit(1)


def walk(node, depth):
    if node.get("resource-id") == "com.android.systemui:id/notification_stack_scroller":
        print(f"  {depth:2} (the notification shade is open; its texts are left out)")
        return
    if node.tag == "node":
        a = node.attrib
        if a.get("text") or a.get("content-desc") or a.get("resource-id") or a.get("checkable") == "true":
            flags = "".join(flag for flag, key, wanted in FLAGS if (a.get(key) == "true") == wanted)
            kind = a.get("class", "").rsplit(".", 1)[-1]
            print(f"  {depth:2} {a.get('bounds', ''):24} {flags:4} {kind:14} text={a.get('text')!r} desc={a.get('content-desc')!r} id={a.get('resource-id')!r}")
    for child in node:
        walk(child, depth + 1)


walk(root, 0)
