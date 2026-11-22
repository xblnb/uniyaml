package com.uniyaml.core.contract;

/** One field of a contract. */
public record ContractField(String name, JsonShape shape, boolean required, double confidence, boolean pinned) {

    public static ContractField of(String name, JsonShape shape, boolean required, double confidence) {
        return new ContractField(name, shape, required, confidence, false);
    }
}
