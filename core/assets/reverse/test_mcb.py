import os
import struct
import tempfile
import unittest
from pathlib import Path
from mcb import load, read_chunk, record_name
from decode_machines import decode as machines
from decode_parts import decode as parts


def chunk(kind, data=b"", children=(), size=0):
    return struct.pack("<III", size, kind, len(data)) + data + struct.pack("<I", len(children)) + b"".join(children)


class ParserTests(unittest.TestCase):
    def test_advisory_size(self):
        data = chunk(2, children=[chunk(3, b"Player\0", size=999)], size=1)
        root, end = read_chunk(data)
        self.assertEqual(end, len(data))
        self.assertEqual(root.declared_size, 1)
        self.assertEqual(root.children[0].data, b"Player\0")

    def test_truncated(self):
        data = chunk(2, children=[chunk(3, b"abc")])
        for i in range(len(data)):
            with self.subTest(i=i), self.assertRaises(ValueError):
                read_chunk(data[:i])

    def test_impossible_count(self):
        with self.assertRaises(ValueError):
            read_chunk(struct.pack("<IIII", 16, 2, 0, 0xffffffff))

    def test_trailing_data(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "test.mcb"
            path.write_bytes(chunk(2) + b"x")
            with self.assertRaises(ValueError):
                load(path)

    def test_name(self):
        self.assertEqual(record_name(b"Player\0\xff"), "Player")
        with self.assertRaises(ValueError):
            record_name(b"Player")

    @unittest.skipUnless(os.environ.get("MCB_DIR"), "Set MCB_DIR to extracted original files")
    def test_original(self):
        directory = Path(os.environ["MCB_DIR"])
        ms = machines(directory / "MachInfo.mcb")
        ps = parts(directory / "PartsInfo.mcb")
        def descendants(node):
            return sum(1 + descendants(c) for c in node["children"])
        self.assertEqual(len(ms), 126)
        self.assertEqual(sum(descendants(m) for m in ms), 332)
        self.assertEqual(len(ps), 463)
        self.assertEqual(len({p["name"] for p in ps}), 463)
        self.assertEqual(len(load(directory / "MapInfo.mcb").children), 80)


if __name__ == "__main__":
    unittest.main()
