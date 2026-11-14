package com.uniyaml.core.contract;

/**
 * 契约文件里的一条字段。
 *
 * @param pinned 人工钉住的字段：低等级来源不能覆盖，也不能再新增同名字段
 */
public record ContractField(String name, JsonShape shape, boolean required, double confidence, boolean pinned) {

    public static ContractField of(String name, JsonShape shape, boolean required, double confidence) {
        return new ContractField(name, shape, required, confidence, false);
    }
}
