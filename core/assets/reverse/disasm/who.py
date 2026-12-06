import os as _os
WORK = _os.environ.get('HMD_WORK', '/tmp/hmd')
BINPATH = _os.environ.get('HMD_BIN', WORK + '/MachDefense')
HERE = _os.path.dirname(_os.path.abspath(__file__))
import json,sys,bisect,re
imps=json.load(open(WORK + '/imps.json')); addrs=[a for a,_,_ in imps]
pat=sys.argv[1]; seen={}
for l in open(WORK + '/ann2.txt'):
    if re.search(pat,l):
        m=re.match(r'\s*([0-9a-f]+):',l)
        if not m: continue
        a=int(m.group(1),16); i=bisect.bisect_right(addrs,a)-1
        if i>=0: k=f'{imps[i][1]} {imps[i][2]} @{imps[i][0]:x}'; seen[k]=seen.get(k,0)+1
for k,v in seen.items(): print(v,k)
