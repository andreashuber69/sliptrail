"""Runs Tesseract (hOCR output) on every photo of an export and writes its lines in probe format, with an angle per
line. Boxes are in the coordinates of the original photo, whatever the scale used for reading.
usage: tesseract_run.py <out-dir> <name> [--psm 6] [--scale 50] [--lang deu+eng+fra+ita] [--tessdata DIR]
                        [--convert 'ImageMagick options'] [--angles baseline|words|zero] [--jobs 4] [--no-run]
Writes <out-dir>/runs/<name>/<receipt>.hocr, meta.json (seconds and scale per photo) and lines.in.
--no-run converts the hOCR files of an earlier run again, for example with other --angles.
Needs tesseract and ImageMagick's convert on the path."""
import argparse
import html
import json
import math
import os
import re
import shutil
import subprocess
import tempfile
import time
from concurrent.futures import ThreadPoolExecutor

from common import load_truth

parser = argparse.ArgumentParser()
parser.add_argument('out')
parser.add_argument('name')
parser.add_argument('--psm', default='6')
parser.add_argument('--scale', type=float, default=100, help='percent; the photos are shrunk before reading')
parser.add_argument('--lang', default='deu+eng+fra+ita')
parser.add_argument('--tessdata', help='directory with the traineddata files and a copy of the stock configs/ folder')
parser.add_argument('--convert', default='', help='more ImageMagick options, applied before the scaling')
parser.add_argument('--angles', default='baseline', choices=['baseline', 'words', 'zero'])
parser.add_argument('--jobs', type=int, default=4)
parser.add_argument('--no-run', action='store_true')
args = parser.parse_args()

truth, _ = load_truth(args.out)
run = f'{args.out}/runs/{args.name}'
os.makedirs(run, exist_ok=True)
env = dict(os.environ, OMP_THREAD_LIMIT='1')  # one thread per photo: comparable times, and the jobs share the cores
if args.tessdata:
    env['TESSDATA_PREFIX'] = args.tessdata


def read_photo(receipt):
    tmp = tempfile.mkdtemp()
    try:
        image = f'{tmp}/in.jpg'
        subprocess.run(['convert', truth[receipt]['photo'], *args.convert.split(), '-resize', f'{args.scale}%', '-quality', '95', image], check=True)
        start = time.time()
        subprocess.run(
            ['tesseract', image, f'{run}/{receipt}', '-l', args.lang, '--psm', args.psm, '-c', 'hocr_font_info=0', 'hocr'],
            env=env, check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
        )
        return receipt, time.time() - start
    finally:
        shutil.rmtree(tmp)


def word_angle(words):
    """Degrees clockwise: least-squares slope of the word bottoms over the word centres; 0 for fewer than 3 words."""
    if len(words) < 3:
        return 0.0
    xs, ys = [(w[0] + w[2]) / 2 for w in words], [w[3] for w in words]
    mx, my = sum(xs) / len(xs), sum(ys) / len(ys)
    sxx = sum((x - mx) ** 2 for x in xs)
    return math.degrees(math.atan(sum((x - mx) * (y - my) for x, y in zip(xs, ys)) / sxx)) if sxx > 1 else 0.0


def hocr_lines(path, scale):
    """(text, box, angle) per hOCR line. The angle comes from the baseline slope of the line (hOCR) or the word boxes."""
    lines = []
    page = open(path).read()
    for line in re.finditer(r"<span class='ocr_line'[^>]*title=\"([^\"]*)\">(.*?)(?=<span class='ocr_line'|</p>|</div>)", page, re.S):
        title, body = line.groups()
        words = []
        for word in re.finditer(r"<span class='ocrx_word'[^>]*title=['\"]([^'\"]*)['\"][^>]*>(.*?)</span>", body, re.S):
            text = html.unescape(re.sub(r'<[^>]+>', '', word[2])).strip()
            if text:
                words.append((text, [int(v) for v in re.search(r'bbox (\d+) (\d+) (\d+) (\d+)', word[1]).groups()]))
        if not words:
            continue
        baseline = re.search(r'baseline (-?[\d.]+) (-?[\d.]+)', title)
        angle = {
            'baseline': math.degrees(math.atan(float(baseline[1]))) if baseline else 0.0,
            'words': word_angle([box for _, box in words]),
            'zero': 0.0,
        }[args.angles]
        box = [round(int(v) / scale) for v in re.search(r'bbox (\d+) (\d+) (\d+) (\d+)', title).groups()]
        lines.append((' '.join(text for text, _ in words), box, angle))
    return lines


if args.no_run:
    meta = json.load(open(f'{run}/meta.json'))
else:
    with ThreadPoolExecutor(args.jobs) as pool:
        meta = {r: dict(seconds=s, scale=args.scale / 100) for r, s in pool.map(read_photo, sorted(truth))}
    json.dump(meta, open(f'{run}/meta.json', 'w'))
    print(f"{args.name}: {sum(m['seconds'] for m in meta.values()) / len(meta):.2f} s per photo (one thread each)")

today = open(f'{args.out}/mlkit.in').readline().split()[2]
with open(f'{run}/lines.in', 'w') as f:
    for receipt in sorted(meta):
        f.write(f'=== {receipt} {today}\n')
        for text, (left, top, right, bottom), angle in hocr_lines(f'{run}/{receipt}.hocr', meta[receipt]['scale']):
            f.write(f'{left} {top} {right} {bottom} {angle:.4f}|{text}\n')
