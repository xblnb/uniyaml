package com.uniyaml.core.contract;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Extracts recipe shapes from real datapack files. */
public final class RecipeProbe {

    private static final int MAX_ATTEMPTS = 32;

    private final Oracle oracle;
    private final List<Object> genericCandidates;
    private java.util.Map<String, List<Object>> observedValues = java.util.Map.of();

    public RecipeProbe(Oracle oracle) {
        this.oracle = oracle;
        this.genericCandidates = List.<Object>of("minecraft:stone", 1, true,
                List.of("minecraft:stone"), Map.of("item", "minecraft:stone"));
    }

    public ProbedContract probe(String typeId, java.util.Map<String, List<Object>> observed) {
        this.observedValues = observed == null ? java.util.Map.of() : observed;
        try {
            return probe(typeId, observed.keySet());
        } finally {
            this.observedValues = java.util.Map.of();
        }
    }

    public ProbedContract probe(String typeId, Collection<String> candidateNames) {
        List<ProbedContract.Field> fields = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("type", typeId);

        boolean complete = false;
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            Oracle.Result result = oracle.probe(typeId, doc);

            if (result.accepted()) {
                complete = true;
                break;
            }

            Optional<String> missing = OracleMessage.missingField(result.error());
            if (missing.isEmpty()) {
                notes.add("无法继续构造必填字段: " + result.error());
                break;
            }

            String name = missing.get();
            if (doc.containsKey(name)) {
                notes.add("字段 `" + name + "` 重复要求缺失，停止（可能是嵌套结构）");
                break;
            }
            Optional<Object> value = findValue(name, doc, typeId);
            if (value.isEmpty()) {
                notes.add("字段 `" + name + "` 找不到合法取值");
                break;
            }

            doc.put(name, value.get());
            fields.add(new ProbedContract.Field(name, JsonShape.of(value.get()), true));
        }

        if (!complete) {
            return ProbedContract.of(typeId, fields, notes);
        }
        Map<String, Object> requiredDoc = new LinkedHashMap<>(doc);

        for (String name : candidateNames) {
            if (name.equals("type") || name.startsWith("neoforge:") || doc.containsKey(name)) {
                continue;
            }
            Optional<Object> value = tryOptional(name, doc, typeId);
            value.ifPresent(found -> {
                doc.put(name, found);
                fields.add(new ProbedContract.Field(name, JsonShape.of(found), false));
            });
        }

        Map<String, Object> example = requiredDoc;
        if (oracle.probe(typeId, doc).accepted()) {
            example = new LinkedHashMap<>(doc);
        }
        return ProbedContract.of(typeId, fields, notes, example);
    }

    private Optional<Object> findValue(String name, Map<String, Object> doc, String typeId) {
        for (Object candidate : candidatesFor(name)) {
            Map<String, Object> trial = new LinkedHashMap<>(doc);
            trial.put(name, candidate);

            Oracle.Result result = oracle.probe(typeId, trial);
            if (result.accepted()) {
                return Optional.of(candidate);
            }

            Optional<String> stillMissing = OracleMessage.missingField(result.error());
            if (stillMissing.isPresent() && stillMissing.get().equals(name)) {
                continue;
            }
            if (stillMissing.isPresent()) {
                return Optional.of(candidate);
            }
            if (!OracleMessage.isTypeError(result.error())) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }

    private Optional<Object> tryOptional(String name, Map<String, Object> doc, String typeId) {
        for (Object candidate : candidatesFor(name)) {
            Map<String, Object> trial = new LinkedHashMap<>(doc);
            trial.put(name, candidate);

            Oracle.Result result = oracle.probe(typeId, trial);
            if (result.accepted()) {
                return Optional.of(candidate);
            }

            Optional<String> unknown = OracleMessage.unknownField(result.error());
            if (unknown.isPresent() && unknown.get().equals(name)) {
                return Optional.empty();
            }

            if (OracleMessage.missingField(result.error()).isPresent()
                    || !OracleMessage.isTypeError(result.error())) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }

    private List<Object> candidatesFor(String name) {
        List<Object> merged = new java.util.ArrayList<>(observedValues.getOrDefault(name, List.of()));
        merged.addAll(builtinCandidatesFor(name));
        return merged;
    }

    private List<Object> builtinCandidatesFor(String name) {
        return switch (name) {
            case "pattern" -> List.<Object>of(List.of("R"));
            case "key" -> List.<Object>of(Map.of("R", Map.of("item", "minecraft:stone")));
            case "result" -> List.<Object>of(Map.of("id", "minecraft:stone"));
            case "ingredients" -> List.<Object>of(List.of(Map.of("item", "minecraft:stone")));
            case "ingredient", "template", "base", "addition" ->
                    List.of(Map.of("item", "minecraft:stone"), "minecraft:stone");
            case "experience" -> List.<Object>of(0.5, 1);
            case "cookingtime" -> List.<Object>of(100);
            case "group" -> List.<Object>of("group");
            case "category" -> List.<Object>of("misc");
            case "show_notification" -> List.<Object>of(true);
            default -> genericCandidates;
        };
    }
}
