"""Convert Apple 'CgBI' (Xcode-crushed) PNG files from an iOS app back into normal PNGs.

CgBI files have an extra 'CgBI' chunk, raw deflate data without a zlib header, BGRA pixel order and
premultiplied alpha. Usage: python3 uncrush_png.py <in.png> <out.png>
"""
import struct
import sys
import zlib

from PIL import Image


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
    width, height, depth, color = struct.unpack(">IIBB", ihdr[:10])
    assert depth == 8 and color == 6, "only 8-bit RGBA CgBI files are supported"

    raw = zlib.decompressobj(-15).decompress(b"".join(d for k, d in chunks if k == b"IDAT"))
    stride = width * 4
    out = bytearray(height * stride)
    prev = bytearray(stride)
    i = 0
    for y in range(height):
        f = raw[i]
        line = bytearray(raw[i + 1:i + 1 + stride])
        i += 1 + stride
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
                pr = a if pa <= pb and pa <= pc else (b if pb <= pc else c)
                line[x] = (line[x] + pr) & 255
        out[y * stride:(y + 1) * stride] = line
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
