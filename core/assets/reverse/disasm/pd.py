import os as _os
WORK = _os.environ.get('HMD_WORK', '/tmp/hmd')
BINPATH = _os.environ.get('HMD_BIN', WORK + '/MachDefense')
HERE = _os.path.dirname(_os.path.abspath(__file__))
import sys,re,struct,subprocess
s,e=sys.argv[1],sys.argv[2]
out=subprocess.run(['python3',HERE + '/dump_fn.py',s,e,BINPATH],capture_output=True,text=True).stdout.split('\n')
lo={};res=[]
for l in out:
    m=re.match(r'\s*([0-9a-f]+):\s+(\S+)\s*(.*)',l)
    if not m: continue
    a,op,args=m.groups(); args=re.sub(r'<dyld_stub_binder[^>]*>|@ imm = #\S+','',args).strip()
    args=re.sub(r'\s+',' ',args)
    if op in('movw',):
        r,v=args.split(', #'); lo[r]=(int(v,16),len(res)); res.append(f'{a}: mov {r}, #{v}'); continue
    if op=='movt':
        r,v=args.split(', #'); lv,idx=lo.pop(r,(0,None)); val=(int(v,16)<<16)|lv
        if idx is not None: res[idx]=None
        f=struct.unpack('<f',struct.pack('<I',val))[0]
        if 0x40000<val<0x70000: continue  # address part, pc-relative
        res.append(f'{a}: mov {r}, #{hex(val)}  (f={f:.6g})'); continue
    if re.match(r'ldr(\.w)?$',op) and re.fullmatch(r'r\d+, \[r\d+\]',args): continue
    if op=='blx' and '0x5cf8c' in args: res.append(f'{a}: ->call'); continue
    if op=='vorr' and args=='d0, d0, d0': continue
    res.append(f'{a}: {op} {args}')
print('\n'.join(x[:100] for x in res if x))
