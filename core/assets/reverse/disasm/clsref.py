import os as _os
WORK = _os.environ.get('HMD_WORK', '/tmp/hmd')
BINPATH = _os.environ.get('HMD_BIN', WORK + '/MachDefense')
HERE = _os.path.dirname(_os.path.abspath(__file__))
import struct,sys,re
sys.argv=[sys.argv[0]]+sys.argv[1:]
exec(open(HERE + '/dec.py').read().split("IVARS = {}")[0].replace("start, end = int(sys.argv[1], 16), int(sys.argv[2], 16)",""))
def cstr(a):
    for ad,sz,fo in SECS:
        if ad<=a<ad+sz:
            o=fo+a-ad; return BIN[o:BIN.index(b'\0',o)].decode()
def clsname(ref):
    c=rd32(ref)
    if not c: return 'extern?'
    ro=rd32(c+16)&~3; return cstr(rd32(ro+16))
for a in sys.argv[1:]:
    a=int(a,16); print(hex(a), clsname(a))
