package com.uniyaml.core.contract;

/**
 * 运行环境：契约只有在与之一致的版本上才可信。
 *
 * @param loaderVersion 加载器版本；契约文件可以声明空串表示不限制
 */
public record Environment(String minecraft, String loader, String loaderVersion,
                          java.util.Map<String, String> modVersions) {

    public Environment {
        modVersions = java.util.Map.copyOf(modVersions);
    }
}
