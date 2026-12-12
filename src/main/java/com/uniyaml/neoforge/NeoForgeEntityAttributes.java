package com.uniyaml.neoforge;

import java.util.List;

import com.uniyaml.UniYamlCommon;
import com.uniyaml.core.content.EntityAttributeCollector;
import com.uniyaml.core.content.EntityAttributePatch;
import com.uniyaml.platform.EntityAttributeBootstrap;
import com.uniyaml.platform.Platforms;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;

/**
 * Applies {@code entity_attributes:} through NeoForge's modification event; its {@code add}
 * overwrites existing default values, so this can lower or raise them.
 */
public final class NeoForgeEntityAttributes {

    private NeoForgeEntityAttributes() {
    }

    @SuppressWarnings("unchecked")
    public static void apply(EntityAttributeModificationEvent event) {
        List<EntityAttributePatch> patches = EntityAttributeBootstrap.load(
                Platforms.get().configDir().resolve("uniyaml/scripts"));
        int applied = 0;
        for (EntityAttributePatch patch : patches) {
            ResourceLocation id = ResourceLocation.tryParse(patch.id());
            if (id == null || !BuiltInRegistries.ENTITY_TYPE.containsKey(id)) {
                UniYamlCommon.LOGGER.warn("UniYAML: entity_attributes 找不到实体 {}", patch.id());
                continue;
            }
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(id);
            for (var entry : patch.attributes().entrySet()) {
                ResourceLocation attrId = ResourceLocation.tryParse(
                        EntityAttributeCollector.attributeId(entry.getKey()));
                var holder = attrId == null
                        ? null
                        : BuiltInRegistries.ATTRIBUTE.getHolder(attrId).orElse(null);
                if (holder == null) {
                    UniYamlCommon.LOGGER.warn("UniYAML: entity_attributes 找不到属性 {}",
                            entry.getKey());
                    continue;
                }
                event.add((EntityType<? extends LivingEntity>) type, holder, entry.getValue());
                applied++;
            }
        }
        if (applied > 0) {
            UniYamlCommon.LOGGER.info("UniYAML: 应用 {} 条实体属性", applied);
        }
    }
}
