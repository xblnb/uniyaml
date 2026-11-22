package com.uniyaml.core;

/** Validated `namespace:path` resource ids. */
public final class ResourceId {

    /**
     * Shared id pattern: {@code namespace:path}.
     *
     * <p>Three rules on top of {@code ^[a-z0-9_.-]+:[a-z0-9_./-]+$}:
     * the namespace is not {@code .} or {@code ..}; the path has no {@code ..};
     * every path segment is non-empty (no trailing or doubled slash).</p>
     */
    public static final java.util.regex.Pattern PATTERN = java.util.regex.Pattern.compile(
            "(?!\\.{1,2}:)^[a-z0-9_.-]+:(?!.*\\.\\.)[a-z0-9_.-]+(?:/[a-z0-9_.-]+)*$");

    private ResourceId() {
    }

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
