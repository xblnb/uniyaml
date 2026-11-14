package com.uniyaml.core.contract;

import java.util.List;

/** 探测出来的契约：字段、形状、是否必填，以及探测过程中的备注。 */
public record ProbedContract(String typeId, List<Field> fields, List<String> notes) {

    public record Field(String name, JsonShape shape, boolean required) {
    }

    public static ProbedContract of(String typeId, List<Field> fields, List<String> notes) {
        return new ProbedContract(typeId, List.copyOf(fields), List.copyOf(notes));
    }

    public List<String> requiredNames() {
        return fields.stream().filter(Field::required).map(Field::name).toList();
    }

    public List<String> optionalNames() {
        return fields.stream().filter(field -> !field.required()).map(Field::name).toList();
    }
}
