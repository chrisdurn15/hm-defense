"""Symbolic tracker over the annotated Thumb disassembly: prints field stores, calls and float math
with registers replaced by what they hold. Usage: dec.py START END [self=r0]"""
import os as _os
WORK = _os.environ.get('HMD_WORK', '/tmp/hmd')
BINPATH = _os.environ.get('HMD_BIN', WORK + '/MachDefense')
HERE = _os.path.dirname(_os.path.abspath(__file__))
import re, struct, sys

BIN = open(BINPATH, 'rb').read()
start, end = int(sys.argv[1], 16), int(sys.argv[2], 16)

# section map for reading pointers
_, _, _, _, ncmds, _, _ = struct.unpack('<7I', BIN[:28]); off = 28; SECS = []
for _ in range(ncmds):
    cmd, size = struct.unpack('<2I', BIN[off:off + 8])
    if cmd == 1:
        n = struct.unpack('<I', BIN[off + 48:off + 52])[0]; s = off + 56
        for _ in range(n):
            addr, sz, fo = struct.unpack('<3I', BIN[s + 32:s + 44]); SECS.append((addr, sz, fo)); s += 68
    off += size


def rd32(a):
    for ad, sz, fo in SECS:
        if ad <= a < ad + sz:
            return struct.unpack('<I', BIN[fo + a - ad:fo + a - ad + 4])[0]


IVARS = {}; cur = None
for line in open(WORK + '/objc.txt'):
    m = re.search(r'offset (0x[0-9a-f]+) (\d+)', line)
    if m: cur = int(m.group(1), 16); continue
    m = re.search(r'name 0x[0-9a-f]+ (\S+)$', line)
    if m and cur is not None: IVARS[cur] = m.group(1); cur = None
STUBS = {}
for line in open(WORK + '/stubs.txt'):
    p = line.split()
    if len(p) >= 3: STUBS[int(p[0], 16)] = p[2]

lines = []
for l in open(WORK + '/ann2.txt'):
    m = re.match(r'\s*([0-9a-f]+):\s+(\S+)\s*(.*)', l)
    if not m: continue
    a = int(m.group(1), 16)
    if start <= a < end:
        lines.append((a, m.group(2), m.group(3)))

# HMD_PATH: a file of addresses (one hex per line, from devpath.py) to decode in that order instead of the
# whole range: one device's path through code that branches on deviceType.
if _os.environ.get('HMD_PATH'):
    _order = [int(x, 16) for x in open(_os.environ['HMD_PATH']).read().split()]
    _byaddr = {l[0]: l for l in lines}
    lines = [_byaddr[a] for a in _order if a in _byaddr]

targets = set()
for a, op, args in lines:
    m = re.match(r'(b|b\w\w|cbz|cbnz|b\.w|b\w\w\.w)$', op)
    if m:
        t = re.search(r'0x([0-9a-f]+)', args)
        if t: targets.add(int(t.group(1), 16))

R = {}
selfreg = sys.argv[3] if len(sys.argv) > 3 else None


def reset():
    R.clear()
    R['r0'] = 'self'; R['r2'] = 'a1'; R['r3'] = 'a2'


reset()
movw = {}


def g(r):
    return R.get(r, r)


def litf(addr, kind):
    o = addr - 0x1000
    return struct.unpack('<d', BIN[o:o + 8])[0] if kind == 'd' else struct.unpack('<f', BIN[o:o + 4])[0]


def fmt(v):
    return f'{v:.6g}'


def short(x):
    return x if len(x) < 70 else x[:67] + '...'


out = []
first = True
for a, op, args in lines:
    note = ''
    if a in targets:
        out.append(f'{a:x}:')
        if not first:
            keep = {k: v for k, v in R.items() if k in ('r4','r5','r6','r8','r10','r11') or re.match(r'[sd](1[6-9]|[2-3]\d|[89]|1[0-5])$', k)}
            R.clear(); R.update(keep)
    first = False
    rawargs = args
    args = re.sub(r'<[^>]*>', '', args)
    args = re.sub(r'@ imm = #\S+', '', args).strip()
    ann = ''
    if ';' in args:
        args, ann = args.split(';', 1); args = args.strip(); ann = ann.strip()
    ops = [x.strip() for x in re.split(r',(?![^\[]*\])', args)] if args else []
    def emit(s):
        out.append(f'  {a:x}: {s}')
    try:
        if op == 'movw':
            movw[ops[0]] = int(ops[1][1:], 16); R[ops[0]] = hex(movw[ops[0]]); continue
        if op == 'movt':
            v = (int(ops[1][1:], 16) << 16) | movw.get(ops[0], 0)
            if 0x40000 <= (v >> 0) < 0x70000 and int(ops[1][1:], 16) in (4, 5, 6):
                R[ops[0]] = 'ADDR'; movw[ops[0] + '_full'] = v
            else:
                f = struct.unpack('<f', struct.pack('<I', v))[0]
                R[ops[0]] = f'{fmt(f)}f' if 1e-6 < abs(f) < 1e7 else hex(v)
            continue
        if op == 'add' and len(ops) == 2 and ops[1] == 'pc' and ann:
            if ann == 'classref' and (ops[0] + '_full') in movw:
                ref = movw[ops[0] + '_full'] + a + 4
                c = rd32(ref)
                try:
                    ro = rd32(c + 16) & ~3; nm = rd32(ro + 16)
                    for ad, sz, fo in SECS:
                        if ad <= nm < ad + sz:
                            o = fo + nm - ad; ann = 'classref ' + BIN[o:BIN.index(b'\0', o)].decode()
                except Exception: pass
            R[ops[0]] = '&' + ann; continue
        if op in ('ldr', 'ldr.w', 'ldrb', 'ldrh', 'ldrsh', 'ldrsh.w', 'ldrb.w', 'ldrh.w', 'ldrsb') and len(ops) == 2:
            dst, mem = ops
            m = re.match(r'\[(\w+)(?:, (#-?0x[0-9a-f]+|#-?\d+|\w+))?\]', mem)
            if m:
                b, o = m.group(1), m.group(2)
                bv = g(b)
                if o is None:
                    if bv.startswith('&ivar '): R[dst] = 'OFF(' + bv[6:] + ')'
                    elif bv.startswith('&sel '): R[dst] = 'SEL ' + bv[5:]
                    elif bv.startswith('&classref'): R[dst] = bv[10:] or 'CLASS'
                    elif bv.startswith('&__nl_symbol_ptr@'):
                        p = rd32(int(bv.split('@')[1], 16)); R[dst] = '&ivar ' + IVARS.get(p, hex(p or 0))
                    elif bv.startswith('&__objc_superrefs'): R[dst] = 'SUPER'
                    elif bv.startswith('&field '): R[dst] = bv[7:]
                    else: R[dst] = f'*({bv})'
                elif o.startswith('#'):
                    k = int(o[1:], 0)
                    if bv.startswith('&field '): R[dst] = f'{bv[7:]}+{k}'
                    else: R[dst] = f'{bv}[{k}]'
                else:
                    ov = g(o)
                    if ov.startswith('OFF('): R[dst] = f'{bv}.{ov[4:-1]}'
                    else: R[dst] = f'{bv}[{ov}]'
                continue
        if op.startswith('str') and len(ops) == 2 and not op.startswith('strd'):
            src, mem = ops
            m = re.match(r'\[(\w+)(?:, (#-?0x[0-9a-f]+|#-?\d+|\w+))?\]', mem)
            if m:
                b, o = m.group(1), m.group(2); bv = g(b)
                if o and not o.startswith('#') and g(o).startswith('OFF('):
                    emit(f'{bv}.{g(o)[4:-1]} = {short(g(src))}')
                elif bv.startswith('&field '):
                    emit(f'{bv[7:]}{"+" + o[1:] if o else ""} = {short(g(src))}')
                elif b != 'sp':
                    emit(f'*({bv}{"+" + o if o else ""}) = {short(g(src))}')
                else:
                    R['sp' + (o or '#0')] = g(src)
                continue
        if op in ('mov', 'movs', 'mov.w', 'movs.w', 'mvn') and len(ops) == 2:
            R[ops[0]] = ops[1] if ops[1].startswith('#') else g(ops[1])
            if ops[1].startswith('#'):
                try: movw[ops[0]] = int(ops[1][1:], 0) & 0xffff
                except ValueError: pass
            continue
        if op in ('add', 'adds', 'add.w') and len(ops) in (2, 3):
            d = ops[0]; x = ops[1] if len(ops) == 3 else ops[0]; y = ops[-1]
            xv, yv = g(x), g(y) if not y.startswith('#') else y
            if yv.startswith('OFF('): R[d] = f'&field {xv}.{yv[4:-1]}'
            elif xv.startswith('OFF('): R[d] = f'&field {yv}.{xv[4:-1]}'
            else: R[d] = f'({xv}+{yv})'
            continue
        if op == 'blx':
            t = re.search(r'0x([0-9a-f]+)', args); t = int(t.group(1), 16)
            if t in (0x5cf8c, 0x5cf94, 0x5cf90):
                if t == 0x5cf94:
                    emit(f'{short(g("r0"))} := [{short(g("r1"))} {g("r2")} {short(g("r3"))}]  (stret)')
                else:
                    sel = g('r1')
                    argstr = ' '.join(short(g(r)) for r in ('r2', 'r3'))
                    emit(f'CALL [{short(g("r0"))} {sel}] {argstr}' + ('  s0=' + short(g('s0')) if 'f' in sel or True else ''))
                R['r0'] = f'ret({g("r1")[4:]})'
            else:
                name = STUBS.get(t, hex(t))
                emit(f'CALL {name}({short(g("r0"))}, {short(g("r1"))}, {short(g("r2"))})  s0={short(g("s0"))}')
                R['r0'] = f'{name}()'
            for r in ('r1', 'r2', 'r3', 'r12'): R.pop(r, None)
            continue
        if op in ('vldr',):
            d, mem = ops
            m = re.search(r'\[pc', mem)
            if m:
                lit = re.search(r'@ 0x([0-9a-f]+)', rawargs)
                v = litf(int(lit.group(1), 16), d[0])
                R[d] = fmt(v)
                if d.startswith('d'): R['s' + str(int(d[1:]) * 2)] = fmt(v)
                continue
            m = re.match(r'\[(\w+)(?:, #(-?\d+))?\]', mem)
            b, k = m.group(1), m.group(2); bv = g(b)
            if b == 'sp': R[d] = R.get('sp#' + (k or '0'), f'sp{k}'); continue
            if bv.startswith('&field '): R[d] = bv[7:] + (f'+{k}' if k else '')
            else: R[d] = f'{bv}[{k or 0}]'
            if d.startswith('s'): R['d' + str(int(d[1:]) // 2)] = R[d]
            continue
        if op == 'vstr':
            s, mem = ops
            m = re.match(r'\[(\w+)(?:, #(-?\d+))?\]', mem)
            b, k = m.group(1), m.group(2); bv = g(b)
            if b == 'sp': R['sp#' + (k or '0')] = g(s); continue
            tgt = bv[7:] if bv.startswith('&field ') else f'{bv}[{k or 0}]'
            if bv.startswith('&field ') and k: tgt += f'+{k}'
            emit(f'{tgt} = {short(g(s))}'); continue
        if op.startswith('vmov') and len(ops) == 2:
            d, s = ops
            if s.startswith('#'): R[d] = s[1:]
            else: R[d] = g(s)
            if d.startswith('s'): R['d' + str(int(d[1:]) // 2)] = R[d]
            if d.startswith('d'): R['s' + str(int(d[1:]) * 2)] = R[d]
            continue
        m = re.match(r'v(add|sub|mul|div|nmul|neg|abs|cvt|sqrt|min|max)(?:eq|ne|mi|pl|gt|lt|ge|le)?\.(\S+)', op)
        if m:
            o = m.group(1); d = ops[0]
            sym = {'add': '+', 'sub': '-', 'mul': '*', 'div': '/', 'min': ' min ', 'max': ' max ', 'nmul': '*-'}
            if len(ops) == 3:
                R[d] = f'({short(g(ops[1]))}{sym.get(o, o)}{short(g(ops[2]))})'
            elif len(ops) == 2:
                R[d] = f'{o}({short(g(ops[1]))})'
            if d.startswith('s'): R['d' + str(int(d[1:]) // 2)] = R[d]
            if d.startswith('d'): R['s' + str(int(d[1:]) * 2)] = R[d]
            if op.split('.')[0][-2:] in ('eq', 'ne', 'mi', 'pl', 'gt', 'lt', 'ge', 'le'): R[d] += '?'
            continue
        if op.startswith('vcmp'):
            emit(f'cmp {short(g(ops[0]))} vs {ops[1] if ops[1].startswith("#") else short(g(ops[1]))}'); continue
        if op in ('cmp', 'cmp.w', 'tst', 'tst.w', 'cmn'):
            emit(f'{op} {short(g(ops[0]))}, {ops[1] if ops[1].startswith("#") else short(g(ops[1]))}'); continue
        if re.match(r'(b|cbz|cbnz|bl|bx|tbb|tbh|it|ite|itt|itte|ittt|ite|pop|push)', op):
            if op.startswith(('push', 'it')): continue
            if op.startswith('pop') and 'pc' not in args: continue
            emit(f'{op} {args}')
            if op in ('cbz', 'cbnz'): out[-1] += f'   ({short(g(ops[0]))})'
            continue
        if op.startswith(('vpush', 'vpop', 'sub', 'bic')) and 'sp' in args: continue
        # default: clobber dest
        if ops:
            R[ops[0]] = f'{op}({",".join(short(g(x)) if not x.startswith("#") else x for x in ops[1:])})'
            if op.startswith(('lsl', 'asr', 'lsr', 'mul', 'sub', 'eor', 'and', 'orr', 'ub', 'sx', 'sdiv', 'udiv', 'rsb', 'ldrd', 'strd', 'ldm', 'stm', 'mla')):
                if op.startswith(('strd', 'stm')): emit(f'{op} {args}')
    except Exception as e:
        emit(f'?? {op} {args} ({e})')
print('\n'.join(out))
