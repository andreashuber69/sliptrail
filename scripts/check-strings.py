#!/usr/bin/env python3
"""Fails if the app's Kotlin code has a text that the user reads written as a literal, or a plural built by hand.

Every text goes into app/src/main/res/values/strings.xml (and its translations) and is read with stringResource,
pluralStringResource or, where no composable is at hand, UiText. This reads the sources, not an APK, and flags:
- a string literal with a letter in the text argument of Text(, Check(, showSnackbar(, Toast.makeText(, DropdownField(,
  MarginField(, OverflowButton(, LabelDialog(, AccountDialog( and AmountField(, and in the named arguments contentDescription, label,
  title, placeholder, supportingText, text, message and description (a lambda is read as the code it holds);
- a choice between literals on a count: `if (n == 1) "photo" else "photos"`, `== 1 -> "photo"`;
- Locale.getDefault( anywhere but in ui/AppLocale.kt, the one source of the app's locale.
A new composable with a text parameter goes into SINKS. Phase 11 moves the files in PENDING one package at a time: a file there
may still have literals, and the check fails when one of them has none left, so that the list only gets shorter.
Usage: scripts/check-strings.py [source directory]"""
import re
import sys
from pathlib import Path

SINKS = {
    "Text": [0], "Check": [0], "showSnackbar": [0], "makeText": [1], "DropdownField": [0], "MarginField": [0],
    "OverflowButton": [0], "LabelDialog": [0, 1], "AccountDialog": [0], "AmountField": [0],
}
NAMED = {"contentDescription", "label", "title", "placeholder", "supportingText", "text", "message", "description"}
PENDING = {
    "app/sliptrail/ShareActivity.kt",
    "app/sliptrail/scan/PageList.kt",
    "app/sliptrail/scan/ReceiptScanner.kt",
    "app/sliptrail/selftest/SelfTestScreen.kt",
    "app/sliptrail/ui/BackupScreen.kt",
    "app/sliptrail/ui/CameraScreen.kt",
    "app/sliptrail/ui/CategoryField.kt",
    "app/sliptrail/ui/ExpenseEditScreen.kt",
    "app/sliptrail/ui/ExpenseListScreen.kt",
    "app/sliptrail/ui/FilterDialog.kt",
    "app/sliptrail/ui/MisreadReport.kt",
    "app/sliptrail/ui/PagesScreen.kt",
    "app/sliptrail/ui/PhotoViewer.kt",
    "app/sliptrail/ui/ReportScreen.kt",
    "app/sliptrail/ui/ReviewScreen.kt",
    "app/sliptrail/ui/SharedScreen.kt",
    "app/sliptrail/ui/TagField.kt",
}

PLURAL = re.compile(r'(?:[=!]=|>)\s*1L?\s*\)\s*\{?\s*"|[=!]=\s*1L?\s*->\s*"')
LETTER = re.compile(r"[^\W\d_]")


def skip_string(code, i):
    """Returns the index after the string literal that starts at i, and the texts of the literal and of the literals in its templates."""
    triple = code.startswith('"""', i)
    i += 3 if triple else 1
    text, found = [], []
    while i < len(code):
        c = code[i]
        if triple and code.startswith('"""', i):
            return i + 3, ["".join(text)] + found
        if not triple and c == '"':
            return i + 1, ["".join(text)] + found
        if c == "\\" and not triple:
            i += 2
        elif c == "$" and code.startswith("${", i):
            depth, j = 1, i + 2
            while j < len(code) and depth:
                if code[j] == '"':
                    j, inner = skip_string(code, j)
                    found += inner
                    continue
                depth += (code[j] == "{") - (code[j] == "}")
                j += 1
            i = j
        elif c == "$":
            i += 1
            while i < len(code) and (code[i].isalnum() or code[i] == "_"):
                i += 1
        else:
            text.append(c)
            i += 1
    return i, ["".join(text)] + found


def blank(code):
    """The code with comments and character literals made blank, so that nothing in them is read as code; strings stay."""
    out, i = [], 0
    while i < len(code):
        if code.startswith("//", i):
            j = code.find("\n", i)
            j = len(code) if j < 0 else j
        elif code.startswith("/*", i):
            j = code.find("*/", i)
            j = len(code) if j < 0 else j + 2
        elif code[i] == '"':
            j, _ = skip_string(code, i)
            out.append(code[i:j])
            i = j
            continue
        elif code[i] == "'" and re.match(r"'(?:\\.[^']*|[^\\'])'", code[i:i + 8]):
            j = code.index("'", i + 2) + 1
        else:
            out.append(code[i])
            i += 1
            continue
        out.append(re.sub(r"[^\n]", " ", code[i:j]))
        i = j
    return "".join(out)


def end_of_argument(code, i):
    """The index where the argument that starts at i ends: a comma or a closing bracket that no bracket of it holds."""
    depth = 0
    while i < len(code):
        c = code[i]
        if c == '"':
            i, _ = skip_string(code, i)
            continue
        if c in "([{":
            depth += 1
        elif c in ")]}":
            if depth == 0:
                break
            depth -= 1
        elif c == "," and depth == 0:
            break
        i += 1
    return i


def arguments(code, start):
    """The top-level arguments of the call whose '(' is at start, as (offset, text)."""
    args, begin = [], start + 1
    while True:
        end = end_of_argument(code, begin)
        args.append((begin, code[begin:end]))
        if end >= len(code) or code[end] != ",":
            return [a for a in args if a[1].strip()]
        begin = end + 1


def has_text(expression):
    """Whether a string literal in the expression holds a letter."""
    i = 0
    while i < len(expression):
        if expression[i] == '"':
            i, texts = skip_string(expression, i)
            if any(LETTER.search(t) for t in texts):
                return True
        else:
            i += 1
    return False


def problems(code, name):
    code = blank(code)
    line = lambda offset: code.count("\n", 0, offset) + 1
    found = {}
    for m in re.finditer(r"(?<!\w)(" + "|".join(SINKS) + r")\(", code):
        name = m.group(1)
        if re.match(r"\s*(?:private |internal |inline )*fun\b", code[max(0, m.start() - 20):m.start()]):
            continue
        for index, (offset, argument) in enumerate(arguments(code, m.end() - 1)):
            named = re.match(r"\s*(\w+)\s*=(?!=)\s*", argument)
            if (index in SINKS[name] if not named else named.group(1) == "text") and has_text(argument[named.end():] if named else argument):
                found[line(offset)] = "a text literal in " + name + "("
    for m in re.finditer(r"[(,]\s*(" + "|".join(NAMED) + r")\s*=(?!=)\s*", code):
        value = code[m.end():end_of_argument(code, m.end())]
        if not value.lstrip().startswith("{") and has_text(value):
            found[line(m.end())] = "a text literal as " + m.group(1)
    for m in PLURAL.finditer(code):
        found[line(m.start())] = "a plural built by hand: use a plurals resource"
    if name != "app/sliptrail/ui/AppLocale.kt":
        for m in re.finditer(r"Locale\.getDefault\(", code):
            found[line(m.start())] = "Locale.getDefault(: the locale comes from AppLocale"
    return found


def main():
    root = Path(sys.argv[1] if len(sys.argv) > 1 else "app/src/main/kotlin")
    failures = []
    for path in sorted(root.rglob("*.kt")):
        name = str(path.relative_to(root))
        found = problems(path.read_text(), name)
        if name in PENDING:
            if not found:
                failures.append(f"{name}: no literal text left; take it out of PENDING in scripts/check-strings.py")
        else:
            failures += [f"{name}:{n}: {what}" for n, what in sorted(found.items())]
    for name in sorted(PENDING - {str(p.relative_to(root)) for p in root.rglob("*.kt")}):
        failures.append(f"{name}: in PENDING, but there is no such file")
    if failures:
        print("\n".join(failures))
        print("Texts belong in app/src/main/res/values/strings.xml; see scripts/check-strings.py")
        sys.exit(1)


main()
