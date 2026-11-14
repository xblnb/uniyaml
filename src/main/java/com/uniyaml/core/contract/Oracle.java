package com.uniyaml.core.contract;

/**
 * 规范判定器：把一份 JSON 交给真实解析器（Minecraft 的 codec），只问"接受还是拒绝、为什么"。
 *
 * <p>这是整个契约体系的权威来源。离线分析只能给候选，对不对由它说了算。</p>
 */
public interface Oracle {

    /** 用给定文档探测某个类型。 */
    Result probe(String typeId, java.util.Map<String, Object> document);

    record Result(boolean accepted, String error) {

        public static Result ok() {
            return new Result(true, null);
        }

        public static Result fail(String error) {
            return new Result(false, error == null ? "" : error);
        }
    }
}
