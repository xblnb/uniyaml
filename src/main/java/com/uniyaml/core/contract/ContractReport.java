package com.uniyaml.core.contract;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.uniyaml.core.JsonCanonical;

/**
 * 契约合并结果的**规范输出**（规范第 7 节）。
 *
 * <p>工具之间的比对、一致性用例的期望文件，都以这个形式为准：
 * 契约按 id 升序、字段按 name 升序、对象键由 {@link JsonCanonical} 排序。</p>
 */
public final class ContractReport {

    public static final String SCHEMA = "uniyaml/contracts@1";

    private ContractReport() {
    }

    public static String toJson(ContractRegistry registry, Environment environment) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("schema", SCHEMA);
        root.put("environment", environment(environment));
        root.put("contracts", contracts(registry));
        root.put("conflicts", conflicts(registry));
        root.put("rejected", files(registry.rejectedFiles()));
        root.put("stale", files(registry.staleFiles()));
        return JsonCanonical.write(root);
    }

    private static Map<String, Object> environment(Environment environment) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("minecraft", environment.minecraft());
        map.put("loader", environment.loader());
        map.put("loaderVersion", environment.loaderVersion());
        map.put("modVersions", new LinkedHashMap<>(environment.modVersions()));
        return map;
    }

    private static List<Object> contracts(ContractRegistry registry) {
        List<Object> list = new ArrayList<>();
        registry.contracts().values().stream()
                .sorted(Comparator.comparing(ContractRegistry.ResolvedContract::id))
                .forEach(contract -> {
                    Map<String, Object> map = new LinkedHashMap<>();
                    map.put("id", contract.id());
                    map.put("kind", contract.kind());
                    map.put("tier", lower(contract.tier()));
                    map.put("authoritative", contract.authoritative());
                    map.put("fields", fields(contract));
                    list.add(map);
                });
        return list;
    }

    private static List<Object> fields(ContractRegistry.ResolvedContract contract) {
        List<Object> list = new ArrayList<>();
        contract.fields().values().stream()
                .sorted(Comparator.comparing(ContractRegistry.MergedField::name))
                .forEach(field -> {
                    Map<String, Object> map = new LinkedHashMap<>();
                    map.put("name", field.name());
                    map.put("shape", field.shape().name().toLowerCase(Locale.ROOT));
                    map.put("required", field.required());
                    map.put("tier", lower(field.tier()));
                    map.put("disputed", field.disputed());
                    list.add(map);
                });
        return list;
    }

    private static List<Object> conflicts(ContractRegistry registry) {
        List<Object> list = new ArrayList<>();
        registry.conflicts().stream()
                .sorted(Comparator.comparing(ContractRegistry.Conflict::contractId)
                        .thenComparing(ContractRegistry.Conflict::field))
                .forEach(conflict -> {
                    Map<String, Object> map = new LinkedHashMap<>();
                    map.put("contractId", conflict.contractId());
                    map.put("field", conflict.field());
                    map.put("winner", conflict.winner().name());
                    map.put("loser", conflict.loser().name());
                    map.put("resolvedByTrust", conflict.resolvedByTrust());
                    list.add(map);
                });
        return list;
    }

    private static List<Object> files(List<ContractRegistry.Rejected> entries) {
        List<Object> list = new ArrayList<>();
        entries.stream()
                .sorted(Comparator.comparing(ContractRegistry.Rejected::file))
                .forEach(entry -> {
                    Map<String, Object> map = new LinkedHashMap<>();
                    map.put("file", entry.file());
                    map.put("reason", entry.reason());
                    list.add(map);
                });
        return list;
    }

    private static String lower(TrustTier tier) {
        return tier.name().toLowerCase(Locale.ROOT);
    }
}
