package com.uniyaml.core.contract;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Registry of resolved contracts. */
public final class ContractRegistry {

    public record MergedField(String name, JsonShape shape, boolean required, TrustTier tier,
                              double confidence, boolean disputed) {
    }

    public record ResolvedContract(String id, String kind, TrustTier tier,
                                   Map<String, MergedField> fields, Set<String> disputedFields) {

        public boolean authoritative() {
            return tier.allowsErrors() && disputedFields.isEmpty();
        }
    }

    public record Conflict(String contractId, String field, String detail,
                           TrustTier winner, TrustTier loser, boolean resolvedByTrust) {
    }

/** Registry of resolved contracts. */
    public record Rejected(String file, String reason) {
    }

    private final Map<String, ResolvedContract> contracts;
    private final List<Conflict> conflicts;
    private final List<Rejected> rejectedFiles;
    private final List<Rejected> staleFiles;

    public ContractRegistry(Map<String, ResolvedContract> contracts, List<Conflict> conflicts,
                            List<Rejected> rejectedFiles, List<Rejected> staleFiles) {
        this.contracts = Map.copyOf(contracts);
        this.conflicts = List.copyOf(conflicts);
        this.rejectedFiles = List.copyOf(rejectedFiles);
        this.staleFiles = List.copyOf(staleFiles);
    }

    public Map<String, ResolvedContract> contracts() {
        return contracts;
    }

    public List<Conflict> conflicts() {
        return conflicts;
    }

    public List<Rejected> rejectedFiles() {
        return rejectedFiles;
    }

    public List<Rejected> staleFiles() {
        return staleFiles;
    }

}
