#!/usr/bin/env python3
# 生成一个 mini 诗库（用于 Robolectric/UI 自动化测试，避免加载 91MB 全量库）
import json,struct,sys,glob,re
from opencc import OpenCC
cc=OpenCC('t2s'); SPLIT=re.compile(r'[，。！？；：、,.!?;:\s（）()“”"\'‘’《》\[\]—…·　]+')
DYN=['先秦','汉','魏晋','南北朝','隋','唐','五代','宋','元','明','清','近现代','蒙学']
db={}
for p in sorted(glob.glob('/tmp/cp/全唐诗/poet.tang.*.json'))[:3]:
    d=json.load(open(p))
    for o in d:
        a=(o.get('author') or ''); t=(o.get('title') or '')
        for para in o.get('paragraphs') or []:
            for s in SPLIT.split(para):
                s=''.join(c for c in cc.convert(s) if '\u4e00'<=c<='\u9fff')
                if 3<=len(s)<=18 and s not in db: db[s]=(a,t,5)
for p in sorted(glob.glob('/tmp/cp/宋词/ci.song.*.json'))[:2]:
    d=json.load(open(p))
    for o in d:
        a=(o.get('author') or ''); t=(o.get('rhythmic') or o.get('title') or '')
        for para in o.get('paragraphs') or []:
            for s in SPLIT.split(para):
                s=''.join(c for c in cc.convert(s) if '\u4e00'<=c<='\u9fff')
                if 3<=len(s)<=18 and s not in db: db[s]=(a,t,7)
recs=[(s,v[0],v[1],v[2]) for s,v in db.items()]
auth=sorted(set(r[1] for r in recs if r[1])); title=sorted(set(r[2] for r in recs if r[2]))
ai={a:i for i,a in enumerate(auth)}; ti={t:i for i,t in enumerate(title)}
text=''.join(r[0] for r in recs)
offs=[];p=0
for r in recs: offs.append(p); p+=len(r[0])
meta=json.dumps({'mini':True},ensure_ascii=False).encode()
b=bytearray()
w=b.extend
w(b'GSDB'); w(struct.pack('>i',1)); w(struct.pack('>i',len(recs)))
w(struct.pack('>i',len(auth))); w(struct.pack('>i',len(title)))
w(struct.pack('>i',len(text))); w(struct.pack('>i',sum(len(a) for a in auth))); w(struct.pack('>i',sum(len(t) for t in title)))
w(struct.pack('>i',len(DYN))); w(struct.pack('>i',len(meta))); w(meta)
w(text.encode('utf-16-be')); w(''.join(auth).encode('utf-16-be')); w(''.join(title).encode('utf-16-be'))
for d in DYN: w(struct.pack('>H',len(d))); w(d.encode('utf-16-be'))
for o in offs: w(struct.pack('>i',o))
for r in recs: w(struct.pack('>H',len(r[0])))
for r in recs: w(bytes([0 if len(r[0])<=9 else 2]))
for r in recs: w(bytes([r[3]]))
for r in recs: w(struct.pack('>i',ai.get(r[1],-1)))
for r in recs: w(struct.pack('>i',ti.get(r[2],-1)))
ao=[];p=0
for a in auth: ao.append(p); p+=len(a)
for o in ao: w(struct.pack('>i',o))
for a in auth: w(struct.pack('>H',len(a)))
to=[];p=0
for t in title: to.append(p); p+=len(t)
for o in to: w(struct.pack('>i',o))
for t in title: w(struct.pack('>H',len(t)))
open(sys.argv[1],'wb').write(b)
print('mini db',len(recs),'sentences',round(len(b)/1e6,2),'MB')
