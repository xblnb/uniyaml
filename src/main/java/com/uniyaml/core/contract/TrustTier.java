package com.uniyaml.core.contract;

/**
 * 契约来源的信任等级。
 *
 * <p>合并时按等级优先；等级相同又互相矛盾时才标"争议"并降级。
 * 这样"人工修正"永远压得住"自动扫描"，而两个自动来源打架时不会假装自己知道。</p>
 */
public enum TrustTier {
    /** 工具自动探测/静态分析产出。 */
    AUTO(1),
    /** 社区共享的契约包。 */
    COMMUNITY(2),
    /** 随模组或整合包分发的官方契约。 */
    OFFICIAL(3),
    /** 本地人工修正，优先级最高。 */
    LOCAL(4);

    private final int rank;

    TrustTier(int rank) {
        this.rank = rank;
    }

    public int rank() {
        return rank;
    }

    /** 只有不低于这个等级、且没有争议的字段才允许产生"错误"级校验。 */
    public boolean allowsErrors() {
        return this != AUTO;
    }
}
