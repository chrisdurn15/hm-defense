"""Follow one device's path through a method that branches on -[EAGLView deviceType] (1 iPad, 2 iPhone,
3 retina iPhone). Prints the addresses on that path, for dec.py (HMD_PATH=file) or for reading.

Usage: python3 devpath.py START END [DEVICE=3] > path.txt
       HMD_PATH=path.txt python3 dec.py START END

Only branches whose comparison involves the deviceType result (or the _deviceType ivar) are decided; any other
conditional branch, and backward branches (loops), fall through to the next instruction. Forward unconditional
branches are followed. Good for init/layout code; check loops by hand."""
import os, re, sys
WORK = os.environ.get('HMD_WORK', '/tmp/hmd')
start, end = int(sys.argv[1], 16), int(sys.argv[2], 16)
device = int(sys.argv[3]) if len(sys.argv) > 3 else 3

ins = []
for l in open(WORK + '/ann2.txt'):
    m = re.match(r'\s*([0-9a-f]+):\s+(\S+)\s*(.*)', l)
    if m:
        a = int(m.group(1), 16)
        if start <= a < end:
            ins.append((a, m.group(2), m.group(3)))
index = {a: i for i, (a, _, _) in enumerate(ins)}

COND = {'eq': lambda d: d == 0, 'ne': lambda d: d != 0, 'gt': lambda d: d > 0, 'ge': lambda d: d >= 0,
        'lt': lambda d: d < 0, 'le': lambda d: d <= 0, 'hi': lambda d: d > 0, 'hs': lambda d: d >= 0,
        'lo': lambda d: d < 0, 'ls': lambda d: d <= 0, 'mi': lambda d: d < 0, 'pl': lambda d: d >= 0}

known = {}        # register -> device value
flags = None      # (value - imm) of the last cmp on a known register, or None
pending_dev = False
path = []
i = 0
it_conds = []
steps = 0
while 0 <= i < len(ins) and steps < 20000:
    steps += 1
    a, op, args = ins[i]
    path.append(a)
    nxt = i + 1
    # an objc call whose selector is deviceType returns the device in r0
    if 'sel deviceType' in args or 'ivar _deviceType' in args:
        pending_dev = True
    if op.startswith('blx'):
        known.pop('r0', None); known.pop('r1', None); known.pop('r2', None); known.pop('r3', None)
        if pending_dev:
            known['r0'] = device
            pending_dev = False
    elif pending_dev and re.match(r'ldr', op) and 'ivar _deviceType' not in args:
        pass
    m = re.match(r'(r\d+|r1[0-2]), (r\d+|r1[0-2])$', args)
    if op in ('mov', 'mov.w') and m:
        if m.group(2) in known: known[m.group(1)] = known[m.group(2)]
        else: known.pop(m.group(1), None)
    elif op.startswith('ldr') and pending_dev and '_deviceType' not in args:
        pass
    m = re.match(r'(r\d+|r1[0-2]), #(0x[0-9a-f]+|\d+)$', args)
    if op in ('cmp', 'cmp.w'):
        flags = (known[m.group(1)] - int(m.group(2), 0)) if (m and m.group(1) in known) else None
    if op.startswith('it'):
        cond = args.strip()
        # it / itt / ite ...: the pattern after 'it' says which of the next instructions run on cond / !cond
        pattern = 't' + op[2:]
        it_conds = [(c, cond) for c in pattern]
    elif it_conds:
        c, cond = it_conds.pop(0)
        if flags is not None:
            run = COND[cond](flags) if c == 't' else not COND[cond](flags)
            if not run:
                path.pop()
    # branches
    m = re.match(r'(b|b\.w|beq|bne|bgt|bge|blt|ble|bhi|bhs|blo|bls|bmi|bpl)(\.w)?$', op)
    t = re.search(r'0x([0-9a-f]+)', args)
    if m and t:
        target = int(t.group(1), 16)
        cond = m.group(1)[1:] if m.group(1) not in ('b', 'b.w') else ''
        take = False
        if not cond:
            take = target > a
        elif flags is not None:
            take = COND[cond](flags)
        if take and target in index:
            nxt = index[target]
    m = re.match(r'(cbz|cbnz)$', op)
    i = nxt
for a in path:
    print('%x' % a)
