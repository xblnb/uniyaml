package com.uniyaml.core.content;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.Docs;
import com.uniyaml.core.YamlEntry;
import com.uniyaml.core.YamlMap;
import com.uniyaml.core.YamlScalar;

/**
 * Parses {@code entity_attributes:}: changes the default attribute values of an existing entity
 * type (max health, movement speed, attack damage, ...). Applied through the loader's
 * {@code EntityAttributeModificationEvent}, whose {@code add} overwrites existing values.
 */
public final class EntityAttributeCollector {

    private static final Pattern ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    private static final List<String> SHORT_NAMES = List.of(
            "max_health", "follow_range", "knockback_resistance", "movement_speed",
            "attack_damage", "attack_speed", "armor", "armor_toughness", "attack_knockback",
            "luck", "flying_speed", "jump_strength", "scale", "step_height", "gravity",
            "safe_fall_distance", "fall_damage_multiplier", "burning_time",
            "explosion_knockback_resistance", "movement_efficiency", "oxygen_bonus",
            "water_movement_efficiency", "block_interaction_range", "entity_interaction_range",
            "sneaking_speed", "submerged_mining_speed", "sweeping_damage_ratio", "tempt_range");

    private EntityAttributeCollector() {
    }

    public static List<EntityAttributePatch> collect(YamlMap node, List<Diagnostic> diagnostics) {
        List<EntityAttributePatch> patches = new ArrayList<>();
        for (YamlEntry entry : node.entries()) {
            String key = entry.key();
            if (!ID.matcher(key).matches()) {
                diagnostics.add(Diagnostic.error("UY174", entry.keySpan(),
                        Docs.fmt("`entity_attributes` 的键不是合法的实体 id：",
                                "`entity_attributes` key is not an entity id: ") + key));
                continue;
            }
            if (!(entry.value() instanceof YamlMap body)) {
                diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                        Docs.fmt("实体属性 `", "Entity attributes `") + key
                                + Docs.fmt("` 期望映射（max_health / movement_speed / ...）",
                                "` expects a mapping (max_health / movement_speed / ...)")));
                continue;
            }
            Map<String, Double> values = new LinkedHashMap<>();
            for (YamlEntry field : body.entries()) {
                String name = field.key();
                if (name.contains(":") ? !ID.matcher(name).matches() : !SHORT_NAMES.contains(name)) {
                    diagnostics.add(Diagnostic.error("UY175", field.keySpan(),
                                    Docs.fmt("未知属性 `", "Unknown attribute `") + name + "`")
                            .withHint(Docs.fmt("可用简写：", "Short names: ")
                                    + String.join(", ", SHORT_NAMES)));
                    continue;
                }
                if (field.value() instanceof YamlScalar scalar
                        && scalar.value() instanceof Number number) {
                    values.put(name, number.doubleValue());
                }
            }
            if (values.isEmpty()) {
                diagnostics.add(Diagnostic.warning("UY176", body.span(),
                        Docs.fmt("实体属性 `", "Entity attributes `") + key
                                + Docs.fmt("` 没有有效字段", "` has no valid fields")));
                continue;
            }
            patches.add(new EntityAttributePatch(key, values, body.span()));
        }
        return patches;
    }

    /** {@code max_health} -> {@code minecraft:generic.max_health}; full ids pass through. */
    public static String attributeId(String name) {
        return name.contains(":") ? name : "minecraft:generic." + name;
    }
}
