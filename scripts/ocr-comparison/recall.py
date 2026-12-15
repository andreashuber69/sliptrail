"""OCR-level recall, independent of the parser: does the expected total, date and time appear anywhere in the text
of a lines file? Separates what the engine misreads from what the parser makes of it.
usage: recall.py <out-dir> <lines-file> [-v]"""
import re
import sys

from common import expected, load_truth, read_lines

out, path = sys.argv[1:3]
truth, overrides = load_truth(out)
text = {name: '\n'.join(lines) for name, lines in read_lines(path).items()}
found = dict(total=0, date=0, time=0)
scored = dict(total=0, date=0, time=0)
for name in truth:
    exp = expected(truth, overrides, name)
    whole, cents = exp['total'].split('.')
    year, month, day = exp['date'].split('-')
    patterns = dict(
        total=rf'(?<!\d){whole}\s*[.,:]\s*{cents}(?!\d)',
        date=rf'(?<!\d)0?{int(day)}\s*[./\-]\s*0?{int(month)}\s*[./\-]\s*({year}|{year[2:]})(?!\d)',
    )
    if exp['time'] not in (None, '-'):
        # a time printed with seconds is rounded by the parser, so the text may show either minute
        times = {exp['time'], (truth[name]['time'] or exp['time'])[:5]} if 'time' not in overrides.get('field', {}).get(name, {}) else {exp['time']}
        patterns['time'] = '|'.join(rf'(?<!\d){t[:2]}\s*[:.;]\s*{t[3:]}(?!\d)' for t in times)
    for field, pattern in patterns.items():
        scored[field] += 1
        if re.search(pattern, text.get(name, '')):
            found[field] += 1
        elif '-v' in sys.argv:
            print(f'  {name}: {field} not in the text')
print(path + ': ' + '  '.join(f'{f} {found[f]}/{scored[f]}' for f in found))
