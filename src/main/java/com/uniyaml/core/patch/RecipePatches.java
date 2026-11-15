package com.uniyaml.core.patch;

import java.util.List;

/** 当前生效的配方补丁（脚本里的 {@code recipes_patch:}）。 */
public final class RecipePatches {

    public static final RecipePatches INSTANCE = new RecipePatches();

    private volatile List<RecipePatch> patches = List.of();

    private RecipePatches() {
    }

    public List<RecipePatch> get() {
        return patches;
    }

    public void set(List<RecipePatch> patches) {
        this.patches = List.copyOf(patches);
    }

    public boolean isEmpty() {
        return patches.isEmpty();
    }

    public String signature() {
        StringBuilder text = new StringBuilder();
        for (RecipePatch patch : patches) {
            text.append(patch.describe()).append(';');
        }
        return text.toString();
    }
}
