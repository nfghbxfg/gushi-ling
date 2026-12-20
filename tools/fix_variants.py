#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""清理诗库正文/作者/篇名中残留的繁体异体写法（一码对一码，等长措换，不破坏偏移）。

用法: python3 tools/fix_variants.py app/assets/poemdb.bin
说明: 只替换与简体规范字一一对应的异体/旧字形（如 隠→隐、簷→檐、疎→疏、谿→溪），
      不动「乾/於/麽/徵/昇」等本身也是规范简体用法的字。
"""
import struct
import sys

VARIANTS = {
    '隠': '隐', '疎': '疏', '踈': '疏', '簷': '檐', '谿': '溪', '椀': '碗',
    '鳯': '凤', '廻': '回', '囘': '回', '囬': '回', '揺': '摇', '鸎': '莺',
    '鶯': '莺', '渇': '渴', '専': '专', '氷': '冰', '貎': '貌', '捜': '搜',
    '戸': '户', '冩': '写', '寫': '写', '聴': '听', '黒': '黑', '倂': '并',
    '豊': '丰', '亊': '事', '穂': '穗', '靣': '面', '稲': '稻', '鉄': '铁',
    '凢': '凡', '靑': '青', '関': '关', '銭': '钱', '酔': '醉', '暁': '晓',
    '晩': '晚', '亀': '龟', '乗': '乘', '蔵': '藏', '桜': '樱', '櫻': '樱',
    '衆': '众', '嚴': '严', '厳': '严', '暦': '历', '覚': '觉', '戦': '战',
    '発': '发', '観': '观', '訳': '译', '読': '读', '貎': '貌', '夀': '寿',
    '髙': '高', '﨑': '崎', '嶋': '岛', '嶌': '岛', '鬪': '斗', '鬥': '斗',
    '閒': '闲', '裡': '里', '喫': '吃', '峯': '峰', '羣': '群', '併': '并',
    '綉': '绣', '繡': '绣', '麯': '曲', '麴': '曲', '蹟': '迹', '跡': '迹',
    '迴': '回', '霊': '灵', '鷄': '鸡', '黄': '黄',
}


def main():
    path = sys.argv[1] if len(sys.argv) > 1 else 'app/assets/poemdb.bin'
    data = bytearray(open(path, 'rb').read())
    (magic, version, n_sent, n_auth, n_title, text_chars, auth_chars,
     title_chars, n_dyn, meta_bytes) = struct.unpack_from('>10i', data, 0)
    p = 40 + meta_bytes
    tr = str.maketrans(VARIANTS)
    total = 0
    for chars in (text_chars, auth_chars, title_chars):
        seg = bytes(data[p:p + chars * 2])
        dec = seg.decode('utf-16-be', 'ignore')
        hit = sum(dec.count(k) for k in VARIANTS)
        if hit:
            out = dec.translate(tr).encode('utf-16-be')
            assert len(out) == len(seg), 'length changed!'
            data[p:p + chars * 2] = out
            total += hit
        p += chars * 2
    open(path, 'wb').write(data)
    print('replaced variant chars:', total)


if __name__ == '__main__':
    main()
