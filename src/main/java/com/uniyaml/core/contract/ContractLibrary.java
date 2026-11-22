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

/** All loaded contracts, with trust tiers. */
public final class ContractLibrary {

    public static final ContractLibrary INSTANCE = new ContractLibrary();

    public record Field(String name, JsonShape shape, boolean required, List<String> elementKeys) {

        public Field(String name, JsonShape shape, boolean required) {
            this(name, shape, required, List.of());
        }
    }

    public record Entry(String typeId, List<Field> fields, Map<String, Object> example,
                        boolean verified, List<String> notes, List<String> observedFields,
                        String tier) {

        public Optional<Field> field(String name) {
            return fields.stream().filter(field -> field.name().equals(name)).findFirst();
        }

        public List<String> fieldNames() {
            return fields.stream().map(Field::name).toList();
        }

        /**
         * Whether a contract may report errors or warnings.
         *
         * <p>{@code auto} comes from probing: only when the codec verified it ({@code x-verified}) and
         * there are no {@code x-notes} is the field set authoritative; a contract the probe gave up on
         * (e.g. Create {@code create:pressing}) only feeds completion.</p>
         *
         * <p>Hand-written contracts ({@code local} / {@code official} / {@code community}) do not
         * depend on probing.</p>
         */
        public boolean reliable() {
            return !"auto".equals(tier) || (verified && notes.isEmpty());
        }

        public List<String> uncoveredFields() {
            return observedFields.stream()
                    .filter(name -> !name.equals("type"))
                    .filter(name -> !name.startsWith("neoforge:"))
                    .filter(name -> field(name).isEmpty())
                    .toList();
        }

        public String coverage() {
            StringBuilder text = new StringBuilder(com.uniyaml.core.Docs.fmt("契约 ", "Contract ")).append(fields.size()).append(com.uniyaml.core.Docs.fmt(" 字段", " field(s)"));
            if (!observedFields.isEmpty()) {
                text.append(com.uniyaml.core.Docs.fmt("（真实样本观察 ", " (observed in real samples: ")).append(observedFields.size()).append(com.uniyaml.core.Docs.fmt(" 字段）", " field(s))"));
            }
            if (!notes.isEmpty()) {
                text.append(" · 未验证");
            }
            return text.toString();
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
                    String tier = map.get("tier") instanceof String value ? value : "auto";
                    for (Object item : list) {
                        if (item instanceof Map<?, ?> contract) {
                            readContract(contract, tier).ifPresent(entry -> loaded.put(entry.typeId(), entry));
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

    private static Optional<Entry> readContract(Map<?, ?> contract, String tier) {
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
        return Optional.of(new Entry(id, List.copyOf(parsed), Map.copyOf(example), verified,
                readStrings(contract.get("x-notes")),
                readStrings(contract.get("x-observed-fields")),
                tier));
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

    public void restore(Map<String, Entry> entries) {
        this.byType = new LinkedHashMap<>(entries);
        this.fileCount = entries.size();
    }
}
