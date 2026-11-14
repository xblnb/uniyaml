package com.uniyaml.core.contract;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** 合并后的契约视图与治理结果。 */
public final class ContractRegistry {

    public record MergedField(String name, JsonShape shape, boolean required, TrustTier tier,
                              double confidence, boolean disputed) {
    }

    public record ResolvedContract(String id, String kind, TrustTier tier,
                                   Map<String, MergedField> fields, Set<String> disputedFields) {

        /** 是否允许产生"错误"级校验：等级够、且没有同级争议。 */
        public boolean authoritative() {
            return tier.allowsErrors() && disputedFields.isEmpty();
        }
    }

    public record Conflict(String contractId, String field, String detail,
                           TrustTier winner, TrustTier loser, boolean resolvedByTrust) {
    }

    /** 被拒绝或判定过期的文件，带原因，便于工具展示。 */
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

    public long authoritativeCount() {
        return contracts.values().stream().filter(ResolvedContract::authoritative).count();
    }
}
