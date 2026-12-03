"""Decrypt Heavy MACH: Defense '.tble' data tables (EncTbl format) into UTF-8 text files.

The game checks for the 6-byte 'EncTbl' header, calls srandom(0xB27F7), then XORs every
following byte with random() % 227.
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from darwin_random import DarwinRandom  # noqa: E402

HEADER = b"EncTbl"
SEED = 0xB27F7


def decrypt(data: bytes) -> bytes:
    if not data.startswith(HEADER):
        return data
    gen = DarwinRandom(SEED)
    return bytes(b ^ (gen.random() % 227) for b in data[len(HEADER):])


def main(src_dir: str, out_dir: str):
    os.makedirs(out_dir, exist_ok=True)
    for name in sorted(os.listdir(src_dir)):
        if not name.endswith((".tble", ".tbl")):
            continue
        with open(os.path.join(src_dir, name), "rb") as f:
            raw = decrypt(f.read())
        text = raw.decode("cp949", errors="replace").replace("\r\n", "\n")
        out_name = os.path.splitext(name)[0] + (".txt" if name.endswith(".tble") else ".plain.txt")
        with open(os.path.join(out_dir, out_name), "w", encoding="utf-8") as f:
            f.write(text)


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
