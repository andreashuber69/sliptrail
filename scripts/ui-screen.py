"""Reads a `uiautomator dump` (XML on stdin) and prints what Maestro can use on that screen: one line for every element
that has a text, a description or an id, with its bounds and flags (C clickable, F focused, X checked, - disabled).
`ui-screen.py --tap ID` prints instead the centre of the element with that resource id, as "x y", or fails if there is none."""
import re
import sys
import xml.etree.ElementTree as ET

FLAGS = (("C", "clickable", True), ("F", "focused", True), ("X", "checked", True), ("-", "enabled", False))
nodes = [node.attrib for node in ET.parse(sys.stdin).iter("node")]

if len(sys.argv) == 3 and sys.argv[1] == "--tap":
    for a in nodes:
        if a.get("resource-id") == sys.argv[2]:
            x1, y1, x2, y2 = map(int, re.findall(r"\d+", a["bounds"]))
            print((x1 + x2) // 2, (y1 + y2) // 2)
            sys.exit(0)
    sys.exit(1)

for a in nodes:
    if a.get("text") or a.get("content-desc") or a.get("resource-id"):
        flags = "".join(flag for flag, key, wanted in FLAGS if (a.get(key) == "true") == wanted)
        kind = a.get("class", "").rsplit(".", 1)[-1]
        print(f"  {a.get('bounds', ''):24} {flags:3} {kind:14} text={a.get('text')!r} desc={a.get('content-desc')!r} id={a.get('resource-id')!r}")
