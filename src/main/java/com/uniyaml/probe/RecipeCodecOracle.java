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

/** Asks the game codecs whether a contract holds. */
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
