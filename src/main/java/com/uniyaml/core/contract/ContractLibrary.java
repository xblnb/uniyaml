package com.uniyaml.core.contract;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * 运行时加载的契约库：把 {@code config/uniyaml/contracts/*.json} 读进内存。
 *
 * <p>它让"自动生成的契约"真正参与校验：写 Create 配方时就能发现拼错的字段
 * 或漏掉的必填字段，而不是等游戏加载报错。</p>
 *
 * <p>只有 {@code kind: recipe_type} 的契约会被用于配方校验；其他种类先存着。</p>
 */
public final class ContractLibrary {

    public static final ContractLibrary INSTANCE = new ContractLibrary();

    public record Field(String name, JsonShape shape, boolean required, List<String> elementKeys) {

        public Field(String name, JsonShape shape, boolean required) {
            this(name, shape, required, List.of());
        }
    }

    public record Entry(String typeId, List<Field> fields, Map<String, Object> example,
                        boolean verified) {

        public Optional<Field> field(String name) {
            return fields.stream().filter(field -> field.name().equals(name)).findFirst();
        }

        public List<String> fieldNames() {
            return fields.stream().map(Field::name).toList();
        }
    }

    private volatile Map<String, Entry> byType = Map.of();
    private volatile int fileCount;
    private volatile boolean lenient;

    private ContractLibrary() {
    }

    public int fileCount() {
        return fileCount;
    }

    /** 初次加载、契约探针尚未运行时，暂不把“契约缺字段”当结论。 */
    public boolean isLenient() {
        return lenient;
    }

    public void setLenient(boolean lenient) {
        this.lenient = lenient;
    }

    public int typeCount() {
        return byType.size();
    }

    public Optional<Entry> get(String typeId) {
        return Optional.ofNullable(byType.get(typeId));
    }

    public Map<String, Entry> all() {
        return byType;
    }

    /** 读取目录下所有契约文件；目录不存在时清空。坏文件跳过并计数。 */
    public void load(Path dir) {
        Map<String, Entry> loaded = new TreeMap<>();
        int files = 0;
        int skipped = 0;

        if (dir != null && Files.isDirectory(dir)) {
            List<Path> paths;
            try (var stream = Files.list(dir)) {
                paths = stream.filter(path -> path.toString().endsWith(".json")).sorted().toList();
            } catch (Exception e) {
                paths = List.of();
            }
            for (Path path : paths) {
                try {
                    Object root = ContractValidator.read(Files.readString(path, StandardCharsets.UTF_8));
                    if (!(root instanceof Map<?, ?> map)) {
                        skipped++;
                        continue;
                    }
                    Object contracts = map.get("contracts");
                    if (!(contracts instanceof List<?> list)) {
                        skipped++;
                        continue;
                    }
                    for (Object item : list) {
                        if (item instanceof Map<?, ?> contract) {
                            readContract(contract).ifPresent(entry -> loaded.put(entry.typeId(), entry));
                        }
                    }
                    files++;
                } catch (Exception e) {
                    skipped++;
                }
            }
        }

        this.byType = Map.copyOf(loaded);
        this.fileCount = files;
        this.skippedFiles = skipped;
    }

    private int skippedFiles;

    public int skippedFiles() {
        return skippedFiles;
    }

    private static Optional<Entry> readContract(Map<?, ?> contract) {
        if (!(contract.get("id") instanceof String id) || !(contract.get("fields") instanceof List<?> fields)) {
            return Optional.empty();
        }
        String kind = contract.get("kind") instanceof String value ? value : "recipe_type";
        if (!kind.equals("recipe_type")) {
            return Optional.empty();
        }

        List<Field> parsed = new ArrayList<>();
        for (Object item : fields) {
            if (!(item instanceof Map<?, ?> field) || !(field.get("name") instanceof String name)) {
                continue;
            }
            boolean required = Boolean.TRUE.equals(field.get("required"));
            JsonShape shape = parseShape(field.get("shape"));
            parsed.add(new Field(name, shape, required, readStrings(field.get("x-element-keys"))));
        }
        Map<String, Object> example = new LinkedHashMap<>();
        if (contract.get("x-example") instanceof Map<?, ?> map) {
            map.forEach((key, value) -> example.put(String.valueOf(key), value));
        }
        boolean verified = Boolean.TRUE.equals(contract.get("x-verified"))
                || !example.isEmpty();
        return Optional.of(new Entry(id, List.copyOf(parsed), Map.copyOf(example), verified));
    }

    private static List<String> readStrings(Object value) {
        List<String> result = new ArrayList<>();
        if (value instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof String text) {
                    result.add(text);
                }
            }
        }
        return List.copyOf(result);
    }

    private static JsonShape parseShape(Object value) {
        if (value instanceof String text) {
            try {
                return JsonShape.valueOf(text.toUpperCase(java.util.Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return JsonShape.OBJECT;
            }
        }
        return JsonShape.OBJECT;
    }

    /** 供测试与调试：不再依赖磁盘，直接注入。 */
    public void restore(Map<String, Entry> entries) {
        this.byType = new LinkedHashMap<>(entries);
        this.fileCount = entries.size();
    }
}
