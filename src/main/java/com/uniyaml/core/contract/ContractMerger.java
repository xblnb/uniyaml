package com.uniyaml.core.contract;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Merges community and probe contracts by trust tier. */
public final class ContractMerger {

    private ContractMerger() {
    }

    private record Candidate(ContractEntry entry, TrustTier tier, String origin) {
    }

    private record FieldCandidate(ContractField field, Candidate owner) {
    }

    public static ContractRegistry merge(List<ContractFile> files, Environment environment) {
        List<ContractRegistry.Rejected> rejected = new ArrayList<>();
        List<ContractRegistry.Rejected> stale = new ArrayList<>();
        List<ContractRegistry.Conflict> conflicts = new ArrayList<>();
        Map<String, List<Candidate>> byId = new LinkedHashMap<>();

        for (ContractFile file : files) {
            String reason = rejectReason(file, environment);
            if (reason != null) {
                (reason.startsWith("版本") ? rejected : stale).add(new ContractRegistry.Rejected(file.origin(), reason));
                continue;
            }
            for (ContractEntry entry : file.entries()) {
                byId.computeIfAbsent(entry.id(), key -> new ArrayList<>())
                        .add(new Candidate(entry, file.tier(), file.origin()));
            }
        }

        Map<String, ContractRegistry.ResolvedContract> resolved = new LinkedHashMap<>();

        for (Map.Entry<String, List<Candidate>> item : byId.entrySet()) {
            String id = item.getKey();
            List<Candidate> candidates = item.getValue();

            Map<String, List<FieldCandidate>> byName = new LinkedHashMap<>();
            for (Candidate candidate : candidates) {
                for (ContractField field : candidate.entry().fields()) {
                    byName.computeIfAbsent(field.name(), key -> new ArrayList<>())
                            .add(new FieldCandidate(field, candidate));
                }
            }

            Map<String, ContractRegistry.MergedField> merged = new LinkedHashMap<>();
            Set<String> disputed = new LinkedHashSet<>();

            for (Map.Entry<String, List<FieldCandidate>> fieldEntry : byName.entrySet()) {
                String name = fieldEntry.getKey();
                List<FieldCandidate> fieldCandidates = new ArrayList<>(fieldEntry.getValue());
                fieldCandidates.sort(Comparator
                        .comparingInt((FieldCandidate c) -> c.owner().tier().rank()).reversed()
                        .thenComparing(Comparator.comparingDouble(
                                (FieldCandidate c) -> c.field().confidence()).reversed()));

                FieldCandidate winner = fieldCandidates.get(0);

                for (int i = 1; i < fieldCandidates.size(); i++) {
                    FieldCandidate loser = fieldCandidates.get(i);
                    boolean differs = loser.field().shape() != winner.field().shape()
                            || loser.field().required() != winner.field().required();
                    if (!differs) {
                        continue;
                    }

                    boolean resolvedByTrust = winner.owner().tier().rank() > loser.owner().tier().rank()
                            || winner.field().pinned();
                    conflicts.add(new ContractRegistry.Conflict(id, name,
                            "必填 " + winner.field().required() + " vs " + loser.field().required()
                                    + "，形状 " + winner.field().shape() + " vs " + loser.field().shape(),
                            winner.owner().tier(), loser.owner().tier(), resolvedByTrust));

                    if (!resolvedByTrust) {
                        disputed.add(name);
                    }
                }

                merged.put(name, new ContractRegistry.MergedField(
                        name, winner.field().shape(), winner.field().required(),
                        winner.owner().tier(), winner.field().confidence(), disputed.contains(name)));
            }

            TrustTier tier = merged.values().stream()
                    .map(ContractRegistry.MergedField::tier)
                    .max(Comparator.comparingInt(TrustTier::rank))
                    .orElse(TrustTier.AUTO);

            resolved.put(id, new ContractRegistry.ResolvedContract(
                    id, candidates.get(0).entry().kind(), tier, merged, disputed));
        }

        return new ContractRegistry(resolved, conflicts, rejected, stale);
    }

    private static String rejectReason(ContractFile file, Environment environment) {
        if (!file.minecraft().equals(environment.minecraft())) {
            return "版本不匹配：mc=" + file.minecraft() + "，环境=" + environment.minecraft();
        }
        if (!file.loader().equals(environment.loader())) {
            return "版本不匹配：loader=" + file.loader() + "，环境=" + environment.loader();
        }
        if (!file.loaderVersion().isEmpty() && !environment.loaderVersion().isEmpty()
                && !file.loaderVersion().equals(environment.loaderVersion())) {
            return "加载器版本不一致：契约=" + file.loaderVersion()
                    + "，环境=" + environment.loaderVersion();
        }
        for (Map.Entry<String, String> mod : file.modVersions().entrySet()) {
            String current = environment.modVersions().get(mod.getKey());
            if (current != null && !current.equals(mod.getValue())) {
                return "mod 版本过期：" + mod.getKey() + " 契约=" + mod.getValue() + "，当前=" + current;
            }
        }
        return null;
    }
}
