#!/usr/bin/env python3
"""Reads the raw bytes of `adb exec-out screencap` from stdin and prints "black" if the screen is all black, as Android renders
a window with FLAG_SECURE, else "shows the app". A black screen is zeros in red, green and blue and 0xFF in alpha; a screen of an
app has almost no zero bytes, light or dark. The first 16 bytes are the header (width, height, format, color space). Android 13 refuses
the screenshot of such a window and sends nothing: "refused"."""
import sys

data = sys.stdin.buffer.read()[16:]
if not data:
    print("refused (no data)")
    sys.exit()
zeros = data.count(0) / max(len(data), 1)
print(f"{'black' if zeros > 0.6 else 'shows the app'} ({zeros:.0%} zero bytes of {len(data)})")
