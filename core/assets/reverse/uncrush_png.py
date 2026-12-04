"""Convert Apple 'CgBI' (Xcode-crushed) PNG files from an iOS app back into normal PNGs.

CgBI files have an extra 'CgBI' chunk, raw deflate data without a zlib header, BGRA pixel order and
premultiplied alpha. Usage: python3 uncrush_png.py <in.png> <out.png>
"""
import struct
import sys
import zlib

from PIL import Image


def unfilter(raw, i, stride, prev):
    """Undoes the PNG filter of one line starting at raw[i]; returns the line and the next position."""
    f = raw[i]
    line = bytearray(raw[i + 1:i + 1 + stride])
    for x in range(stride):
        a = line[x - 4] if x >= 4 else 0
        b = prev[x]
        c = prev[x - 4] if x >= 4 else 0
        if f == 1:
            line[x] = (line[x] + a) & 255
        elif f == 2:
            line[x] = (line[x] + b) & 255
        elif f == 3:
            line[x] = (line[x] + ((a + b) >> 1)) & 255
        elif f == 4:
            p = a + b - c
            pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
            line[x] = (line[x] + (a if pa <= pb and pa <= pc else (b if pb <= pc else c))) & 255
    return line, i + 1 + stride


def uncrush(path_in, path_out):
    data = open(path_in, "rb").read()
    assert data[:8] == b"\x89PNG\r\n\x1a\n"
    pos, chunks = 8, []
    while pos < len(data):
        length = struct.unpack(">I", data[pos:pos + 4])[0]
        kind = data[pos + 4:pos + 8]
        chunks.append((kind, data[pos + 8:pos + 8 + length]))
        pos += 12 + length

    kinds = [k for k, _ in chunks]
    if b"CgBI" not in kinds:
        Image.open(path_in).save(path_out)
        return

    ihdr = dict(chunks)[b"IHDR"]
    width, height, depth, color, _, _, interlace = struct.unpack(">IIBBBBB", ihdr[:13])
    assert depth == 8 and color == 6, "only 8-bit RGBA CgBI files are supported"

    raw = zlib.decompressobj(-15).decompress(b"".join(d for k, d in chunks if k == b"IDAT"))
    out = bytearray(height * width * 4)

    # Adam7 passes: (x start, y start, x step, y step); a non-interlaced image is one full pass
    passes = [(0, 0, 8, 8), (4, 0, 8, 8), (0, 4, 4, 8), (2, 0, 4, 4), (0, 2, 2, 4), (1, 0, 2, 2), (0, 1, 1, 2)] \
        if interlace else [(0, 0, 1, 1)]
    i = 0
    for x0, y0, dx, dy in passes:
        pass_width = (width - x0 + dx - 1) // dx if width > x0 else 0
        pass_height = (height - y0 + dy - 1) // dy if height > y0 else 0
        if pass_width == 0 or pass_height == 0:
            continue
        stride = pass_width * 4
        prev = bytearray(stride)
        for py in range(pass_height):
            line, i = unfilter(raw, i, stride, prev)
            y = y0 + py * dy
            for px in range(pass_width):
                x = x0 + px * dx
                out[(y * width + x) * 4:(y * width + x) * 4 + 4] = line[px * 4:px * 4 + 4]
            prev = line

    # BGRA (premultiplied) -> RGBA (straight)
    for p in range(0, len(out), 4):
        bl, g, r, al = out[p], out[p + 1], out[p + 2], out[p + 3]
        if 0 < al < 255:
            r, g, bl = min(255, r * 255 // al), min(255, g * 255 // al), min(255, bl * 255 // al)
        out[p], out[p + 1], out[p + 2] = r, g, bl
    Image.frombytes("RGBA", (width, height), bytes(out)).save(path_out)


if __name__ == "__main__":
    uncrush(sys.argv[1], sys.argv[2])
