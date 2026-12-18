"""Prints what a `uiautomator dump` (XML on stdin) holds: one line for every element that has a text, a description or an
id, with its bounds and flags (C clickable, F focused, X checked, - disabled). That is what Maestro can tap and assert."""
import sys
import xml.etree.ElementTree as ET

FLAGS = (("C", "clickable", True), ("F", "focused", True), ("X", "checked", True), ("-", "enabled", False))
for node in ET.parse(sys.stdin).iter("node"):
    a = node.attrib
    if a.get("text") or a.get("content-desc") or a.get("resource-id"):
        flags = "".join(flag for flag, key, wanted in FLAGS if (a.get(key) == "true") == wanted)
        kind = a.get("class", "").rsplit(".", 1)[-1]
        print(f"  {a.get('bounds', ''):24} {flags:3} {kind:14} text={a.get('text')!r} desc={a.get('content-desc')!r} id={a.get('resource-id')!r}")
