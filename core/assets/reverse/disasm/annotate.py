"""Annotate a Thumb disassembly of a 32-bit Mach-O: resolve movw/movt/add pc address loads
to ivar names, selector names and C strings."""
import os as _os
WORK = _os.environ.get('HMD_WORK', '/tmp/hmd')
BINPATH = _os.environ.get('HMD_BIN', WORK + '/MachDefense')
HERE = _os.path.dirname(_os.path.abspath(__file__))
import re
import struct
import sys

binary, dis_path = sys.argv[1], sys.argv[2]
data = open(binary, "rb").read()

# --- parse segments/sections
_, _, _, _, ncmds, _, _ = struct.unpack("<7I", data[:28])
off = 28
sections = []
while ncmds:
    cmd, size = struct.unpack("<2I", data[off:off + 8])
    if cmd == 0x1:  # LC_SEGMENT
        nsects = struct.unpack("<I", data[off + 48:off + 52])[0]
        s = off + 56
        for _ in range(nsects):
            sect, seg = data[s:s + 16].rstrip(b"\0").decode(), data[s + 16:s + 32].rstrip(b"\0").decode()
            addr, sz, foff = struct.unpack("<3I", data[s + 32:s + 44])
            sections.append((seg, sect, addr, sz, foff))
            s += 68
    off += size
    ncmds -= 1


def read(addr, n):
    for _, _, a, sz, fo in sections:
        if a <= addr < a + sz:
            return data[fo + addr - a: fo + addr - a + n]
    return None


def cstr(addr):
    b = read(addr, 200)
    return b.split(b"\0")[0].decode("latin1") if b else None


def section_of(addr):
    for seg, sect, a, sz, _ in sections:
        if a <= addr < a + sz:
            return sect
    return None


# ivar offset variables -> names, from the objc metadata dump
ivars = {}
cur = None
for line in open(WORK + '/objc.txt'):
    m = re.search(r"offset (0x[0-9a-f]+) (\d+)", line)
    if m:
        cur = int(m.group(1), 16)
        continue
    m = re.search(r"name 0x[0-9a-f]+ (\S+)$", line)
    if m and cur is not None:
        ivars[cur] = m.group(1)
        cur = None


def describe(addr):
    sect = section_of(addr)
    if addr in ivars:
        return "ivar " + ivars[addr]
    if sect == "__objc_selrefs":
        p = struct.unpack("<I", read(addr, 4))[0]
        return "sel " + (cstr(p) or "?")
    if sect in ("__cstring", "__objc_methname"):
        return "str " + repr(cstr(addr))
    if sect == "__cfstring":
        p = struct.unpack("<I", read(addr + 8, 4))[0]
        return "cfstr " + repr(cstr(p))
    if sect == "__objc_classrefs":
        return "classref"
    if sect in ("__const", "__literal4", "__literal8"):
        b = read(addr, 8)
        f = struct.unpack("<f", b[:4])[0]
        d = struct.unpack("<d", b)[0]
        return f"const f32={f:g} f64={d:g}"
    return f"{sect}@{addr:#x}"


pending = {}
for line in open(dis_path):
    m = re.match(r"\s*([0-9a-f]+):\s+(\S+)\s+(.*)", line)
    note = ""
    if m:
        pc, op, args = int(m.group(1), 16), m.group(2), m.group(3)
        r = re.match(r"(r\d+|r1[0-2]|lr), #(0x[0-9a-f]+|\d+)", args)
        if op == "movw" and r:
            pending[r.group(1)] = int(r.group(2), 0)
        elif op == "movt" and r and r.group(1) in pending:
            pending[r.group(1)] |= int(r.group(2), 0) << 16
        else:
            r2 = re.match(r"(r\d+), pc$", args)
            if op == "add" and r2 and r2.group(1) in pending:
                target = (pending.pop(r2.group(1)) + pc + 4) & 0xFFFFFFFF
                note = "   ; " + describe(target)
    sys.stdout.write(line.rstrip("\n") + note + "\n")
