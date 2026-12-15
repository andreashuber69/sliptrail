"""Shared helpers of the OCR comparison scripts: the stored values, their overrides and the lines file format."""
import json
import os


def load_truth(out):
    """The stored values (truth.json, written by export_backup.py) and the optional overrides.json:
    {"total": {"r02": 5125}, "field": {"r28": {"time": "19:42"}, "r26": {"time": null}}}
    The first corrects a total in minor units, the second a date/time/cur; null leaves the field out of the scoring."""
    truth = json.load(open(f'{out}/truth.json'))
    path = f'{out}/overrides.json'
    return truth, json.load(open(path)) if os.path.exists(path) else {}


def to_minute(time):
    """HH:MM[:SS] as HH:MM, seconds rounded as the parser does; '-' stays."""
    if time in (None, '-'):
        return time
    hours, minutes, *seconds = map(int, time.split(':'))
    total = (hours * 60 + minutes + (1 if seconds and seconds[0] >= 30 else 0)) % 1440
    return f'{total // 60:02d}:{total % 60:02d}'


def expected(truth, overrides, receipt):
    """What the parser should read: date as ISO, time as HH:MM, total as printed (two decimals), cur; None = not scored."""
    t = truth[receipt]
    minor = overrides.get('total', {}).get(receipt, t['total'])
    exp = dict(date=t['date'], time=to_minute(t['time'] or '-'), total='%.2f' % (minor / 100), cur=t['currency'])
    exp.update(overrides.get('field', {}).get(receipt, {}))
    return exp


def read_lines(path):
    """A lines file: blocks of `=== <receipt> <today>` followed by `left top right bottom angle|text` lines.
    Returns {receipt: [text, ...]}."""
    blocks, current = {}, None
    for line in open(path):
        line = line.rstrip('\n')
        if line.startswith('=== '):
            current = blocks.setdefault(line[4:].split()[0], [])
        elif current is not None and '|' in line:
            current.append(line.split('|', 1)[1])
    return blocks
