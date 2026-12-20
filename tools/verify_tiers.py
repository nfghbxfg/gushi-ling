#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""对比两个诗库版本在「独立验证集」上的常见度分层表现。
用法: python3 verify_tiers.py <v1.bin> <v2.bin> <validation_lines.txt> <core_lines.txt>
"""
import struct, sys
from opencc import OpenCC
cc = OpenCC('t2s')

def read_bin(path):
    b = open(path, 'rb').read()
    ver, n, nA, nT, tC, aC, tiC, nD, mL = struct.unpack('>9i', b[4:40])
    o = 40 + mL
    text = b[o:o + tC * 2].decode('utf-16-be'); o += tC * 2
    o += aC * 2 + tiC * 2
    for i in range(nD):
        l = struct.unpack('>H', b[o:o + 2])[0]; o += 2 + l * 2
    offs = struct.unpack('>%di' % n, b[o:o + 4 * n]); o += 4 * n
    lens = struct.unpack('>%dH' % n, b[o:o + 2 * n]); o += 2 * n
    tiers = b[o:o + n]
    out = {}
    for i in range(n):
        s = text[offs[i]:offs[i] + lens[i]]
        out[s] = tiers[i]
    return out

def norm(s):
    s = cc.convert(s.strip())
    return ''.join(c for c in s if '\u4e00' <= c <= '\u9fff')

v1 = read_bin(sys.argv[1])
v2 = read_bin(sys.argv[2])
core = set()
for line in open(sys.argv[4], encoding='utf-8'):
    line = line.strip()
    if line and not line.startswith('#'):
        core.add(norm(line))
val = []
for line in open(sys.argv[3], encoding='utf-8'):
    line = line.strip()
    if not line or line.startswith('#'):
        continue
    n = norm(line)
    if n in core:
        continue
    val.append(n)
print('验证集条数（剔除与核心表重复）:', len(val))

def report(name, tab, ids):
    rows = []
    miss = 0
    for n in ids:
        t = tab.get(n)
        if t is None:
            miss += 1
        else:
            rows.append(t)
    if not rows:
        print(name, '无命中'); return
    avg = sum(rows) / len(rows)
    top1 = sum(1 for t in rows if t <= 1) / len(rows)
    top2 = sum(1 for t in rows if t <= 2) / len(rows)
    print('%-4s 命中 %d/%d  平均层 %.3f  tier0+1 占比 %.1f%%  tier0-2 占比 %.1f%%'
          % (name, len(rows), len(ids), avg, top1 * 100, top2 * 100))
    return avg, top1, top2

for label, tab in (('v1', v1), ('v2', v2)):
    report(label, tab, val)

# 补充：整体分层规模
from collections import Counter
for label, tab in (('v1', v1), ('v2', v2)):
    c = Counter(tab.values())
    print(label, '分层规模', dict(sorted(c.items())))
