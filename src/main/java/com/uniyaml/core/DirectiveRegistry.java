package com.uniyaml.core;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** All top-level directives. */
public final class DirectiveRegistry {

    private final Map<String, Directive> directives = new LinkedHashMap<>();

    public static DirectiveRegistry builtin() {
        DirectiveRegistry registry = new DirectiveRegistry();

        registry.register(Directive.scalar("log", ValueKind.STRING_OR_STRING_LIST,
                "把一条或一组消息写进日志，用来确认脚本路径与热重载是否生效。",
                """
                        log:
                          - "UniYAML 已加载"
                        """));

        registry.register(Directive.mapping("debug", List.of(
                FieldSpec.required("name", ValueKind.STRING, "标记名，会出现在日志里"),
                FieldSpec.optionalEnum("level", List.of("info", "warn", "error"), "日志级别，默认 info")
        ), "按级别输出一条带标记的日志，用于排查脚本是否被执行。",
                """
                        debug:
                          name: "启动检查"
                          level: warn
                        """));

        registry.register(Directive.scalar("recipes", ValueKind.RECIPES,
                "声明配方。键是配方 id（namespace:path），值是配方体：type + 该类型的字段。",
                """
                        recipes:
                          uniyaml:ruby_block:
                            type: minecraft:crafting_shaped
                            pattern: ["RRR", "RRR", "RRR"]
                            key: {R: uniyaml:ruby}
                            result: {item: uniyaml:ruby_block}
                        """));

        registry.register(Directive.scalar("recipe_remove", ValueKind.RECIPE_FILTERS,
                "移除已有配方（原版或其他 mod 的）。每条条件内字段是「与」，条件之间是「或」。",
                """
                        recipe_remove:
                          - id: minecraft:torch
                          - output: minecraft:chest
                            type: minecraft:crafting_shaped
                          - input: minecraft:stick
                          - mod: create
                        """));

        registry.register(Directive.scalar("tags", ValueKind.TAGS,
                "编辑标签（item/block/...）：只支持 add 与 replace；删除单个条目数据包做不到。",
                """
                        tags:
                          item:
                            c:ingots:
                              add: [minecraft:iron_ingot]
                            c:gems:
                              replace: true
                              add: ["#c:ingots"]
                        """));

        registry.register(Directive.scalar("recipes_patch", ValueKind.PATCHES,
                "批量改写已有配方：按筛选器匹配，替换输入或产物（数据面实现，不执行代码）。",
                """
                        recipes_patch:
                          - match: {mod: create, type: create:crushing}
                            replace_input: {from: minecraft:iron_ore, to: minecraft:copper_ore}
                            replace_output: {from: create:crushed_raw_iron, to: create:crushed_raw_copper}
                        """));

        registry.register(Directive.scalar("generate", ValueKind.GENERATE,
                "按数据源批量生成指令：只做 ${变量} / ${变量.path} / ${变量.namespace} 替换，不支持表达式。",
                """
                        generate:
                          - for_each:
                              items: [minecraft:iron_ingot, minecraft:gold_ingot]
                            as: metal
                            recipes:
                              "uniyaml:smelt_${metal.path}":
                                type: minecraft:smelting
                                ingredient: {item: "${metal}"}
                                result: {id: "minecraft:iron_ingot"}
                                experience: 0.1
                                cookingtime: 100
                        """));

        registry.register(Directive.scalar("assert", ValueKind.ASSERT,
                "声明式健康检查：固定谓词 + 参数，不是表达式语言。",
                """
                        assert:
                          - no_recipe_outputs: [minecraft:torch]
                          - every_item_has_lang: [zh_cn, en_us]
                          - no_cycle_outside: [[create:gearbox, create:vertical_gearbox]]
                          - all_references_exist: true
                        """));

        registry.register(Directive.mapping("topology", List.of(
                FieldSpec.optional("disabled", ValueKind.BOOL, "整体关闭拓扑分析"),
                FieldSpec.optional("allowed_orphans", ValueKind.LIST, "允许失去唯一来源的物品 id"),
                FieldSpec.optional("allowed_cycles", ValueKind.LIST, "允许的循环（物品 id 列表的列表）")
        ), "拓扑分析的例外：设计上合理的循环、可接受的孤儿产物。",
                """
                        topology:
                          allowed_orphans: [minecraft:torch]
                          allowed_cycles:
                            - [create:gearbox, create:vertical_gearbox]
                        """));

        registry.register(Directive.scalar("items", ValueKind.ITEMS,
                "声明物品：生成物品模型、语言文件、物品标签。键是物品 id。",
                """
                        items:
                          uniyaml:ruby:
                            texture: uniyaml:item/ruby
                            stack: 64
                            rarity: rare
                            lang: { en_us: Ruby, zh_cn: 红宝石 }
                            tags: [uniyaml:gems]
                        """));

        registry.register(Directive.scalar("blocks", ValueKind.BLOCKS,
                "声明方块：生成 blockstate、方块模型、物品模型、语言文件、方块/物品标签。键是方块 id。",
                """
                        blocks:
                          uniyaml:ruby_block:
                            texture: uniyaml:block/ruby_block
                            lang: { en_us: Ruby Block, zh_cn: 红宝石块 }
                            tags: [uniyaml:ruby_blocks]
                            item_tags: [uniyaml:gems]
                        """));

        registry.register(Directive.scalar("on", ValueKind.EVENT,
                "订阅一个事件：event 是事件名，when 是条件表达式列表，do 是动作列表。",
                """
                        on:
                          event: player.logged_in
                          when:
                            - "player.health < 10"
                          do:
                            - message: "&c血量告急"
                            - give: {item: minecraft:bread, count: 3}
                        """));

        registry.register(Directive.scalar("datapack", ValueKind.DATAPACK,
                "直接写数据包/资源包 JSON。键是 data/ 或 assets/ 下的路径，值是任意 JSON（可用 YAML 锚点与合并键）。",
                """
                        datapack:
                          data/uniyaml/loot_table/blocks/ruby_ore.json:
                            type: minecraft:block
                            pools:
                              - rolls: 1
                                entries:
                                  - type: minecraft:item
                                    name: uniyaml:ruby
                        """));

        registry.register(Directive.scalar("advancement", ValueKind.ADVANCEMENT,
                "声明进度/成就：title/icon/criteria 简写，编译成原版 advancement JSON。",
                """
                        advancement:
                          uniyaml:root:
                            title: 红宝石
                            description: 获得一颗红宝石
                            icon: uniyaml:ruby
                            frame: task
                            criteria:
                              has_ruby:
                                trigger: minecraft:inventory_changed
                                conditions: {items: [{items: "uniyaml:ruby"}]}
                            rewards: {experience: 10}
                        """));

        registry.register(Directive.scalar("loot", ValueKind.LOOT,
                "声明战利品表：drops 简写描述掉落，或 table 完整表原样写入。不带 `/` 的 id 视为方块掉落。",
                """
                        loot:
                          uniyaml:ruby_ore:
                            drops:
                              - item: uniyaml:ruby
                                count: 1..3
                                fortune: true
                              - item: uniyaml:ruby_ore
                                silk_touch_only: true
                        """));

        registry.register(Directive.scalar("worldgen", ValueKind.WORLDGEN,
                "声明世界生成（目前支持矿石）：一次生成 configured_feature、placed_feature、biome_modifier。改完需重启。",
                """
                        worldgen:
                          uniyaml:ruby_ore:
                            ore:
                              block: uniyaml:ruby_ore
                              size: 9
                              count: 4
                              height: {min: -16, max: 48}
                              targets: [stone_ore_replaceables, deepslate_ore_replaceables]
                              biomes: "#minecraft:is_overworld"
                        """));

        registry.register(Directive.scalar("structures", ValueKind.STRUCTURES,
                com.uniyaml.core.Docs.fmt(
                        "声明多方块结构：controller 是检测用的控制方块，layers 每层一个字符串（层内每行是 z 方向一行，"
                                + "每个字符是 x 方向一格，空格表示必须是空气），palette 把字符映射到方块、#标签、air 或 any。"
                                + "anchor 是控制方块在图案里的位置（默认底部中央）。",
                        "Declare a multiblock: controller is the block that detects the pattern, layers holds one "
                                + "string per layer (each line is a z row, each character an x cell, a space means air), "
                                + "palette maps characters to block ids, #tags, air or any. anchor is the controller's "
                                + "position inside the pattern (bottom centre by default)."),
                """
                        structures:
                          uniyaml:blast_stack:
                            controller: uniyaml:stack_core
                            layers:
                              - |
                                CCC
                                CCC
                                CCC
                              - |
                                C C
                                C C
                                C C
                            palette:
                              C: uniyaml:fire_brick
                            anchor: [1, 0, 1]
                            mirror: true
                            rotate: true
                        """));

        registry.register(Directive.scalar("structures_patch", ValueKind.STRUCTURE_PATCHES,
                com.uniyaml.core.Docs.fmt(
                        "修补已定义的结构（自己的或数据包里声明过的）：按 id 命中，palette 合并，layers/controller/anchor/"
                                + "mirror/rotate 覆盖。",
                        "Patch an existing structure (yours or one declared by a pack): matched by id, palette is "
                                + "merged, layers/controller/anchor/mirror/rotate are overridden."),
                """
                        structures_patch:
                          - id: uniyaml:blast_stack
                            palette: {C: uniyaml:steel_casing}
                            rotate: false
                        """));

        registry.register(Directive.scalar("structures_remove", ValueKind.STRING_OR_STRING_LIST,
                com.uniyaml.core.Docs.fmt(
                        "删除结构定义：命中后该结构不再检测、也不能被打补丁。",
                        "Remove a structure definition: it is no longer detected and can no longer be patched."),
                """
                        structures_remove:
                          - uniyaml:blast_stack
                        """));

        registry.register(Directive.scalar("items_patch", ValueKind.ITEM_PATCHES,
                com.uniyaml.core.Docs.fmt(
                        "修改已存在的物品（原版或任何 mod）：键是物品 id 或 #标签，值是要覆盖的数据组件"
                                + "（max_stack_size / max_damage / rarity / fire_resistant / glint / food）。"
                                + "后写的覆盖先写的；只在 NeoForge 上生效。",
                        "Modify an existing item (vanilla or any mod): keys are item ids or #tags, values are data "
                                + "components to override (max_stack_size / max_damage / rarity / fire_resistant / glint / "
                                + "food). Later entries win; only applied on NeoForge."),
                """
                        items_patch:
                          minecraft:iron_sword:
                            max_damage: 800
                            rarity: rare
                          "#c:tools/swords":
                            max_stack_size: 1
                        """));
        registry.register(Directive.scalar("blocks_patch", ValueKind.BLOCK_PATCHES,
                com.uniyaml.core.Docs.fmt(
                        "修改已存在的方块（原版或任何 mod）：键是方块 id，值是要覆盖的属性（hardness / light / sound）。"
                                + "通过读取时拦截生效，不需要重新注册；目前只在 Fabric 上生效。",
                        "Modify an existing block (vanilla or any mod): keys are block ids, values are the "
                                + "properties to override (hardness / light / sound). Applied at read time, so "
                                + "the block is not re-registered; currently Fabric only."),
                "blocks_patch:\n  minecraft:stone:\n    hardness: 1.5\n    light: 3"));
        registry.register(Directive.scalar("entity_attributes", ValueKind.ENTITY_ATTRIBUTES,
                com.uniyaml.core.Docs.fmt(
                        "修改已存在实体的默认属性（原版或任何 mod）：键是实体 id，值是属性（max_health / movement_speed / attack_damage / ...）。"
                                + "在 NeoForge/Forge 上生效，Fabric 会警告并忽略。",
                        "Modify the default attributes of an existing entity type (vanilla or any mod): keys are "
                                + "entity ids, values are attributes (max_health / movement_speed / attack_damage / ...). "
                                + "Applies on NeoForge/Forge; Fabric warns and ignores it."),
                "entity_attributes:\n  minecraft:zombie:\n    max_health: 40\n    movement_speed: 0.3"));

        return registry;
    }

    public void register(Directive directive) {
        directives.put(directive.id(), directive);
    }

    public Optional<Directive> get(String id) {
        return Optional.ofNullable(directives.get(id));
    }

    public Collection<Directive> all() {
        return List.copyOf(directives.values());
    }

    public Set<String> ids() {
        return java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(directives.keySet()));
    }

    public int size() {
        return directives.size();
    }
}
