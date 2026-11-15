package com.uniyaml.core.contract;

import java.util.List;
import java.util.Map;

/** 探测出的契约：字段、形状、是否必填、探测备注，以及**实际被 codec 接受**的最小示例。 */
public record ProbedContract(String typeId, List<Field> fields, List<String> notes,
                             Map<String, Object> example) {

    public record Field(String name, JsonShape shape, boolean required) {
    }

    public static ProbedContract of(String typeId, List<Field> fields, List<String> notes) {
        return new ProbedContract(typeId, List.copyOf(fields), List.copyOf(notes), Map.of());
    }

    public static ProbedContract of(String typeId, List<Field> fields, List<String> notes,
                                    Map<String, Object> example) {
        return new ProbedContract(typeId, List.copyOf(fields), List.copyOf(notes),
                Map.copyOf(example));
    }

    public List<String> requiredNames() {
        return fields.stream().filter(Field::required).map(Field::name).toList();
    }

    public List<String> optionalNames() {
        return fields.stream().filter(field -> !field.required()).map(Field::name).toList();
    }
}
