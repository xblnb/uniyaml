package com.uniyaml.core.contract;

/** Versions a contract was observed in. */
public record Environment(String minecraft, String loader, String loaderVersion,
                          java.util.Map<String, String> modVersions) {

    public Environment {
        modVersions = java.util.Map.copyOf(modVersions);
    }
}
