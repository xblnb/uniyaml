package com.uniyaml.probe;

import java.util.Map;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.uniyaml.core.JsonWriter;
import com.uniyaml.core.contract.Oracle;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.crafting.Recipe;

/**
 * 用 Minecraft 真实的配方 codec 当判定器。
 *
 * <p>这是契约体系里唯一的"权威"：它接受就是合规，拒绝就把错误文本交回给探测算法。
 * 具体能不能解析出结构化信息，取决于 DFU 的报错措辞——所以 {@code /uniyaml probe}
 * 会把原始错误一并打出来，方便校对 {@link com.uniyaml.core.contract.OracleMessage} 的匹配规则。</p>
 */
public final class RecipeCodecOracle implements Oracle {

    private final RegistryAccess registries;

    public RecipeCodecOracle(RegistryAccess registries) {
        this.registries = registries;
    }

    @Override
    public Result probe(String typeId, Map<String, Object> document) {
        try {
            JsonElement json = JsonParser.parseString(JsonWriter.write(document));
            RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, registries);

            var result = Recipe.CONDITIONAL_CODEC.parse(ops, json);
            if (result.result().isPresent()) {
                return Result.ok();
            }
            return Result.fail(result.error().map(Object::toString).orElse("未知解析错误"));
        } catch (Exception e) {
            return Result.fail(e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }
}
