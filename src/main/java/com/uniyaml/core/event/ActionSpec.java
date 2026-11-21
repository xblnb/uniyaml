package com.uniyaml.core.event;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.uniyaml.core.FieldSpec;

/**
 * 一个可执行动作。
 *
 * <p>字段校验复用 {@link FieldSpec}，和指令注册表是同一套类型系统，
 * 所以错误信息、Schema、文档的措辞能保持一致。</p>
 */
public record ActionSpec(String id, String doc, Map<String, FieldSpec> fields) {

    public static ActionSpec of(String id, String doc, FieldSpec... fields) {
        Map<String, FieldSpec> map = new LinkedHashMap<>();
        for (FieldSpec field : fields) {
            map.put(field.name(), field);
        }
        // 保序：错误信息里的"可用字段"顺序必须稳定
        return new ActionSpec(id, com.uniyaml.core.Docs.tr(doc), java.util.Collections.unmodifiableMap(map));
    }

    public List<String> fieldNames() {
        return List.copyOf(fields.keySet());
    }
}
