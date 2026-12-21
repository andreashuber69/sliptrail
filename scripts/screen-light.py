#!/usr/bin/env python3
"""Reads the raw bytes of `adb exec-out screencap` from stdin and prints "dark" or "light" with the mean green value (0 to 255) of the
screen's middle, where the app draws its surface: below 100 is dark. The first 16 bytes are the header (width, height, format, color
space); the pixels follow as RGBA."""
import struct
import sys

data = sys.stdin.buffer.read()
if len(data) < 16:
    print("no screenshot")
    sys.exit(1)
width, height = struct.unpack("<2I", data[:8])
pixels = data[16:]
stride = width * 4
total = count = 0
for y in range(height * 3 // 10, height * 9 // 10, 16):
    row = pixels[y * stride + 1:(y + 1) * stride:16]  # the green byte of every fourth pixel
    total += sum(row)
    count += len(row)
mean = total / max(count, 1)
print(f"{'dark' if mean < 100 else 'light'} (mean green {mean:.0f})")
