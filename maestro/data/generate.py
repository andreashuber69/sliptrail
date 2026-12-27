"""Draws the invented receipts of maestro/data/receipts/*.txt as PNGs, and the PDFs that the flows import.

Usage: python3 maestro/data/generate.py        (needs Pillow and DejaVu Sans Mono; the outputs are committed)

A row that starts with ^ is printed in double size, as in core/src/test/resources/receipts. The receipts read as the
parser's fixtures say: every name and number is invented, and each ends with TESTBELEG - KEIN ECHTER KAUF.
"""
import zipfile
import zlib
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


def pdf(content: str, images: tuple[bytes, ...] = ()) -> bytes:
    """A one-page A4 PDF that draws [content], with Helvetica as /F1 and the image objects [images] as /I6, /I7 and so on."""
    pictures = " ".join(f"/I{number} {number} 0 R" for number in range(6, 6 + len(images)))
    resources = "/Font << /F1 5 0 R >>" + (f" /XObject << {pictures} >>" if images else "")
    objects = [body.encode("latin-1") for body in (
        "<< /Type /Catalog /Pages 2 0 R >>",
        "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
        f"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R /Resources << {resources} >> >>",
        f"<< /Length {len(content)} >>\nstream\n{content}\nendstream",
        "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
    )] + list(images)
    out, offsets = b"%PDF-1.4\n", []
    for number, body in enumerate(objects, 1):
        offsets.append(len(out))
        out += f"{number} 0 obj\n".encode() + body + b"\nendobj\n"
    xref = len(out)
    out += f"xref\n0 {len(objects) + 1}\n0000000000 65535 f \n".encode()
    out += b"".join(f"{offset:010d} 00000 n \n".encode() for offset in offsets)
    out += f"trailer\n<< /Size {len(objects) + 1} /Root 1 0 R >>\nstartxref\n{xref}\n%%EOF\n".encode()
    return out


def escaped(text: str) -> str:
    return text.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")


def text_pdf(lines: list[str]) -> bytes:
    """A one-page PDF whose text is real text (Helvetica, no image), for the PDFs that Android 15 reads without OCR."""
    return pdf("BT /F1 14 Tf 72 760 Td 20 TL\n" + "\n".join(f"({escaped(line)}) '" for line in lines) + "\nET")


def invoice_pdf(slip: bool) -> bytes:
    """
    An invoice whose text is real text but whose logo is a picture, so that the text's first name is the customer's address;
    with a [slip], a Swiss QR-bill's receipt and payment part without the QR code, so that nobody can pay it.
    """
    logo = Image.new("L", (640, 96), 255)
    ImageDraw.Draw(logo).text((10, 0), "MUSTERWERK", font=ImageFont.truetype(BOLD, 80), fill=20)
    data = zlib.compress(logo.tobytes(), 9)
    picture = (
        f"<< /Type /XObject /Subtype /Image /Width {logo.width} /Height {logo.height} /ColorSpace /DeviceGray /BitsPerComponent 8 "
        f"/Filter /FlateDecode /Length {len(data)} >>\nstream\n"
    ).encode() + data + b"\nendstream"
    customer = ["Max Beispiel", "Postfach", "8001 Musterstadt"]
    # Each a column of lines: its left edge, the height of its first line above the page's bottom edge, the font's size, its lines.
    columns = [
        (480, 785, 9, ["Seite 1 / 1"]),
        (50, 725, 13, ["Rechnung Nr. 10000001"]),
        (340, 695, 9, ["Herr"] + customer),
        (50, 640, 9, ["Datum: 05.11.2026"]),
        (50, 560, 9, ["Beschreibung", "Domainname 1 Jahr"]),
        (500, 560, 9, ["CHF", "39.00"]),
        (420, 510, 9, ["Total: CHF 39.00"]),
        (50, 400, 9, ["TESTBELEG - KEIN ECHTER KAUF"]),
    ]
    if slip:
        payee = ["Konto / Zahlbar an", "CH93 0076 2011 6238 5295 7", "Musterwerk AG", "Beispielstrasse 1", "8000 Musterstadt"]
        for left, top, size in (14, 240, 8), (340, 265, 10):
            columns += [(left, top, size, payee), (left, top - 7 * size, size, ["Zahlbar durch"] + customer)]
        columns += [(14, 270, 11, ["Empfangsschein"]), (190, 270, 11, ["Zahlteil"]), (14, 90, 8, ["CHF 39.00"]), (190, 90, 10, ["CHF 39.00"])]
    texts = [
        f"BT /F1 {size} Tf {left} {top} Td {size * 1.25} TL\n({escaped(lines[0])}) Tj\n"
        + "".join(f"({escaped(line)}) '\n" for line in lines[1:]) + "ET\n"
        for left, top, size, lines in columns
    ]
    return pdf("q 150 0 0 22.5 50 776 cm /I6 Do Q\n" + "".join(texts), (picture,))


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
    for name in ("slip", "logo"):
        (HERE / f"invoice-{name}.pdf").write_bytes(invoice_pdf(slip=name == "slip"))
