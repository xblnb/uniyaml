package com.uniyaml.core.event;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** All subscribable events. */
public final class EventRegistry {

    private static final Map<String, EventSpec> EVENTS = new LinkedHashMap<>();

    static {
        register(EventSpec.of("player.logged_in", "玩家进入服务器", false,
                List.of(
                        new PropertySpec("player.name", ExprType.STRING, "玩家名"),
                        new PropertySpec("player.health", ExprType.NUMBER, "当前血量"),
                        new PropertySpec("player.level", ExprType.NUMBER, "经验等级")),
                Map.of("player.name", "Steve", "player.health", 5.0, "player.level", 12.0)));

        register(EventSpec.of("player.logged_out", "玩家离开服务器", false,
                List.of(new PropertySpec("player.name", ExprType.STRING, "玩家名")),
                Map.of("player.name", "Steve")));

        register(EventSpec.of("player.death", "玩家死亡（可取消：取消后玩家不会死）", true,
                List.of(
                        new PropertySpec("player.name", ExprType.STRING, "玩家名"),
                        new PropertySpec("player.health", ExprType.NUMBER, "死亡时血量"),
                        new PropertySpec("player.x", ExprType.NUMBER, "坐标 X")),
                Map.of("player.name", "Steve", "player.health", 0.0, "player.x", 128.0)));

        register(EventSpec.of("block.right_clicked", "玩家右键方块", true,
                List.of(
                        new PropertySpec("player.name", ExprType.STRING, "玩家名"),
                        new PropertySpec("block.id", ExprType.STRING, "方块 id"),
                        new PropertySpec("block.x", ExprType.NUMBER, "坐标 X"),
                        new PropertySpec("block.y", ExprType.NUMBER, "坐标 Y"),
                        new PropertySpec("block.z", ExprType.NUMBER, "坐标 Z")),
                Map.of("player.name", "Steve", "block.id", "minecraft:stone",
                        "block.x", 10.0, "block.y", 64.0, "block.z", -3.0)));

        register(EventSpec.of("item.right_clicked", "玩家右键物品", true,
                List.of(
                        new PropertySpec("player.name", ExprType.STRING, "玩家名"),
                        new PropertySpec("item.id", ExprType.STRING, "物品 id")),
                Map.of("player.name", "Steve", "item.id", "minecraft:stick")));

        register(EventSpec.of("entity.hurt", "实体受伤", true,
                List.of(
                        new PropertySpec("entity.type", ExprType.STRING, "实体类型"),
                        new PropertySpec("entity.health", ExprType.NUMBER, "受伤前血量")),
                Map.of("entity.type", "minecraft:zombie", "entity.health", 7.0)));

        register(EventSpec.of("level.tick", "每个游戏刻（按维度触发）", false,
                List.of(
                        new PropertySpec("level.time", ExprType.NUMBER, "世界时间"),
                        new PropertySpec("level.dimension", ExprType.STRING, "维度 id")),
                Map.of("level.time", 6000.0, "level.dimension", "minecraft:overworld")));

        register(EventSpec.of("server.started", "服务端启动完成", false, List.of(), Map.of()));

        register(EventSpec.of("player.chat", "玩家发送聊天消息", true,
                List.of(
                        new PropertySpec("player.name", ExprType.STRING, "玩家名"),
                        new PropertySpec("message", ExprType.STRING, "消息内容")),
                Map.of("player.name", "Steve", "message", "hello")));

        register(EventSpec.of("block.break", "玩家破坏方块", true,
                List.of(
                        new PropertySpec("player.name", ExprType.STRING, "玩家名"),
                        new PropertySpec("block.id", ExprType.STRING, "方块 id"),
                        new PropertySpec("block.x", ExprType.NUMBER, "坐标 X"),
                        new PropertySpec("block.y", ExprType.NUMBER, "坐标 Y"),
                        new PropertySpec("block.z", ExprType.NUMBER, "坐标 Z")),
                Map.of("player.name", "Steve", "block.id", "minecraft:stone",
                        "block.x", 10.0, "block.y", 64.0, "block.z", -3.0)));

        register(EventSpec.of("block.placed", "玩家放置方块", true,
                List.of(
                        new PropertySpec("player.name", ExprType.STRING, "玩家名"),
                        new PropertySpec("block.id", ExprType.STRING, "方块 id"),
                        new PropertySpec("block.x", ExprType.NUMBER, "坐标 X"),
                        new PropertySpec("block.y", ExprType.NUMBER, "坐标 Y"),
                        new PropertySpec("block.z", ExprType.NUMBER, "坐标 Z")),
                Map.of("player.name", "Steve", "block.id", "minecraft:stone",
                        "block.x", 10.0, "block.y", 64.0, "block.z", -3.0)));

        register(EventSpec.of("player.respawn", "玩家重生", false,
                List.of(
                        new PropertySpec("player.name", ExprType.STRING, "玩家名"),
                        new PropertySpec("player.health", ExprType.NUMBER, "重生后血量")),
                Map.of("player.name", "Steve", "player.health", 20.0)));

        register(EventSpec.of("block.left_clicked", "玩家左键方块", true,
                List.of(
                        new PropertySpec("player.name", ExprType.STRING, "玩家名"),
                        new PropertySpec("block.id", ExprType.STRING, "方块 id"),
                        new PropertySpec("block.x", ExprType.NUMBER, "坐标 X"),
                        new PropertySpec("block.y", ExprType.NUMBER, "坐标 Y"),
                        new PropertySpec("block.z", ExprType.NUMBER, "坐标 Z")),
                Map.of("player.name", "Steve", "block.id", "minecraft:stone",
                        "block.x", 10.0, "block.y", 64.0, "block.z", -3.0)));

        register(EventSpec.of("block.farmland_trampled", "农田被踩坏（可取消）", true,
                List.of(
                        new PropertySpec("player.name", ExprType.STRING, "玩家名"),
                        new PropertySpec("block.id", ExprType.STRING, "方块 id"),
                        new PropertySpec("block.x", ExprType.NUMBER, "坐标 X"),
                        new PropertySpec("block.y", ExprType.NUMBER, "坐标 Y"),
                        new PropertySpec("block.z", ExprType.NUMBER, "坐标 Z")),
                Map.of("player.name", "Steve", "block.id", "minecraft:farmland",
                        "block.x", 10.0, "block.y", 64.0, "block.z", -3.0)));

        register(EventSpec.of("item.crafted", "玩家在合成台取出成品", false,
                List.of(
                        new PropertySpec("player.name", ExprType.STRING, "玩家名"),
                        new PropertySpec("item.id", ExprType.STRING, "物品 id"),
                        new PropertySpec("count", ExprType.NUMBER, "数量")),
                Map.of("player.name", "Steve", "item.id", "minecraft:crafting_table",
                        "count", 1.0)));

        register(EventSpec.of("item.smelted", "玩家从熔炉取出成品", false,
                List.of(
                        new PropertySpec("player.name", ExprType.STRING, "玩家名"),
                        new PropertySpec("item.id", ExprType.STRING, "物品 id"),
                        new PropertySpec("count", ExprType.NUMBER, "数量")),
                Map.of("player.name", "Steve", "item.id", "minecraft:iron_ingot", "count", 1.0)));

        register(EventSpec.of("entity.death", "任意生物死亡（玩家也会触发）", false,
                List.of(
                        new PropertySpec("entity.type", ExprType.STRING, "实体类型"),
                        new PropertySpec("entity.x", ExprType.NUMBER, "坐标 X"),
                        new PropertySpec("entity.y", ExprType.NUMBER, "坐标 Y"),
                        new PropertySpec("entity.z", ExprType.NUMBER, "坐标 Z")),
                Map.of("entity.type", "minecraft:zombie",
                        "entity.x", 10.0, "entity.y", 64.0, "entity.z", -3.0)));

        register(EventSpec.of("entity.spawned", "生物进入世界（可取消：取消后不生成）", true,
                List.of(
                        new PropertySpec("entity.type", ExprType.STRING, "实体类型"),
                        new PropertySpec("entity.x", ExprType.NUMBER, "坐标 X"),
                        new PropertySpec("entity.y", ExprType.NUMBER, "坐标 Y"),
                        new PropertySpec("entity.z", ExprType.NUMBER, "坐标 Z")),
                Map.of("entity.type", "minecraft:zombie",
                        "entity.x", 10.0, "entity.y", 64.0, "entity.z", -3.0)));

        register(EventSpec.of("player.advancement", "玩家完成进度", false,
                List.of(
                        new PropertySpec("player.name", ExprType.STRING, "玩家名"),
                        new PropertySpec("advancement.id", ExprType.STRING, "进度 id")),
                Map.of("player.name", "Steve", "advancement.id", "minecraft:story/mine_stone")));

        register(EventSpec.of("chest.opened", "玩家打开容器", false,
                List.of(
                        new PropertySpec("player.name", ExprType.STRING, "玩家名"),
                        new PropertySpec("container.size", ExprType.NUMBER, "槽位数量")),
                Map.of("player.name", "Steve", "container.size", 27.0)));

        register(EventSpec.of("chest.closed", "玩家关闭容器", false,
                List.of(
                        new PropertySpec("player.name", ExprType.STRING, "玩家名"),
                        new PropertySpec("container.size", ExprType.NUMBER, "槽位数量")),
                Map.of("player.name", "Steve", "container.size", 27.0)));

        register(EventSpec.of("level.loaded", "维度加载完成", false,
                List.of(new PropertySpec("level.dimension", ExprType.STRING, "维度 id")),
                Map.of("level.dimension", "minecraft:overworld")));

        register(EventSpec.of("level.unloaded", "维度卸载", false,
                List.of(new PropertySpec("level.dimension", ExprType.STRING, "维度 id")),
                Map.of("level.dimension", "minecraft:overworld")));

        register(EventSpec.of("player.dimension_changed", "玩家切换维度", false,
                List.of(
                        new PropertySpec("player.name", ExprType.STRING, "玩家名"),
                        new PropertySpec("from", ExprType.STRING, "原维度 id"),
                        new PropertySpec("to", ExprType.STRING, "新维度 id")),
                Map.of("player.name", "Steve", "from", "minecraft:overworld",
                        "to", "minecraft:the_nether")));

        register(EventSpec.of("item.picked_up", "玩家捡起物品", true,
                List.of(
                        new PropertySpec("player.name", ExprType.STRING, "玩家名"),
                        new PropertySpec("item.id", ExprType.STRING, "物品 id"),
                        new PropertySpec("count", ExprType.NUMBER, "数量")),
                Map.of("player.name", "Steve", "item.id", "minecraft:stone", "count", 3.0)));

        register(EventSpec.of("item.dropped", "玩家丢出物品", true,
                List.of(
                        new PropertySpec("player.name", ExprType.STRING, "玩家名"),
                        new PropertySpec("item.id", ExprType.STRING, "物品 id"),
                        new PropertySpec("count", ExprType.NUMBER, "数量")),
                Map.of("player.name", "Steve", "item.id", "minecraft:stone", "count", 1.0)));

        register(EventSpec.of("level.explosion", "爆炸发生", false,
                List.of(
                        new PropertySpec("level.dimension", ExprType.STRING, "维度 id"),
                        new PropertySpec("x", ExprType.NUMBER, "坐标 X"),
                        new PropertySpec("y", ExprType.NUMBER, "坐标 Y"),
                        new PropertySpec("z", ExprType.NUMBER, "坐标 Z")),
                Map.of("level.dimension", "minecraft:overworld",
                        "x", 10.0, "y", 64.0, "z", -3.0)));

        register(EventSpec.of("server.stopping", "服务端开始关闭", false,
                List.of(), Map.of()));

        register(EventSpec.of("player.tick", "玩家每 tick（高频，注意开销）", false,
                List.of(new PropertySpec("player.name", ExprType.STRING, "玩家名")),
                Map.of("player.name", "Steve")));

        register(EventSpec.of("player.sleep", "玩家开始睡觉", false,
                List.of(
                        new PropertySpec("player.name", ExprType.STRING, "玩家名"),
                        new PropertySpec("block.x", ExprType.NUMBER, "床坐标 X"),
                        new PropertySpec("block.y", ExprType.NUMBER, "床坐标 Y"),
                        new PropertySpec("block.z", ExprType.NUMBER, "床坐标 Z")),
                Map.of("player.name", "Steve",
                        "block.x", 10.0, "block.y", 64.0, "block.z", -3.0)));
    }

    private EventRegistry() {
    }

    /**
     * Which loaders dispatch each event. This is a claim about the wiring in
     * {@code neoforge/NeoForgeEventHooks}, {@code fabric/.../FabricEvents} and
     * {@code forge/.../ForgeEvents}; {@code --events-check} keeps the shape honest.
     *
     * <p>Fabric has no block-place callback in its API, so {@code block.placed} is the one event
     * that stays NeoForge + Forge; everything else is wired on all three.
     */
    private static Set<String> loadersFor(String id) {
        return switch (id) {
            // Fabric API has no callback for these, so they stay on the two event-bus loaders.
            case "block.placed", "block.farmland_trampled", "item.crafted", "item.smelted",
                 "entity.spawned", "player.advancement", "chest.opened", "chest.closed",
                 "item.picked_up", "item.dropped", "level.explosion" ->
                    Set.of("neoforge", "forge");
            default -> Set.of("neoforge", "fabric", "forge");
        };
    }

    private static void register(EventSpec spec) {
        EVENTS.put(spec.id(), new EventSpec(spec.id(), spec.doc(), spec.cancellable(),
                loadersFor(spec.id()), spec.properties(), spec.sampleValues()));
    }

    public static Optional<EventSpec> get(String id) {
        return Optional.ofNullable(EVENTS.get(id));
    }

    public static Set<String> ids() {
        return EVENTS.keySet();
    }

    public static List<EventSpec> all() {
        return List.copyOf(EVENTS.values());
    }
}
