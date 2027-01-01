#!/usr/bin/env python3
"""Makes one page of the pictures of a language, each state with the normal font beside the largest one.

Usage: scripts/screenshot-page.py DIR OUTPUT.html        (needs Pillow)

DIR is build/screenshots/<language> as screenshots.sh leaves it: a folder per font with the pictures, named NN-SS-state, a long
screen NN-SS-state_1 to _5, and failed.txt with the walks that failed. The page is one file, with the pictures in it.
"""
import base64
import html
import io
import re
import sys
from pathlib import Path

from PIL import Image, ImageChops

FONTS = [("normal", "Normal font"), ("large", "Largest font")]
WIDTH = 504  # half the width of the phone that the emulator stands for
STATUS_BAR = 60  # of the scaled picture, left out when two pictures are compared
NAME = re.compile(r"(?P<state>\d\d-\d\d-.+?)(?:_(?P<part>\d+))?")

NOT_PICTURED = (
    "Android's own screens (file, photo and camera pickers, permission and screen-lock prompts, the uninstall prompt), toasts, "
    "the progress bars and reading spinners that pass in a moment, and errors that need a broken camera, full storage or too little memory."
)

STYLE = """
:root { color-scheme: dark light; }
body { font: 15px/1.4 system-ui, sans-serif; margin: 24px; }
h2 { font-size: 16px; margin: 32px 0 8px; }
.fonts { display: flex; flex-wrap: wrap; gap: 32px; align-items: flex-start; }
.font { display: flex; flex-wrap: wrap; gap: 8px; align-content: flex-start; }
.font > span { flex-basis: 100%; opacity: .7; }
img { width: 300px; height: auto; border: 1px solid #8886; border-radius: 8px; }
.failed { color: #e5484d; font-weight: 600; }
"""


def load(path: Path) -> Image.Image:
    image = Image.open(path).convert("RGB")
    return image.resize((WIDTH, round(image.height * WIDTH / image.width)), Image.LANCZOS)


def same(a: Image.Image, b: Image.Image) -> bool:
    """Whether two pictures show the same, but for the status bar and something as small as a blinking cursor."""
    if a.size != b.size:
        return False
    box = (0, STATUS_BAR, a.width, a.height)
    differs = ImageChops.difference(a.crop(box), b.crop(box)).convert("L").point(lambda v: 255 if v > 24 else 0)
    return differs.histogram()[255] < 0.001 * differs.width * differs.height


def states(folder: Path) -> dict[str, list[Image.Image]]:
    """The pictures of one font by state, those of a long screen in order and without repeats."""
    found = {}
    for path in folder.glob("*.png"):
        match = NAME.fullmatch(path.stem)
        if match:
            found.setdefault(match["state"], []).append((int(match["part"] or 0), path))
    result = {}
    for state, parts in found.items():
        images = []
        for _, path in sorted(parts):
            image = load(path)
            if not images or not same(images[-1], image):
                images.append(image)
        result[state] = images
    return result


def tag(image: Image.Image) -> str:
    data = io.BytesIO()
    image.save(data, "WEBP", quality=80)
    return f'<img loading="lazy" width="{image.width}" height="{image.height}" src="data:image/webp;base64,{base64.b64encode(data.getvalue()).decode()}">'


def page(folder: Path, title: str) -> str:
    fonts = [(name, label, folder / name) for name, label in FONTS if (folder / name).is_dir()]
    pictures = {name: states(path) for name, _, path in fonts}
    out = [f'<!doctype html><meta charset="utf-8"><title>{html.escape(title)}</title><style>{STYLE}</style><h1>{html.escape(title)}</h1>']
    for name, label, path in fonts:
        failed = (path / "failed.txt").read_text().split() if (path / "failed.txt").exists() else []
        if failed:
            out.append(f'<p class="failed">{label}: these walks failed, so pictures are missing: {html.escape(", ".join(failed))}</p>')
    out.append(f"<p>Not pictured: {html.escape(NOT_PICTURED)}</p>")
    for state in sorted(set().union(*pictures.values())):
        number, rest = state[:5], state[6:]
        out.append(f'<h2 id="{html.escape(state)}">{number} {html.escape(rest.replace("-", " "))}</h2><div class="fonts">')
        for name, label, _ in fonts:
            images = pictures[name].get(state)
            body = "".join(map(tag, images)) if images else '<b class="failed">not taken</b>'
            out.append(f'<div class="font"><span>{label}</span>{body}</div>')
        out.append("</div>")
    return "".join(out)


def main(folder: str, output: str) -> None:
    folder = Path(folder)
    text = page(folder, f"SlipTrail screens, {folder.name}")
    if "<img" not in text:
        sys.exit(f"No pictures in {folder}")
    Path(output).write_text(text)
    print(f"{output}: {text.count('<img')} pictures, {len(text) / 1e6:.1f} MB")


if __name__ == "__main__":
    main(*sys.argv[1:])
