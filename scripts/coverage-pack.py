#!/usr/bin/env python3
"""Packs JaCoCo counter files (the `*.exec` files that scripts/coverage-pull.sh pulls from a phone) into one line of text for the
`counters` input of the workflow coverage-manual.yml (docs/TESTING.md): the files added up into one, only the classes of the
app that ran, no session (so no host name and no time of the test), gzipped, then base64. The text goes to stdout, what it
holds to stderr. GitHub takes at most 65,535 characters for all the inputs of a manual run.
Usage: scripts/coverage-pack.py app/build/coverage/*.exec"""
import base64
import gzip
import struct
import sys

PREFIX = b"app/sliptrail/"
LIMIT = 65_000
MAGIC, VERSION = 0xC0C0, 0x1007


def varint(data, pos):
    value, shift = 0, 0
    while True:
        byte = data[pos]
        pos += 1
        value |= (byte & 0x7F) << shift
        if byte < 0x80:
            return value, pos
        shift += 7


def records(path):
    """Yields (class id, name as bytes, probe count, packed probes) and None for each session of an exec file."""
    data = open(path, "rb").read()
    pos = 0
    while pos < len(data):
        block = data[pos]
        pos += 1
        if block == 0x01:
            if struct.unpack_from(">HH", data, pos) != (MAGIC, VERSION):
                sys.exit(f"{path}: not a JaCoCo counter file of this version")
            pos += 4
        elif block == 0x10:
            pos += 2 + struct.unpack_from(">H", data, pos)[0] + 16
            yield None
        elif block == 0x11:
            (class_id,) = struct.unpack_from(">q", data, pos)
            (size,) = struct.unpack_from(">H", data, pos + 8)
            name = data[pos + 10 : pos + 10 + size]
            count, pos = varint(data, pos + 10 + size)
            packed = (count + 7) // 8
            yield class_id, name, count, data[pos : pos + packed]
            pos += packed
        else:
            sys.exit(f"{path}: unknown block {block:#x} at {pos - 1}")


def main(paths):
    merged, sessions, seen = {}, 0, 0
    for path in paths:
        for record in records(path):
            if record is None:
                sessions += 1
                continue
            seen += 1
            class_id, name, count, packed = record
            if not name.startswith(PREFIX):
                continue
            old = merged.get((class_id, name))
            if old is None:
                merged[(class_id, name)] = (count, bytearray(packed))
            elif old[0] != count:
                sys.exit(f"{path}: {name.decode()} has {count} probes, another file says {old[0]}")
            else:
                for i, byte in enumerate(packed):
                    old[1][i] |= byte
    merged = {key: value for key, value in merged.items() if any(value[1])}
    out = bytearray(struct.pack(">BHH", 0x01, MAGIC, VERSION))
    out += struct.pack(">BH", 0x10, 6) + b"manual" + struct.pack(">qq", 0, 0)
    for (class_id, name), (count, packed) in sorted(merged.items(), key=lambda item: item[0][1]):
        size = bytearray()
        value = count
        while value > 0x7F:
            size.append(0x80 | value & 0x7F)
            value >>= 7
        size.append(value)
        out += struct.pack(">Bq", 0x11, class_id) + struct.pack(">H", len(name)) + name + size + packed
    text = base64.b64encode(gzip.compress(bytes(out), 9, mtime=0)).decode()
    print(f"{len(paths)} files, {sessions} sessions, {seen} class records; {len(merged)} classes of the app ran: "
          f"{len(out)} bytes, {len(text)} characters packed (at most {LIMIT} fit)", file=sys.stderr)
    if len(text) > LIMIT:
        sys.exit("Too long for the input of a manual run.")
    print(text)


if len(sys.argv) < 2:
    sys.exit(__doc__)
main(sys.argv[1:])
