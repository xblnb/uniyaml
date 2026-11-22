package com.uniyaml.core.contract;

/** How much a contract can be trusted. */
public enum TrustTier {
    AUTO(1),
    COMMUNITY(2),
    OFFICIAL(3),
    LOCAL(4);

    private final int rank;

    TrustTier(int rank) {
        this.rank = rank;
    }

    public int rank() {
        return rank;
    }

    public boolean allowsErrors() {
        return this != AUTO;
    }
}
