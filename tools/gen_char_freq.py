#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""统计诗库中每个汉字出现的「句子数」（文档频次），生成 char_freq.txt。

用法: python3 tools/gen_char_freq.py app/assets/poemdb.bin app/assets/char_freq.txt
输出格式: 每行 `字\t句子数`，按句子数从高到低排序。
用途: 引擎据此为汉字评定「常见等级」，用于：
  - 接龙：应用回句时优先保证末字常见（玩家好接）
  - 飞花令/双飞令：令字优先从高频字中选取
"""
import struct
import sys
from collections import Counter


def main():
    src = sys.argv[1] if len(sys.argv) > 1 else "app/assets/poemdb.bin"
    dst = sys.argv[2] if len(sys.argv) > 2 else "app/assets/char_freq.txt"
    with open(src, "rb") as f:
        data = f.read()

    hdr = struct.unpack_from(">10i", data, 0)
    (magic, version, n_sent, n_auth, n_title, text_chars, auth_chars,
     title_chars, n_dyn, meta_bytes) = hdr
    if magic != 0x47534442:
        raise SystemExit("bad magic")
    if version != 1:
        raise SystemExit("bad version")

    p = 40 + meta_bytes
    pool = data[p:p + text_chars * 2]
    p += text_chars * 2 + auth_chars * 2 + title_chars * 2
    for _ in range(n_dyn):
        l = struct.unpack_from(">h", data, p)[0]
        p += 2 + l * 2
    off = struct.unpack_from(">%di" % n_sent, data, p)
    p += 4 * n_sent
    lens = struct.unpack_from(">%dh" % n_sent, data, p)

    cnt = Counter()
    for i in range(n_sent):
        l = lens[i]
        if l <= 0:
            continue
        o = off[i] * 2
        s = pool[o:o + l * 2].decode("utf-16-be", "ignore")
        for ch in set(s):
            if "\u4e00" <= ch <= "\u9fff":
                cnt[ch] += 1

    items = sorted(cnt.items(), key=lambda kv: (-kv[1], kv[0]))
    with open(dst, "w", encoding="utf-8") as f:
        for ch, c in items:
            f.write("%s\t%d\n" % (ch, c))
    print("sentences=%d distinct_han=%d top20=%s" % (
        n_sent, len(items), " ".join("%s:%d" % kv for kv in items[:20])))
    print("wrote", dst)


if __name__ == "__main__":
    main()
