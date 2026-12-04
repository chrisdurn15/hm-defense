"""Reader for the original game's .mcb files (QChunk trees).

Each chunk is: u32 size, u32 type, u32 dataSize, dataSize bytes of data, u32 subCount, then subCount
chunks (little-endian), as read by -[QChunk loadChunkWithFp:].
"""
import struct


class Chunk:
    def __init__(self, type_, data, children):
        self.type, self.data, self.children = type_, data, children

    def __repr__(self):
        return f"Chunk(type={self.type}, data={len(self.data)}B, children={len(self.children)})"


def read_chunk(buf, pos=0):
    size, type_, data_size = struct.unpack_from("<III", buf, pos)
    pos += 12
    data = buf[pos:pos + data_size]
    pos += data_size
    (count,) = struct.unpack_from("<I", buf, pos)
    pos += 4
    children = []
    for _ in range(count):
        child, pos = read_chunk(buf, pos)
        children.append(child)
    return Chunk(type_, data, children), pos


def load(path):
    buf = open(path, "rb").read()
    root, end = read_chunk(buf)
    assert end == len(buf), f"{path}: {len(buf) - end} bytes left over"
    return root


def dump(chunk, depth=0, max_depth=3, max_children=4):
    print("  " * depth + f"type={chunk.type} data({len(chunk.data)})={chunk.data[:48]!r}" + (
        f" children={len(chunk.children)}" if chunk.children else ""))
    if depth < max_depth:
        for c in chunk.children[:max_children]:
            dump(c, depth + 1, max_depth, max_children)
