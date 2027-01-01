#!/usr/bin/env python3
"""Writes the app's texts of a language as a script for Maestro, so that the screenshot flows can tap what the screen says in any language.

Usage: scripts/maestro-strings.py en|de|de-CH OUTPUT.js

A flow runs the output with `runScript` and then names a text by its resource name: `tapOn: "${output.s.accounts_new}"`, `output.p.count_pages.other`
for a plural. A text is a regular expression that matches exactly it; each placeholder is `{1}`, `{2}` and so on, which a flow replaces with what
stands there, or with `.*`: `"${output.s.field_options_for.replace('{1}', 'Familie')}"`.
"""
import json
import re
import sys
import xml.etree.ElementTree as ElementTree
from pathlib import Path

RES = Path(__file__).resolve().parent.parent / "app/src/main/res"
# The folders of a language, the later ones overriding: Android falls back the same way.
FOLDERS = {"en": ["values"], "de": ["values", "values-de"], "de-CH": ["values", "values-de", "values-de-rCH"]}
PLACEHOLDER = re.compile(r"%(?:(\d+)\$)?[sd]|%%")


def unescape(text: str) -> str:
    """A resource's text as the app shows it: Android's quotes and backslash escapes."""
    if len(text) > 1 and text[0] == text[-1] == '"':
        text = text[1:-1]
    return re.sub(r"\\(.)", lambda m: {"n": "\n", "t": "\t"}.get(m[1], m[1]), text)


def escape(text: str) -> str:
    """re.escape without the backslash before a space, which the logs of a run read better without."""
    return re.escape(text).replace("\\ ", " ")


def pattern(text: str) -> str:
    """The regular expression for a text, with its placeholders as {1}, {2}."""
    parts, last, count = [], 0, 0
    for match in PLACEHOLDER.finditer(text):
        parts.append(escape(text[last:match.start()]))
        if match[0] == "%%":
            parts.append("%")
        else:
            count += 1
            parts.append("{%s}" % (match[1] or count))
        last = match.end()
    parts.append(escape(text[last:]))
    return "".join(parts)


def texts(language: str) -> tuple[dict, dict]:
    strings, plurals = {}, {}
    for folder in FOLDERS[language]:
        for element in ElementTree.parse(RES / folder / "strings.xml").getroot():
            name = element.get("name")
            if element.tag == "string":
                strings[name] = pattern(unescape("".join(element.itertext())))
            elif element.tag == "plurals":
                plurals[name] = {item.get("quantity"): pattern(unescape("".join(item.itertext()))) for item in element}
    return strings, plurals


def main(language: str, output: str) -> None:
    strings, plurals = texts(language)
    Path(output).parent.mkdir(parents=True, exist_ok=True)
    Path(output).write_text(f"output.s = {json.dumps(strings)};\noutput.p = {json.dumps(plurals)};\n")


if __name__ == "__main__":
    main(*sys.argv[1:])
