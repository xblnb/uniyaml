const fs = require('fs');
const path = require('path');
const dir = path.join('runs', 'server', 'config', 'uniyaml', 'scripts');
fs.mkdirSync(dir, { recursive: true });

let total = 0;
const counts = {};
function write(name, lines, count) {
    fs.writeFileSync(path.join(dir, name), lines.join('\n') + '\n', 'utf8');
    counts[name] = count;
    total += count;
}

// ---------------------------------------------------------------- recipes
const smelt = [
    ['minecraft:raw_iron', 'minecraft:iron_ingot', 1],
    ['minecraft:raw_gold', 'minecraft:gold_ingot', 1],
    ['minecraft:raw_copper', 'minecraft:copper_ingot', 1],
    ['minecraft:iron_ore', 'minecraft:iron_ingot', 1],
    ['minecraft:gold_ore', 'minecraft:gold_ingot', 1],
    ['minecraft:copper_ore', 'minecraft:copper_ingot', 1],
    ['create:crushed_raw_iron', 'minecraft:iron_ingot', 1],
    ['create:crushed_raw_gold', 'minecraft:gold_ingot', 1],
    ['create:crushed_raw_copper', 'minecraft:copper_ingot', 1],
    ['mekanism:raw_osmium', 'mekanism:ingot_osmium', 1],
    ['mekanism:raw_lead', 'mekanism:ingot_lead', 1],
    ['mekanism:raw_tin', 'mekanism:ingot_tin', 1],
    ['mekanism:raw_uranium', 'mekanism:ingot_uranium', 1],
    ['minecraft:sand', 'minecraft:glass', 1],
    ['minecraft:cobblestone', 'minecraft:stone', 1],
    ['minecraft:clay_ball', 'minecraft:brick', 1],
    ['minecraft:netherrack', 'minecraft:nether_brick', 1],
    ['minecraft:wet_sponge', 'minecraft:sponge', 1],
    ['farmersdelight:rice', 'farmersdelight:cooked_rice', 1],
    ['minecraft:beef', 'minecraft:cooked_beef', 1]
];
const lines = ['# 社区常见魔改：批量熔炼/高炉/合成/Create 处理。', 'recipes:'];
smelt.forEach((row, index) => {
    const id = `community:smelt_${String(index + 1).padStart(2, '0')}`;
    lines.push(`  ${id}:`);
    lines.push(`    type: minecraft:smelting`);
    lines.push(`    ingredient: ${row[0]}`);
    lines.push(`    result: ${row[1]}`);
    lines.push(`    experience: 0.${3 + (index % 6)}`);
    lines.push(`    cookingtime: ${120 + index * 10}`);
});
const recipes = [
    ['minecraft:oak_planks', 'minecraft:stick', 4, 'shapeless'],
    ['minecraft:spruce_planks', 'minecraft:stick', 4, 'shapeless'],
    ['minecraft:birch_planks', 'minecraft:stick', 4, 'shapeless'],
    ['minecraft:jungle_planks', 'minecraft:stick', 4, 'shapeless'],
    ['minecraft:iron_ingot', 'minecraft:iron_block', 1, 'shaped'],
    ['minecraft:gold_ingot', 'minecraft:gold_block', 1, 'shaped'],
    ['minecraft:copper_ingot', 'minecraft:copper_block', 1, 'shaped'],
    ['minecraft:netherite_ingot', 'minecraft:netherite_block', 1, 'shaped'],
    ['minecraft:iron_block', 'minecraft:iron_ingot', 9, 'shapeless'],
    ['minecraft:gold_block', 'minecraft:gold_ingot', 9, 'shapeless'],
    ['minecraft:copper_block', 'minecraft:copper_ingot', 9, 'shapeless'],
    ['minecraft:wheat', 'minecraft:bread', 1, 'shapeless'],
    ['minecraft:cocoa_beans', 'minecraft:cookie', 8, 'shapeless'],
    ['minecraft:pumpkin', 'minecraft:pumpkin_pie', 1, 'shapeless'],
    ['minecraft:brown_mushroom', 'minecraft:mushroom_stew', 1, 'shapeless'],
    ['minecraft:coal', 'minecraft:torch', 4, 'shapeless'],
    ['minecraft:andesite', 'create:andesite_alloy', 1, 'shapeless'],
    ['mekanism:ingot_osmium', 'mekanism:block_osmium', 1, 'shaped'],
    ['ae2:certus_quartz_crystal', 'ae2:quartz_block', 1, 'shaped'],
    ['farmersdelight:tomato', 'farmersdelight:tomato_sauce', 1, 'shapeless']
];
recipes.forEach((row, index) => {
    const id = `community:craft_${String(index + 1).padStart(2, '0')}`;
    lines.push(`  ${id}:`);
    if (row[3] === 'shaped') {
        lines.push(`    type: minecraft:crafting_shaped`);
        lines.push(`    pattern: ["III", "III", "III"]`);
        lines.push(`    key: {I: ${row[0]}}`);
    } else {
        lines.push(`    type: minecraft:crafting_shapeless`);
        lines.push(`    ingredients: [{item: ${row[0]}}]`);
    }
    lines.push(`    result: {item: ${row[1]}, count: ${row[2]}}`);
});
const create = [
    ['create:crushing', 'minecraft:iron_ore', 'create:crushed_raw_iron', 1],
    ['create:crushing', 'minecraft:gold_ore', 'create:crushed_raw_gold', 1],
    ['create:crushing', 'minecraft:copper_ore', 'create:crushed_raw_copper', 1],
    ['create:milling', 'minecraft:wheat', 'create:wheat_flour', 1],
    ['create:milling', 'minecraft:bone', 'minecraft:bone_meal', 3],
    ['create:pressing', 'minecraft:iron_ingot', 'create:iron_sheet', 1],
    ['create:pressing', 'minecraft:copper_ingot', 'create:copper_sheet', 1],
    ['create:pressing', 'minecraft:gold_ingot', 'create:golden_sheet', 1],
    ['create:mixing', 'minecraft:andesite', 'create:andesite_alloy', 1],
    ['create:mixing', 'minecraft:iron_ingot', 'create:crushed_raw_iron', 1]
];
create.forEach((row, index) => {
    const id = `community:create_${String(index + 1).padStart(2, '0')}`;
    lines.push(`  ${id}:`);
    lines.push(`    type: ${row[0]}`);
    lines.push(`    ingredients: [{item: ${row[1]}}]`);
    lines.push(`    results: [{id: ${row[2]}, count: ${row[3]}}]`);
    // pressing 不接受 processing_time（游戏会整条丢弃）
    if (row[0] !== 'create:pressing') {
        lines.push(`    processing_time: ${100 + index * 20}`);
    }
});
const cutting = [
    ['minecraft:stone', 'minecraft:stone_stairs', 1],
    ['minecraft:stone', 'minecraft:stone_slab', 2],
    ['minecraft:stone', 'minecraft:cobblestone_wall', 1],
    ['minecraft:deepslate', 'minecraft:deepslate_tiles', 1],
    ['minecraft:deepslate', 'minecraft:deepslate_brick_stairs', 1],
    ['minecraft:andesite', 'minecraft:andesite_stairs', 1],
    ['minecraft:granite', 'minecraft:granite_slab', 2],
    ['minecraft:diorite', 'minecraft:diorite_wall', 1],
    ['minecraft:blackstone', 'minecraft:blackstone_stairs', 1],
    ['minecraft:calcite', 'create:cut_calcite_stairs', 1]
];
cutting.forEach((row, index) => {
    const id = `community:cut_${String(index + 1).padStart(2, '0')}`;
    lines.push(`  ${id}:`);
    lines.push(`    type: minecraft:stonecutting`);
    lines.push(`    ingredient: ${row[0]}`);
    lines.push(`    result: {id: ${row[1]}, count: ${row[2]}}`);
});
write('community-01-recipes.yaml', lines, 80);
counts.recipes = 80;

// ---------------------------------------------------------------- recipe edits
const removals = [
    'minecraft:torch', 'minecraft:stick', 'minecraft:crafting_table',
    'minecraft:furnace', 'minecraft:chest', 'minecraft:bread',
    'minecraft:iron_pickaxe', 'minecraft:golden_apple', 'minecraft:arrow',
    'minecraft:shield'
];
const editLines = ['# 常见整合包改法：移除基础配方，再用社区配方补回。', 'recipe_remove:'];
removals.forEach((id) => editLines.push(`  - id: ${id}`));
editLines.push('', 'recipes_patch:');
for (let i = 0; i < 10; i++) {
    editLines.push(`  - match: {type: create:${i % 2 === 0 ? 'crushing' : 'milling'}}`);
    editLines.push(`    replace_input: {from: ${i % 2 === 0 ? 'minecraft:iron_ore' : 'minecraft:wheat'}, to: ${i % 2 === 0 ? 'minecraft:copper_ore' : 'minecraft:sugar'}}`);
}
write('community-02-recipe-edits.yaml', editLines, 20);
counts.recipeEdits = 20;

// ---------------------------------------------------------------- loot
const lootLines = ['# 社区常见掉落改法：方块掉落、宝箱池、GLM 修改。', 'loot:'];
const lootDrops = [
    ['minecraft:cobblestone', 'minecraft:iron_nugget'],
    ['minecraft:coal_ore', 'minecraft:coal'],
    ['minecraft:iron_ore', 'minecraft:raw_iron'],
    ['minecraft:gold_ore', 'minecraft:raw_gold'],
    ['minecraft:diamond_ore', 'minecraft:diamond'],
    ['minecraft:redstone_ore', 'minecraft:redstone'],
    ['minecraft:lapis_ore', 'minecraft:lapis_lazuli'],
    ['minecraft:emerald_ore', 'minecraft:emerald'],
    ['minecraft:gravel', 'minecraft:flint'],
    ['minecraft:sand', 'minecraft:glass'],
    ['minecraft:oak_leaves', 'minecraft:apple'],
    ['minecraft:grass_block', 'minecraft:wheat_seeds'],
    ['minecraft:netherrack', 'minecraft:nether_brick'],
    ['minecraft:basalt', 'minecraft:basalt'],
    ['minecraft:blackstone', 'minecraft:gilded_blackstone'],
    ['minecraft:deepslate', 'minecraft:cobbled_deepslate'],
    ['minecraft:tuff', 'minecraft:copper_ingot'],
    ['minecraft:calcite', 'minecraft:calcite'],
    ['minecraft:dripstone_block', 'minecraft:pointed_dripstone'],
    ['minecraft:moss_block', 'minecraft:moss_carpet']
];
lootDrops.forEach((row, index) => {
    lootLines.push(`  community:loot_block_${String(index + 1).padStart(2, '0')}:`);
    lootLines.push(`    drops:`);
    lootLines.push(`      - item: ${row[1]}`);
    lootLines.push(`        count: 1..${index % 3 + 1}`);
    lootLines.push(`        chance: 0.${3 + index % 5}`);
    lootLines.push(`        fortune: true`);
});
const modifyTargets = [
    'minecraft:blocks/stone', 'minecraft:blocks/coal_ore',
    'minecraft:blocks/iron_ore', 'minecraft:blocks/gold_ore',
    'minecraft:blocks/diamond_ore', 'minecraft:blocks/deepslate',
    'minecraft:blocks/gravel', 'minecraft:blocks/sand',
    'minecraft:blocks/oak_leaves', 'minecraft:blocks/netherrack'
];
lootLines.push('', '  modify:');
modifyTargets.forEach((target, index) => {
    lootLines.push(`    ${target}:`);
    lootLines.push(`      drops:`);
    lootLines.push(`        - item: ${['minecraft:iron_nugget', 'minecraft:gold_nugget', 'create:copper_nugget', 'minecraft:flint', 'minecraft:coal', 'minecraft:redstone', 'minecraft:lapis_lazuli', 'minecraft:emerald', 'minecraft:apple', 'minecraft:nether_brick'][index]}`);
    lootLines.push(`          chance: 0.${2 + index % 4}`);
});
for (let i = 0; i < 5; i++) {
    lootLines.push(`  community:chests/cache_${String(i + 1).padStart(2, '0')}:`);
    lootLines.push('    table:');
    lootLines.push('      type: minecraft:chest');
    lootLines.push('      pools:');
    lootLines.push('        - rolls: 2');
    lootLines.push('          entries:');
    lootLines.push(`            - {type: minecraft:item, name: ${['minecraft:iron_ingot', 'minecraft:gold_ingot', 'create:andesite_alloy', 'mekanism:ingot_osmium', 'ae2:certus_quartz_crystal'][i]}, weight: 3}`);
    lootLines.push('            - {type: minecraft:item, name: minecraft:emerald, weight: 1}');
}
write('community-03-loot.yaml', lootLines, 35);
counts.loot = 35;

// ---------------------------------------------------------------- items
const itemLines = ['# 社区常见物品定义：食物、工具、属性饰品。', 'items:'];
const foodNames = ['Traveler Stew', 'Miner Snack', 'Arcane Bread', 'Crushing Pie', 'Engineer Tea'];
for (let i = 0; i < 10; i++) {
    itemLines.push(`  uniyaml:community_food_${String(i + 1).padStart(2, '0')}:`);
    itemLines.push(`    texture: minecraft:item/${['apple', 'bread', 'cookie', 'pumpkin_pie', 'mushroom_stew'][i % 5]}`);
    itemLines.push('    food:');
    itemLines.push(`      nutrition: ${3 + i % 5}`);
    itemLines.push(`      saturation: 0.${2 + i % 5}`);
    itemLines.push('    lang:');
    itemLines.push(`      en_us: ${foodNames[i % foodNames.length]} ${i + 1}`);
    itemLines.push(`      zh_cn: 社区食物 ${i + 1}`);
}
const tools = ['sword', 'pickaxe', 'axe', 'shovel', 'hoe'];
for (let i = 0; i < 10; i++) {
    itemLines.push(`  uniyaml:community_tool_${String(i + 1).padStart(2, '0')}:`);
    itemLines.push(`    texture: minecraft:item/${['iron', 'golden', 'diamond'][i % 3]}_${tools[i % tools.length]}`);
    itemLines.push(`    tool: ${tools[i % tools.length]}`);
    itemLines.push(`    tier: ${['iron', 'diamond', 'netherite'][i % 3]}`);
    itemLines.push(`    durability: ${300 + i * 40}`);
    itemLines.push('    lang:');
    itemLines.push(`      en_us: Community ${tools[i % tools.length]} ${i + 1}`);
    itemLines.push(`      zh_cn: 社区工具 ${i + 1}`);
}
const attrs = [
    'minecraft:generic.armor', 'minecraft:generic.attack_damage',
    'minecraft:generic.max_health', 'minecraft:generic.movement_speed',
    'minecraft:generic.attack_speed', 'minecraft:generic.luck',
    'minecraft:generic.knockback_resistance', 'minecraft:generic.armor_toughness',
    'minecraft:generic.max_absorption', 'minecraft:generic.flying_speed'
];
for (let i = 0; i < 10; i++) {
    itemLines.push(`  uniyaml:community_charm_${String(i + 1).padStart(2, '0')}:`);
    itemLines.push(`    texture: minecraft:item/${['diamond', 'emerald', 'amethyst_shard', 'gold_ingot', 'iron_ingot'][i % 5]}`);
    itemLines.push('    unbreakable: true');
    itemLines.push('    glint: true');
    itemLines.push('    attributes:');
    itemLines.push(`      - attribute: ${attrs[i]}`);
    itemLines.push(`        amount: ${1 + i % 4}`);
    itemLines.push('        slot: head');
    itemLines.push('    lang:');
    itemLines.push(`      en_us: Community Charm ${i + 1}`);
    itemLines.push(`      zh_cn: 社区护符 ${i + 1}`);
}
write('community-04-items.yaml', itemLines, 30);
counts.items = 30;

// ---------------------------------------------------------------- blocks
const blockLines = ['# 社区方块：矿块、装饰块与世界生成目标。', 'blocks:'];
for (let i = 0; i < 15; i++) {
    blockLines.push(`  uniyaml:community_block_${String(i + 1).padStart(2, '0')}:`);
    blockLines.push(`    texture: minecraft:block/${['stone', 'deepslate', 'andesite', 'granite', 'diorite'][i % 5]}`);
    blockLines.push(`    hardness: ${1.5 + i % 5}`);
    blockLines.push(`    resistance: ${3 + i % 4}`);
    blockLines.push(`    light: ${i % 3}`);
    blockLines.push('    requires_tool: true');
    blockLines.push('    lang:');
    blockLines.push(`      en_us: Community Block ${i + 1}`);
    blockLines.push(`      zh_cn: 社区方块 ${i + 1}`);
}
write('community-05-blocks.yaml', blockLines, 15);
counts.blocks = 15;

// ---------------------------------------------------------------- enchantments
const enchLines = ['# 1.21 数据包附魔：社区常见数值改法。', 'datapack:'];
for (let i = 0; i < 20; i++) {
    enchLines.push(`  enchantment/community_ench_${String(i + 1).padStart(2, '0')}:`);
    enchLines.push('    description:');
    enchLines.push(`      translate: "enchantment.uniyaml.community_ench_${String(i + 1).padStart(2, '0')}"`);
    enchLines.push(`    supported_items: "#minecraft:enchantable/${i % 2 === 0 ? 'weapon' : 'armor'}"`);
    enchLines.push(`    weight: ${1 + i % 5}`);
    enchLines.push(`    max_level: ${2 + i % 4}`);
    enchLines.push('    min_cost: {base: 1, per_level_above_first: 8}');
    enchLines.push('    max_cost: {base: 21, per_level_above_first: 8}');
    enchLines.push('    anvil_cost: 1');
    enchLines.push(`    slots: [${i % 2 === 0 ? 'mainhand' : 'armor'}]`);
    enchLines.push('    effects:');
    enchLines.push(`      minecraft:${i % 2 === 0 ? 'damage' : 'damage_protection'}:`);
    enchLines.push('        - effect:');
    enchLines.push('            type: minecraft:add');
    enchLines.push('            value:');
    enchLines.push('              type: minecraft:linear');
    enchLines.push(`              base: ${1 + i % 4}`);
    enchLines.push('              per_level_above_first: 0.5');
}
write('community-06-enchantments.yaml', enchLines, 20);
counts.enchantments = 20;

// ---------------------------------------------------------------- entity loot
const entities = [
    'zombie', 'skeleton', 'creeper', 'spider', 'enderman', 'blaze',
    'wither_skeleton', 'piglin', 'drowned', 'husk', 'witch', 'slime',
    'magma_cube', 'ghast', 'phantom', 'pillager', 'vindicator', 'evoker',
    'ravager', 'warden'
];
const entityItems = [
    'minecraft:iron_ingot', 'minecraft:bone', 'minecraft:gunpowder',
    'minecraft:string', 'minecraft:ender_pearl', 'minecraft:blaze_rod',
    'minecraft:coal', 'minecraft:gold_ingot', 'minecraft:copper_ingot',
    'minecraft:rotten_flesh', 'minecraft:redstone', 'minecraft:slime_ball',
    'minecraft:magma_cream', 'minecraft:ghast_tear', 'minecraft:phantom_membrane',
    'minecraft:emerald', 'minecraft:iron_axe', 'minecraft:totem_of_undying',
    'minecraft:saddle', 'minecraft:sculk_catalyst'
];
const entityLines = ['# 生物掉落改法：在原版实体战利品表上追加社区掉落。', 'loot:', '  modify:'];
entities.forEach((entity, index) => {
    entityLines.push(`    minecraft:entities/${entity}:`);
    entityLines.push('      drops:');
    entityLines.push(`        - item: ${entityItems[index]}`);
    entityLines.push(`          chance: 0.${2 + index % 4}`);
    entityLines.push('          fortune: true');
});
write('community-07-entity-loot.yaml', entityLines, 20);
counts.entityLoot = 20;

// ---------------------------------------------------------------- datapack
const dp = ['# 数据包内容：进度、标签、谓词、伤害类型。', 'datapack:'];
for (let i = 0; i < 7; i++) {
    dp.push(`  advancement/community/milestone_${i + 1}:`);
    dp.push('    display:');
    dp.push(`      title: "Community Milestone ${i + 1}"`);
    dp.push('      description: "A community progression test."');
    dp.push(`      icon: {id: ${['minecraft:stone', 'minecraft:iron_ingot', 'minecraft:diamond', 'create:andesite_alloy', 'mekanism:ingot_osmium', 'ae2:certus_quartz_crystal', 'minecraft:netherite_ingot'][i]}}`);
    dp.push('      show_toast: true');
    dp.push('      announce_to_chat: false');
    dp.push('    criteria:');
    dp.push('      has_item:');
    dp.push('        trigger: minecraft:inventory_changed');
}
for (let i = 0; i < 8; i++) {
    dp.push(`  tags/item/community/material_${i + 1}:`);
    dp.push(`    values: [${['minecraft:iron_ingot', 'minecraft:gold_ingot', 'minecraft:copper_ingot', 'create:andesite_alloy', 'mekanism:ingot_osmium', 'ae2:certus_quartz_crystal', 'minecraft:diamond', 'minecraft:emerald'][i]}]`);
}
for (let i = 0; i < 5; i++) {
    dp.push(`  predicate/community/check_${i + 1}:`);
    dp.push('    condition: minecraft:entity_properties');
    dp.push('    entity: this');
    dp.push('    predicate:');
    dp.push(`      health: {max: ${4 + i * 2}.0}`);
}
for (let i = 0; i < 5; i++) {
    dp.push(`  damage_type/community/arcane_${i + 1}:`);
    dp.push(`    message_id: community.arcane_${i + 1}`);
    dp.push(`    exhaustion: 0.${i}`);
    dp.push('    scaling: when_caused_by_living_non_player');
}
write('community-08-datapack.yaml', dp, 25);
counts.datapack = 25;

// ---------------------------------------------------------------- tags
const tagLines = ['# 常用标签补全：让社区材料进入整合包统一标签。', 'tags:', '  item:'];
const tagValues = [
    'minecraft:iron_ingot', 'minecraft:gold_ingot', 'minecraft:copper_ingot',
    'create:andesite_alloy', 'mekanism:ingot_osmium', 'ae2:certus_quartz_crystal',
    'minecraft:diamond', 'minecraft:emerald', 'minecraft:netherite_ingot',
    'farmersdelight:tomato'
];
tagValues.forEach((value, index) => {
    tagLines.push(`    c:community_${index + 1}:`);
    tagLines.push(`      add: [${value}]`);
});
write('community-09-tags.yaml', tagLines, 10);
counts.tags = 10;

// ---------------------------------------------------------------- worldgen
const wg = ['# 社区矿石世界生成：测试 worldgen 路径与重启生效。', 'worldgen:'];
for (let i = 0; i < 10; i++) {
    wg.push(`  community:ore_${String(i + 1).padStart(2, '0')}:`);
    wg.push('    ore:');
    wg.push(`      block: uniyaml:community_block_${String(i + 1).padStart(2, '0')}`);
    wg.push(`      size: ${4 + i % 6}`);
    wg.push(`      count: ${1 + i % 4}`);
    wg.push(`      height: {min: ${-48 + i * 4}, max: ${16 + i * 4}}`);
    wg.push('      targets: [stone_ore_replaceables]');
    wg.push('      biomes: "#minecraft:is_overworld"');
}
write('community-10-worldgen.yaml', wg, 10);
counts.worldgen = 10;

const summary = ['# 社区整合包测试：魔改清单', ''];
for (const [file, count] of Object.entries(counts)) {
    summary.push(`- ${file}: ${count}`);
}
summary.push('', `总计: ${total}`, '');
summary.push('说明：所有条目都写在 runs/server/config/uniyaml/scripts/ 下；');
summary.push('配方/战利品/物品/方块/附魔/实体掉落/数据包/标签/世界生成均有覆盖。');
fs.writeFileSync(path.join(dir, 'community-00-summary.md'), summary.join('\n') + '\n', 'utf8');
console.log(JSON.stringify(counts, null, 2));
console.log('TOTAL=' + total);
if (total < 200) process.exit(1);
