package com.uniyaml.core.content;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.Docs;
import com.uniyaml.core.YamlEntry;
import com.uniyaml.core.YamlMap;
import com.uniyaml.core.YamlNode;
import com.uniyaml.core.YamlScalar;

/**
 * Parses {@code blocks_patch:}, the code-level counterpart of KubeJS'
 * {@code BlockEvents.modification}: hardness, light emission and sound type.
 *
 * <p>Unlike {@code items_patch} these values are read through getters, so the patch is applied by
 * the mixins in the loader source sets rather than through a registry event.
 */
public final class BlockPatchCollector {

    private static final Pattern ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    public static final Set<String> FIELDS = Set.of("hardness", "light", "sound");

    /** Sound names accepted by {@code sound:}, also used by LSP completion. */
    public static final List<String> SOUND_NAMES = List.of(
            "stone", "wood", "gravel", "grass", "sand", "glass", "wool", "metal", "anvil",
            "ladder", "slime_block", "honey_block", "wet_grass", "powder_snow", "snow",
            "cherry", "crop", "hard_crop", "vine", "nether_wart", "lantern", "sculk_sensor",
            "calcite", "amethyst", "amethyst_cluster", "azalea", "azalea_leaves", "big_dripleaf",
            "candle", "copper", "copper_grate", "decorated_pot", "deepslate",
            "deepslate_bricks", "froglight", "frogspawn", "fungus", "hanging_roots",
            "heavy_core", "moss", "mud", "mud_bricks", "nether_bricks", "nether_ore", "nylium",
            "pointed_dripstone", "polished_tuff", "roots", "sandstone", "sculk",
            "sculk_catalyst", "sculk_shrieker", "sculk_vein", "shroomlight", "soul_sand",
            "soul_soil", "spore_blossom", "stem", "suspicious_gravel", "suspicious_sand",
            "trial_spawner", "tuft", "tuff", "tuff_bricks", "vault", "weeping_vines",
            "basalt", "bone_block", "cave_vines", "coral_block", "dripstone_block",
            "gilded_blackstone", "moss_carpet", "muddy_mangrove_roots", "nether_sprouts",
            "wart_block");

    private BlockPatchCollector() {
    }

    public static List<BlockPatch> collect(YamlMap node, List<Diagnostic> diagnostics) {
        List<BlockPatch> patches = new ArrayList<>();
        for (YamlEntry entry : node.entries()) {
            String key = entry.key();
            if (!ID.matcher(key).matches()) {
                diagnostics.add(Diagnostic.error("UY170", entry.keySpan(),
                        Docs.fmt("`blocks_patch` 的键不是合法的方块 id：", "`blocks_patch` key is not a block id: ")
                                + key));
                continue;
            }
            if (!(entry.value() instanceof YamlMap body)) {
                diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                        Docs.fmt("方块补丁 `", "Block patch `") + key
                                + Docs.fmt("` 期望映射（hardness / light / sound）",
                                "` expects a mapping (hardness / light / sound)")));
                continue;
            }
            BlockPatch patch = parse(key, body, diagnostics);
            if (patch == null) {
                continue;
            }
            if (patch.isEmpty()) {
                diagnostics.add(Diagnostic.warning("UY171", body.span(),
                        Docs.fmt("方块补丁 `", "Block patch `") + key
                                + Docs.fmt("` 没有任何字段，什么也不会改变", "` sets nothing, so nothing changes")));
                continue;
            }
            patches.add(patch);
        }
        return patches;
    }

    private static BlockPatch parse(String id, YamlMap body, List<Diagnostic> diagnostics) {
        Float hardness = null;
        Integer light = null;
        String sound = null;
        for (YamlEntry field : body.entries()) {
            String name = field.key();
            if (!FIELDS.contains(name)) {
                diagnostics.add(Diagnostic.error("UY172", field.keySpan(),
                                Docs.fmt("方块补丁 `", "Block patch `") + id
                                        + Docs.fmt("` 不认识字段 `", "` does not know field `") + name + "`")
                        .withHint(Docs.fmt("可用字段：hardness, light, sound",
                                "Available: hardness, light, sound")));
                continue;
            }
            if (field.value() instanceof YamlScalar scalar && scalar.value() instanceof Number number) {
                switch (name) {
                    case "hardness" -> hardness = number.floatValue();
                    case "light" -> {
                        int value = number.intValue();
                        if (value < 0 || value > 15) {
                            diagnostics.add(Diagnostic.error("UY172", field.value().span(),
                                    Docs.fmt("light 必须在 0..15 之间", "light must be 0..15")));
                        } else {
                            light = value;
                        }
                    }
                    default -> {
                    }
                }
            } else if (field.value() instanceof YamlScalar scalar2
                    && scalar2.value() instanceof String text && name.equals("sound")) {
                sound = text;
            }
        }
        return new BlockPatch(id, hardness, light, sound, body.span());
    }
}
