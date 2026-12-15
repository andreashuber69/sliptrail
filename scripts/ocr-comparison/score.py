"""Scores a lines file against the stored values: runs the parser (Probe.kt) and counts per field the receipts that are
right, missing, wrong but flagged (LOW/MEDIUM confidence) and wrong with HIGH confidence ("silent").
usage: score.py <out-dir> <lines-file> [-v]
Needs KOTLINC (the unpacked kotlinc) and build-probe.sh run for <out-dir>; -v lists every receipt with a problem."""
import os
import subprocess
import sys

from common import expected, load_truth, to_minute

out, lines = sys.argv[1:3]
truth, overrides = load_truth(out)
classpath = f'{out}/probe:{os.environ["KOTLINC"]}/lib/kotlin-stdlib.jar'
probe = subprocess.run(['java', '-cp', classpath, 'ProbeKt'], stdin=open(lines), capture_output=True, text=True, check=True).stdout

parsed = {}
for row in probe.splitlines():
    name, date, date_conf, time, time_conf, total, total_conf, cur, cur_conf = row.split('|')[:9]
    parsed[name] = dict(date=(date, date_conf), time=(time, time_conf), total=(total, total_conf), cur=(cur, cur_conf))

fields = ('date', 'time', 'total', 'cur')
count = {f: dict(right=0, missing=0, flagged=0, silent=0) for f in fields}
all_right = receipts_silent = scored = 0
for name in sorted(truth):
    exp, got = expected(truth, overrides, name), parsed.get(name, {})
    problems, silent = [], False
    for f in fields:
        if exp[f] is None:
            continue
        value, conf = got.get(f, ('-', '-'))
        value = to_minute(value) if f == 'time' else value
        if value == exp[f]:
            count[f]['right'] += 1
        elif value == '-':
            count[f]['missing'] += 1
            problems.append(f'{f}: missing')
        else:
            kind = 'silent' if conf == 'HIGH' else 'flagged'
            count[f][kind] += 1
            silent |= kind == 'silent'
            problems.append(f'{f}: {value} ({conf}), expected {exp[f]}')
    all_right += not problems
    receipts_silent += silent
    scored += 1
    if problems and '-v' in sys.argv:
        print(f'  {name}: ' + '; '.join(problems))

print(f'{lines}: {scored} receipts')
for f in fields:
    c = count[f]
    print(f"  {f:5s} right {c['right']:2d}/{sum(c.values())}  missing {c['missing']:2d}  wrong flagged {c['flagged']:2d}  wrong silent {c['silent']:2d}")
print(f'  all four right: {all_right}; receipts with a silent wrong field: {receipts_silent}')
