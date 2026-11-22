package com.uniyaml.core.contract;

import java.util.List;

/** One contract: a recipe type observed in a datapack. */
public record ContractEntry(String id, String kind, String mod, List<ContractField> fields) {

    public ContractEntry {
        fields = List.copyOf(fields);
    }
}
