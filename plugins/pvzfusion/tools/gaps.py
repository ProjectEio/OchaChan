"""Re-analyze only the undefined function frontier, preserving the caller's ABI."""

import concurrent.futures
import json
import re
import shutil
import subprocess
import sys
import time
from collections import Counter
from pathlib import Path

import resolve
from all import HERE,WORK
from data_link import BASE

OUT=WORK/'accelerated'
PRIOR=WORK/'resolved'
CODE=re.compile(r'\b(?:sub|unk|qword)_(18[A-F0-9]{7})\b')
FUNC=re.compile(r'\b((?:sub_18[A-F0-9]{7}|il2cpp_\w+|pf_\w+))\(')
NATIVE={0x36fa60:'__int64 __fastcall F(void *)',0x36fa80:'__int64 __fastcall F(void *)'}
ALIASES={'_QWORD':'unsigned __int64','_DWORD':'unsigned int','_WORD':'unsigned short','_BYTE':'unsigned char','_OWORD':'unsigned __int128','_BOOL8':'__int64','_BOOL4':'int','_BOOL1':'char'}
def inputs():
    return set((WORK/'mapped/missing-symbols.txt').read_text().splitlines())


def collect():
    names=inputs()
    bodies={}
    declarations={}
    for r in resolve.records(sorted((PRIOR/'c').glob('*.jsonl'))):
        if not r.get('c'):continue
        a=r['rva']
        head=' '.join(s for s in r['c'].partition('{')[0].strip().splitlines() if not s.startswith('//'))
        if len(head)>1800 or '(' not in head:continue
        declarations[a]=head
        m=FUNC.search(head)
        if m and m[1] in names:bodies[a]=r['c']
    (OUT/'inspect.json').write_text(json.dumps(bodies))
    (OUT/'decl.json').write_text(json.dumps(declarations))


def tables():
    bodies={int(k):v for k,v in json.loads((OUT/'inspect.json').read_text()).items()}
    decls={int(k):v for k,v in json.loads((OUT/'decl.json').read_text()).items()}
    if {FUNC.search(decls[a])[1] for a in bodies}!=inputs():
        raise ValueError('Cached addresses do not match the outstanding symbols')
    return bodies,decls


def prototype(a,decl):
    m=FUNC.search(decl)
    if not m or not decl.endswith(')') or m[1].startswith('pf_'):return None
    if not (m[1]==f'sub_{BASE+a:X}' or m[1].startswith('il2cpp_')):return None
    proto=NATIVE.get(a,decl.replace(m[1]+'(','F('))
    proto=re.sub(r'\s*\ba\d+\b','',proto)
    proto=re.sub(r'\b_[A-Z]+\d*\b',lambda m:ALIASES.get(m[0],m[0]),proto)
    proto=proto.replace('()','(void)')
    return proto.replace('F(',f'pg_{a:08X}(')+';'


def export(ida,workers):
    start=time.monotonic()
    bodies,decls=tables()
    doc=json.loads((WORK/'dump/script.json').read_text(encoding='utf-8-sig'))
    order=sorted(doc['Addresses'])
    ends=dict(zip(order,order[1:]+[0x2bfc000],strict=True))
    meta={r['Address'] for t in ('ScriptMetadata','ScriptMetadataMethod','ScriptString') for r in doc[t]}
    groups=[[] for _ in range(workers)]
    size=[0]*workers
    for a in sorted(bodies,key=lambda x:-len(bodies[x])):
        k=size.index(min(size))
        groups[k].append(a)
        size[k]+=len(bodies[a])
    def worker(i):
        group=sorted(groups[i])
        folder=OUT/f'ida-{i}'
        folder.mkdir(exist_ok=True)
        refs=Counter(int(s,16)-BASE for a in group for s in CODE.findall(bodies[a]))
        selected=set(group)|{a for a,n in refs.items() if n>=2 or a in bodies or a<0x3f7000}
        types={a:p for a in sorted(selected) if (p:=prototype(a,decls.get(a,'')))}
        job={'targets':[(a,ends.get(a,a+12)) for a in group],'decls':types,'slots':sorted(set(refs)&meta)}
        (folder/'job.json').write_text(json.dumps(job))
        db=folder/'gap.i64'
        shutil.copyfile(WORK/'ida/fusion.i64',db)
        print(i,'IDA requests',len(group),'types',len(types),'metadata',len(job['slots']),flush=True)
        subprocess.run([ida,'-A','-a',f'-L{folder/"ida.log"}',f'-S"{HERE/"ida_gap.py"}"',db],
                       check=True,cwd=folder,stdout=subprocess.DEVNULL)
        print(i,'IDA complete',round(time.monotonic()-start,1),flush=True)
    with concurrent.futures.ThreadPoolExecutor(max_workers=workers) as pool:
        list(pool.map(worker,range(workers)))
    records=list(resolve.records([OUT/f'ida-{i}/output.jsonl' for i in range(workers)]))
    if len(records)!=len(bodies) or {r['rva'] for r in records}!=set(bodies): raise ValueError('Bad coverage')
    with (OUT/'reanalyzed.jsonl').open('w',encoding='utf8',newline='\n') as f:
        for r in sorted(records,key=lambda r:r['rva']):print(json.dumps(r),file=f)
    print('Re-analyzed',len(records),'partial',sum(bool(r.get('partial')) for r in records),'failed',sum('error' in r for r in records),flush=True)

if __name__=='__main__':
    OUT.mkdir(exist_ok=True)
    if '--cached-plan' not in sys.argv:collect()
    export(Path(sys.argv[1]).resolve(),int(sys.argv[2]))
