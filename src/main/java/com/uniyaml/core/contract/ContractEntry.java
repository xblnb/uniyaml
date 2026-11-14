package com.uniyaml.core.contract;

import java.util.List;

/**
 * 契约文件中的一个条目（一个配方类型、一个事件、一段数据结构）。
 *
 * @param mod 该契约属于哪个 mod；空串表示原版或与 mod 无关
 */
public record ContractEntry(String id, String kind, String mod, List<ContractField> fields) {

    public ContractEntry {
        fields = List.copyOf(fields);
    }
}
