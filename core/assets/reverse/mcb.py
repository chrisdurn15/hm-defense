"""Read little-endian QChunk trees without trusting advisory chunk sizes."""
import struct
from pathlib import Path


class Chunk:
    def __init__(self, type_, data, children, declared_size=None, offset=None, end=None):
        self.type, self.data, self.children = type_, data, children
        self.declared_size, self.offset, self.end = declared_size, offset, end

    def __repr__(self):
        return f"Chunk(type={self.type}, data={len(self.data)}B, children={len(self.children)})"


def read_chunk(buf, pos=0, *, _depth=0):
    start = pos
    if _depth >= 256:
        raise ValueError(f"Excessive chunk nesting at {pos}")
    if pos < 0 or len(buf) - pos < 16:
        raise ValueError(f"Incomplete chunk header at {pos}")
    size, type_, data_size = struct.unpack_from("<III", buf, pos)
    pos += 12
    if data_size > len(buf) - pos - 4:
        raise ValueError(f"Truncated chunk payload at {start}")
    data = buf[pos:pos + data_size]
    pos += data_size
    (count,) = struct.unpack_from("<I", buf, pos)
    pos += 4
    if count > (len(buf) - pos) // 16:
        raise ValueError(f"Impossible child count at {start}")
    children = []
    for _ in range(count):
        child, pos = read_chunk(buf, pos, _depth=_depth + 1)
        children.append(child)
    return Chunk(type_, data, children, size, start, pos), pos


def load(path):
    buf = Path(path).read_bytes()
    root, end = read_chunk(buf)
    if end != len(buf):
        raise ValueError(f"{path}: {len(buf) - end} bytes left over")
    return root


def dump(chunk, depth=0, max_depth=3, max_children=4):
    print("  " * depth + f"type={chunk.type} data({len(chunk.data)})={chunk.data[:48]!r}" + (
        f" children={len(chunk.children)}" if chunk.children else ""))
    if depth < max_depth:
        for c in chunk.children[:max_children]:
            dump(c, depth + 1, max_depth, max_children)


def record_name(data):
    name, separator, _ = data.partition(b"\0")
    if not separator or not name:
        raise ValueError("Missing null-terminated record name")
    return name.decode("ascii")


def describe(chunk):
    return {"type": chunk.type, "name": record_name(chunk.data),
            "offset": chunk.offset, "declared_size": chunk.declared_size,
            "serialized_size": chunk.end - chunk.offset,
            "raw_hex": chunk.data.hex(),
            "children": [describe(c) for c in chunk.children]}
