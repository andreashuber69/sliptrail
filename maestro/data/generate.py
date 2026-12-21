"""Draws the invented receipts of maestro/data/receipts/*.txt as PNGs, and the PDFs that the flows import.

Usage: python3 maestro/data/generate.py        (needs Pillow and DejaVu Sans Mono; the outputs are committed)

A row that starts with ^ is printed in double size, as in core/src/test/resources/receipts. The receipts read as the
parser's fixtures say: every name and number is invented, and each ends with TESTBELEG - KEIN ECHTER KAUF.
"""
import zipfile
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

HERE = Path(__file__).parent
FONT = "/usr/share/fonts/truetype/dejavu/DejaVuSansMono.ttf"
BOLD = "/usr/share/fonts/truetype/dejavu/DejaVuSansMono-Bold.ttf"
WIDTH, MARGIN, SIZE, LEADING = 1088, 62, 36, 50


def slip(text_file: Path) -> Image.Image:
    rows = text_file.read_text().rstrip("\n").split("\n")
    heights = [LEADING * 2 if row.startswith("^") else LEADING for row in rows]
    image = Image.new("RGB", (WIDTH, sum(heights) + 2 * MARGIN), (253, 252, 248))
    draw = ImageDraw.Draw(image)
    y = MARGIN
    for row, height in zip(rows, heights):
        big = row.startswith("^")
        font = ImageFont.truetype(BOLD if big else FONT, SIZE * 2 if big else SIZE)
        draw.text((MARGIN, y), row[1:] if big else row, font=font, fill=(18, 18, 18))
        y += height
    return image


def text_pdf(lines: list[str]) -> bytes:
    """A one-page PDF whose text is real text (Helvetica, no image), for the PDFs that Android 15 reads without OCR."""
    content = "BT /F1 14 Tf 72 760 Td 20 TL\n" + "\n".join(
        "(" + line.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)") + ") '" for line in lines
    ) + "\nET"
    objects = [
        "<< /Type /Catalog /Pages 2 0 R >>",
        "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
        "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>",
        f"<< /Length {len(content)} >>\nstream\n{content}\nendstream",
        "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
    ]
    out, offsets = b"%PDF-1.4\n", []
    for number, body in enumerate(objects, 1):
        offsets.append(len(out))
        out += f"{number} 0 obj\n{body}\nendobj\n".encode("latin-1")
    xref = len(out)
    out += f"xref\n0 {len(objects) + 1}\n0000000000 65535 f \n".encode()
    out += b"".join(f"{offset:010d} 00000 n \n".encode() for offset in offsets)
    out += f"trailer\n<< /Size {len(objects) + 1} /Root 1 0 R >>\nstartxref\n{xref}\n%%EOF\n".encode()
    return out


if __name__ == "__main__":
    images = {name: slip(HERE / "receipts" / f"{name}.txt") for name in ("cafe", "hotel-1", "hotel-2", "dates")}
    for name, image in images.items():
        image.save(HERE / f"{name}.png")
    # A picture cut off in the middle of its data: the header is whole, so the pickers list it, and nothing can decode it.
    png = (HERE / "cafe.png").read_bytes()
    (HERE / "cafe-damaged.png").write_bytes(png[: len(png) // 3])
    # A ZIP file that is no backup: it holds no manifest.
    with zipfile.ZipFile(HERE / "not-a-backup.zip", "w") as archive:
        archive.writestr(zipfile.ZipInfo("readme.txt", date_time=(2026, 11, 5, 9, 41, 0)), "This ZIP file is not a SlipTrail backup.\n")
    # A scanned PDF has no text: the helper reads it. The hotel bill has two pages.
    images["cafe"].save(HERE / "cafe-scanned.pdf", resolution=150)
    images["hotel-1"].save(HERE / "hotel-scanned.pdf", resolution=150, save_all=True, append_images=[images["hotel-2"]])
    (HERE / "cafe-text.pdf").write_bytes(text_pdf((HERE / "receipts" / "cafe.txt").read_text().replace("^", "").split("\n")))
