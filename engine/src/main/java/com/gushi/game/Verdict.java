package com.gushi.game;

/**
 * 一次判定结果。
 */
public final class Verdict {

    public enum Code {
        OK,             // 与诗库完全一致
        OK_VARIANT,     // 与诗库相差 1~2 字，按版本差异接受
        OK_UNVERIFIED,  // 符合规则但诗库未收录（按有效处理）
        ERR_EMPTY,
        ERR_TOO_SHORT,
        ERR_REPEAT,
        ERR_RELAY_HEAD,   // 接龙没接上
        ERR_NO_TOKEN,     // 令字一个都没出现
        ERR_ONLY_ONE_TOKEN, // 双飞令只出现一个令字
        ERR_TWO_CLAUSES,  // 两个令字分处两句
        ERR_TOO_LONG
    }

    public final Code code;
    public final String message;
    public final int sentenceId;
    public final String canonical;
    public final String source;
    public final int tier;
    public final int distance;

    public Verdict(Code code, String message, int sentenceId, String canonical,
                   String source, int tier, int distance) {
        this.code = code;
        this.message = message;
        this.sentenceId = sentenceId;
        this.canonical = canonical;
        this.source = source;
        this.tier = tier;
        this.distance = distance;
    }

    public boolean ok() {
        return code == Code.OK || code == Code.OK_VARIANT || code == Code.OK_UNVERIFIED;
    }
}
