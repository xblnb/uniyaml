package com.uniyaml.core.recipe;

import java.util.List;

/**
 * 当前生效的移除过滤条件（全局）。
 *
 * <p>放在这里而不是打包进数据包：原版没有"删除配方"的数据包机制，
 * 移除只能在 {@code RecipeManager} 加载完之后做。过滤条件本身是脚本产物，
 * 所以重载脚本时整体替换。</p>
 */
public final class RecipeFilters {

    public static final RecipeFilters INSTANCE = new RecipeFilters();

    private volatile List<RecipeFilter> filters = List.of();

    private RecipeFilters() {
    }

    public List<RecipeFilter> get() {
        return filters;
    }

    public void set(List<RecipeFilter> filters) {
        this.filters = List.copyOf(filters);
    }

    public boolean isEmpty() {
        return filters.isEmpty();
    }

    /** 过滤条件的稳定签名，参与内容哈希。 */
    public String signature() {
        StringBuilder text = new StringBuilder();
        for (RecipeFilter filter : filters) {
            text.append(filter.signature()).append(';');
        }
        return text.toString();
    }
}
