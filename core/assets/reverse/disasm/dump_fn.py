"""Print one function of the annotated disassembly with every literal-pool constant resolved."""
import os as _os
WORK = _os.environ.get('HMD_WORK', '/tmp/hmd')
BINPATH = _os.environ.get('HMD_BIN', WORK + '/MachDefense')
HERE = _os.path.dirname(_os.path.abspath(__file__))
import re, struct, sys
start, end = int(sys.argv[1], 16), int(sys.argv[2], 16)
binary = open(sys.argv[3], "rb").read()
on = False
for l in open(WORK + '/ann2.txt').read().split("\n"):
    m = re.match(r"\s*([0-9a-f]+):", l)
    if m:
        a = int(m.group(1), 16)
        on = start <= a < end
    if not on:
        continue
    m2 = re.search(r"vldr\s+([ds])\d+, \[pc, #-?\d+\]\s+@ 0x([0-9a-f]+)", l)
    if m2:
        o = int(m2.group(2), 16) - 0x1000
        v = struct.unpack("<d", binary[o:o + 8])[0] if m2.group(1) == "d" else struct.unpack("<f", binary[o:o + 4])[0]
        l = l.split("@")[0] + f" ;= {v:g}"
    print(re.sub(r"\s+@ imm = #-?0x[0-9a-f]+", "", re.sub(r"<__text\+0x[0-9a-f]+>", "", l))[:110])
