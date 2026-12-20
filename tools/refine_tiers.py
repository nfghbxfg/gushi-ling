#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""收紧"名句/核心层"：
  1) 长篇（同一作者+篇名下句子数 > 12）的选本句子，除非是人工校准名句(famous)，否则不再算核心；
  2) 3~4 字的短片段（多为词的断句），除非 famous，否则不再算核心。
被移出的句子降级为 tier1（常见）。规则与 build_poemdb.py 中保持一致。
用法: python3 refine_tiers.py app/assets/poemdb.bin
"""
import struct, sys
from collections import Counter

path = sys.argv[1]
b = bytearray(open(path, 'rb').read())
ver, n, nA, nT, tC, aC, tiC, nD, mL = struct.unpack('>9i', b[4:40])
o = 40 + mL
o += (tC + aC + tiC) * 2
for i in range(nD):
    l = struct.unpack('>H', b[o:o + 2])[0]
    o += 2 + l * 2
offs = struct.unpack('>%di' % n, b[o:o + 4 * n]); o += 4 * n
lens = struct.unpack('>%dH' % n, b[o:o + 2 * n]); o += 2 * n
tier_off = o
tiers = b[o:o + n]
dyn_off = o + n
o = dyn_off + n
famous_off = o
famous = b[o:o + n]
o += n
auth = struct.unpack('>%di' % n, b[o:o + 4 * n]); o += 4 * n
title = struct.unpack('>%di' % n, b[o:o + 4 * n]); o += 4 * n

key_cnt = Counter()
for i in range(n):
    key_cnt[(auth[i], title[i])] += 1

moved_long = 0
moved_short = 0
kept = 0
for i in range(n):
    if tiers[i] != 0:
        continue
    if famous[i]:
        kept += 1
        continue
    key = (auth[i], title[i])
    if key_cnt[key] > 12:
        tiers[i] = 1
        moved_long += 1
    elif lens[i] < 5:
        tiers[i] = 1
        moved_short += 1
    else:
        kept += 1

b[tier_off:tier_off + n] = tiers
open(path, 'wb').write(b)
c = Counter(tiers)
print('core 保留', kept, '长诗降级', moved_long, '短句降级', moved_short)
print('新分层', dict(sorted(c.items())))
