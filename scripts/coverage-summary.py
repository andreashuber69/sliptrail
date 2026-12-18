"""Prints the totals of a JaCoCo XML report, and of each package of the app, as a Markdown table."""
import sys
import xml.etree.ElementTree as ET


def row(name, element):
    cells = []
    for kind in ("INSTRUCTION", "BRANCH", "LINE"):
        counter = next((c for c in element.findall("counter") if c.get("type") == kind), None)
        covered, missed = (int(counter.get("covered")), int(counter.get("missed"))) if counter is not None else (0, 0)
        cells.append(f"{100 * covered / (covered + missed):.1f} %" if covered + missed else "-")
    return f"| {name} | " + " | ".join(cells) + " |"


root = ET.parse(sys.argv[1]).getroot()
print("| | instructions | branches | lines |\n| --- | --- | --- | --- |")
print(row("**all**", root))
for package in sorted(root.findall("package"), key=lambda p: p.get("name")):
    print(row(package.get("name").replace("/", "."), package))
