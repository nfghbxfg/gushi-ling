#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成 Java 版繁->简单字映射表 (T2S.java)。
数据来源: OpenCC 项目 TSCharacters.txt (Apache-2.0)。
只保留 1 对 1 的映射(同一繁体字对多个简体时取第一项)，用于运行期输入的繁简归一化。
用法: python3 gen_t2s.py <TSCharacters.txt> <输出目录>
"""
import sys, os

src = sys.argv[1]
outdir = sys.argv[2]

pairs = {}
with open(src, encoding='utf-8') as f:
    for line in f:
        line = line.rstrip('\n')
        if not line or line.startswith('#'):
            continue
        parts = line.split('\t')
        if len(parts) < 2:
            continue
        k = parts[0]
        vs = parts[1].split(' ')
        if len(k) != 1 or not vs:
            continue
        v = vs[0]
        if len(v) != 1:
            continue
        if ord(k) > 0xFFFF or ord(v) > 0xFFFF:
            continue
        pairs[k] = v

items = sorted(pairs.items())
body = []
line = []
for k, v in items:
    line.append("'\\u%04x','\\u%04x'" % (ord(k), ord(v)))
    if len(line) == 8:
        body.append('        ' + ','.join(line) + ',')
        line = []
if line:
    body.append('        ' + ','.join(line) + ',')

java = """package com.gushi.game;

/**
 * 繁体 -> 简体 单字映射表。
 * 由 OpenCC TSCharacters.txt 生成 (Apache License 2.0)，仅用于玩家输入的繁简归一化，
 * 不影响诗库原文的存储与展示。
 * 生成命令见 tools/gen_t2s.py。
 */
public final class T2S {
    private T2S() {}

    private static final char[] PAIRS = {
%s
    };

    private static char[] TABLE;

    private static void build() {
        char[] t = new char[0x10000];
        for (int i = 0; i < PAIRS.length; i += 2) {
            t[PAIRS[i]] = PAIRS[i + 1];
        }
        TABLE = t;
    }

    /** 繁体字转简体字；非繁体字原样返回。 */
    public static char convert(char c) {
        if (TABLE == null) build();
        char r = TABLE[c];
        return r == 0 ? c : r;
    }

    public static int size() {
        return PAIRS.length / 2;
    }
}
""" % ('\n'.join(body))

os.makedirs(outdir, exist_ok=True)
with open(os.path.join(outdir, 'T2S.java'), 'w', encoding='utf-8') as f:
    f.write(java)
print('T2S.java written, pairs =', len(items))
