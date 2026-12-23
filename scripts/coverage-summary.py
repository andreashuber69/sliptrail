"""Prints the totals of a JaCoCo XML report, and of each package of the app, as a Markdown table. With the XML of a report
without some counters as a second argument, it also says which lines only those counters ran."""
import collections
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


def run_lines(report):
    """The lines that ran, as (package, file, line number)."""
    return {
        (package.get("name"), file.get("name"), int(line.get("nr")))
        for package in report.findall("package")
        for file in package.findall("sourcefile")
        for line in file.findall("line")
        if int(line.get("ci")) > 0
    }


if len(sys.argv) > 2:
    only = run_lines(root) - run_lines(ET.parse(sys.argv[2]).getroot())
    print(f"\nLines that only the manual tests ran: {len(only)}")
    by_file = collections.Counter(f"{package}/{file}".removeprefix("app/sliptrail/") for package, file, _ in only)
    if by_file:
        print("\n| file | lines |\n| --- | --- |")
        for name, count in sorted(by_file.items(), key=lambda item: (-item[1], item[0])):
            print(f"| {name} | {count} |")
