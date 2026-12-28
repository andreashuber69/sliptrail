"""Prints the totals of a JaCoCo XML report, and of each package of the app, as a Markdown table, and the lines that no
counters ran, by file and as ranges."""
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


def missed_lines(report):
    """For each file with lines that no counters ran: its name, how many they are and their line numbers as ranges. A range ends
    at a line that ran; the lines without code (blank, comment, a brace) are not in the report, so a range may span some."""
    for package in report.findall("package"):
        for file in package.findall("sourcefile"):
            ranges, count, current = [], 0, None
            for line in sorted(file.findall("line"), key=lambda line: int(line.get("nr"))):
                number = int(line.get("nr"))
                if int(line.get("ci")) > 0:
                    current = None
                    continue
                count += 1
                if current is None:
                    current = [number, number]
                    ranges.append(current)
                current[1] = number
            if count:
                name = f"{package.get('name')}/{file.get('name')}".removeprefix("app/sliptrail/")
                yield name, count, ", ".join(str(first) if first == last else f"{first}-{last}" for first, last in ranges)


lines = sorted(missed_lines(root), key=lambda item: (-item[1], item[0]))
print(f"\nLines that no test ran: {sum(count for _, count, _ in lines)}")
if lines:
    print("\n| file | lines | line numbers |\n| --- | --- | --- |")
    for name, count, ranges in lines:
        print(f"| {name} | {count} | {ranges} |")
