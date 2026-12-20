#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""为双字组合池补充「常见交集」计数，用于双飞令按难度挑选组合。
输出格式：组合,总交集数,核心交集数,常见交集数(tier<=1)
用法: python3 gen_dual_pairs.py app/assets/poemdb.bin app/assets/dual_pairs.txt
"""
import struct, sys
from collections import Counter

def read_bin(path):
    b = open(path, 'rb').read()
    ver, n, nA, nT, tC, aC, tiC, nD, mL = struct.unpack('>9i', b[4:40])
    o = 40 + mL
    text = b[o:o + tC * 2].decode('utf-16-be'); o += tC * 2 + aC * 2 + tiC * 2
    for i in range(nD):
        l = struct.unpack('>H', b[o:o + 2])[0]; o += 2 + l * 2
    offs = struct.unpack('>%di' % n, b[o:o + 4 * n]); o += 4 * n
    lens = struct.unpack('>%dH' % n, b[o:o + 2 * n]); o += 2 * n
    tiers = b[o:o + n]
    return text, offs, lens, tiers, n

text, offs, lens, tiers, n = read_bin(sys.argv[1])
rows = [ln.strip().split(',') for ln in open(sys.argv[2], encoding='utf-8') if ln.strip()]
pairs = [(r[0], int(r[1])) for r in rows if len(r) >= 2]
charset = set()
for p, _ in pairs:
    charset.update(p)
pairset = {}
for idx, (p, tot) in enumerate(pairs):
    pairset[(p[0], p[1])] = idx
core_cnt = Counter()
common_cnt = Counter()
for i in range(n):
    t = tiers[i]
    if t > 1:
        continue
    s = text[offs[i]:offs[i] + lens[i]]
    cs = sorted(set(c for c in s if c in charset))
    for a in range(len(cs)):
        for b in range(a + 1, len(cs)):
            k = (cs[a], cs[b])
            if k in pairset:
                if t == 0:
                    core_cnt[k] += 1
                common_cnt[k] += 1
# 让组合按"更常见的语序"展示（如 风雨 而不是 雨风）
bigram = Counter()
for i in range(n):
    if tiers[i] > 1:
        continue
    s = text[offs[i]:offs[i] + lens[i]]
    for j in range(len(s) - 1):
        bigram[s[j:j + 2]] += 1
with open(sys.argv[2], 'w', encoding='utf-8') as f:
    for p, tot in pairs:
        a, b = p[0], p[1]
        ordered = a + b if bigram[a + b] >= bigram[b + a] else b + a
        f.write('%s,%d,%d,%d\n' % (ordered, tot, core_cnt.get((a, b), 0), common_cnt.get((a, b), 0)))
print('pairs', len(pairs), 'with core>=1:', sum(1 for p, _ in pairs if core_cnt.get((p[0], p[1]), 0) >= 1),
      'core>=3:', sum(1 for p, _ in pairs if core_cnt.get((p[0], p[1]), 0) >= 3),
      'common>=5:', sum(1 for p, _ in pairs if common_cnt.get((p[0], p[1]), 0) >= 5))
top = sorted(pairs, key=lambda x: -core_cnt.get((x[0][0], x[0][1]), 0))[:20]
print('top core pairs:', [(p, core_cnt.get((p[0], p[1]), 0), tot) for p, tot in top])
