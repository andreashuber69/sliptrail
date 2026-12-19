"""Draws the PDFs that the flows import to see what the app does with an odd one: twelve pages (ten is the most that the app takes),
a page turned on its side, a file that asks for a password and one that is cut off. Made from the invented receipt of generate.py.

Usage: python3 maestro/data/odd_pdfs.py        (needs Pillow, pypdf and cryptography; the outputs are committed)
"""
from pathlib import Path

from pypdf import PdfReader, PdfWriter

import generate

HERE = Path(__file__).parent

if __name__ == "__main__":
    cafe = generate.slip(HERE / "receipts" / "cafe.txt")
    small = cafe.resize((cafe.width // 4, cafe.height // 4))
    small.save(HERE / "cafe-12-pages.pdf", resolution=40, save_all=True, append_images=[small] * 11)
    page = PdfReader(HERE / "cafe-scanned.pdf").pages[0]
    turned = PdfWriter()
    turned.add_page(page).rotate(90)
    turned.write(HERE / "cafe-turned.pdf")
    locked = PdfWriter()
    locked.add_page(page)
    locked.encrypt("invented", algorithm="AES-256")
    locked.write(HERE / "cafe-locked.pdf")
    (HERE / "cafe-cut-off.pdf").write_bytes(b"%PDF-1.4\n1 0 obj\n<< /Type /Catalog")
