package com.uniyaml.core;

/**
 * 资源 id 的合法性：{@code namespace:path}，每一段都必须是"干净"的目录名。
 *
 * <p>为什么单独收口：id 会直接拼进数据包路径（{@code data/<ns>/recipe/<path>.json}），
 * 而旧的正则 {@code [a-z0-9_./-]+} 允许 {@code ..}——于是
 * {@code uniyaml:../../../../evil} 能把文件写到目标目录之外（{@code --emit} 实测）。
 * 这里拒绝空段、{@code .}、{@code ..} 与大写之外的怪字符，所有指令共用。</p>
 */
public final class ResourceId {

    /**
     * 所有指令共用的 id 正则：{@code namespace:path}。
     *
     * <p>比 {@code ^[a-z0-9_.-]+:[a-z0-9_./-]+$} 多了三条约束：
     * 命名空间不能是 {@code .} / {@code ..}；路径里不能出现 {@code ..}；
     * 路径的每一段非空（没有末尾斜杠、没有连续斜杠）。</p>
     */
    public static final java.util.regex.Pattern PATTERN = java.util.regex.Pattern.compile(
            "(?!\\.{1,2}:)^[a-z0-9_.-]+:(?!.*\\.\\.)[a-z0-9_.-]+(?:/[a-z0-9_.-]+)*$");

    private ResourceId() {
    }

    /** 单段（命名空间或路径的每一节）：小写字母、数字、下划线、点、短横线。 */
    private static boolean cleanSegment(String segment) {
        if (segment.isEmpty() || segment.equals(".") || segment.equals("..")) {
            return false;
        }
        for (int i = 0; i < segment.length(); i++) {
            char c = segment.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '_' || c == '.' || c == '-';
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    /** {@code namespace:path} 形式的 id。 */
    public static boolean isValid(String id) {
        if (id == null) {
            return false;
        }
        int colon = id.indexOf(':');
        if (colon <= 0 || colon == id.length() - 1) {
            return false;
        }
        return isValidNamespace(id.substring(0, colon)) && isValidPath(id.substring(colon + 1));
    }

    public static boolean isValidNamespace(String namespace) {
        return namespace != null && cleanSegment(namespace);
    }

    /** 路径可以带 {@code /}，但每段都要干净（因此没有 {@code ..}）。 */
    public static boolean isValidPath(String path) {
        if (path == null || path.isEmpty()) {
            return false;
        }
        for (String segment : path.split("/", -1)) {
            if (!cleanSegment(segment)) {
                return false;
            }
        }
        return true;
    }

    /** 给报错用的原因；合法时返回空串。 */
    public static String problem(String id) {
        if (id == null || id.isEmpty()) {
            return "id 不能为空";
        }
        int colon = id.indexOf(':');
        if (colon <= 0 || colon == id.length() - 1) {
            return "格式必须是 namespace:path";
        }
        if (!isValidNamespace(id.substring(0, colon))) {
            return "命名空间不合法: " + id.substring(0, colon);
        }
        String path = id.substring(colon + 1);
        if (path.contains("..")) {
            return "路径里不能有 `..`（会写到数据包目录之外）";
        }
        if (!isValidPath(path)) {
            return "路径不合法: " + path;
        }
        return "";
    }
}
