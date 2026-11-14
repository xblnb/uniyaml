package com.uniyaml.core;

/** 诊断级别。低置信度的契约信息只会产生 WARNING，不拦人。 */
public enum Severity {
    ERROR("error"),
    WARNING("warning"),
    INFO("info");

    private final String label;

    Severity(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
