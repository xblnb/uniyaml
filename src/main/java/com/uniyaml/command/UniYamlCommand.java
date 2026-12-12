package com.uniyaml.command;

import java.nio.file.Path;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.Directive;
import com.uniyaml.core.FieldSpec;
import com.uniyaml.core.ValueKind;
import com.uniyaml.script.ScriptManager;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/**
 * {@code /uniyaml reload [file] | status | errors | docs [directive]}, permission level 2.
 *
 * <p>Chat shows only what failed and where; the full caret snippets go to the server log.</p>
 */
public final class UniYamlCommand {

    private UniYamlCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("uniyaml")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("reload")
                        .executes(UniYamlCommand::reloadAll)
                        .then(Commands.argument("file", StringArgumentType.greedyString())
                                .executes(UniYamlCommand::reloadOne)))
                .then(Commands.literal("status").executes(UniYamlCommand::status))
                .then(Commands.literal("recipes").executes(UniYamlCommand::recipes))
                .then(Commands.literal("events").executes(UniYamlCommand::events))
                .then(Commands.literal("probe")
                        .then(Commands.literal("all").executes(UniYamlCommand::probeAll))
                        .then(Commands.argument("type", StringArgumentType.greedyString())
                                .executes(UniYamlCommand::probe)))
                .then(Commands.literal("errors").executes(UniYamlCommand::errors))
                .then(Commands.literal("perf").executes(UniYamlCommand::perf))
                .then(Commands.literal("hand").executes(UniYamlCommand::hand))
                .then(Commands.literal("blocks")
                        .then(Commands.argument("id", StringArgumentType.string())
                                .executes(UniYamlCommand::blocks)))
                .then(Commands.literal("structure")
                        .then(Commands.literal("list").executes(UniYamlCommand::structureList))
                        .then(Commands.literal("test")
                                .then(Commands.argument("id", StringArgumentType.string())
                                        .executes(UniYamlCommand::structureTest)))
                        .then(Commands.literal("build")
                                .then(Commands.argument("id", StringArgumentType.string())
                                        .executes(UniYamlCommand::structureBuild))))
;

        LiteralArgumentBuilder<CommandSourceStack> docs =
                Commands.literal("docs").executes(UniYamlCommand::listDocs);
        for (Directive directive : ScriptManager.INSTANCE.directives().all()) {
            docs = docs.then(Commands.literal(directive.id())
                    .executes(context -> showDoc(context, directive)));
        }

        dispatcher.register(root.then(docs));
    }

    /** {@code /uniyaml structure list}: what the last reload compiled. */
    private static int structureList(CommandContext<CommandSourceStack> context) {
        var definitions = com.uniyaml.runtime.StructureRuntime.INSTANCE.all();
        if (definitions.isEmpty()) {
            context.getSource().sendSuccess(() -> Component.literal(com.uniyaml.core.Docs.fmt(
                    "UniYAML: 没有多方块结构（在 scripts 里写 structures:）",
                    "UniYAML: no multiblocks (add a structures: directive to your scripts)")), false);
            return 0;
        }
        context.getSource().sendSuccess(() -> Component.literal(com.uniyaml.core.Docs.fmt(
                "UniYAML: " + definitions.size() + " 个多方块结构",
                "UniYAML: " + definitions.size() + " multiblock(s)")), false);
        for (var def : definitions.values()) {
            context.getSource().sendSuccess(() -> Component.literal(
                    " - " + def.id() + "  " + def.sizeText() + "  " + def.controller()), false);
        }
        return definitions.size();
    }

    /** {@code /uniyaml structure test <id>}: match around the command source's block position. */
    private static int structureTest(CommandContext<CommandSourceStack> context) {
        String id = StringArgumentType.getString(context, "id");
        var def = com.uniyaml.runtime.StructureRuntime.INSTANCE.get(id);
        if (def == null) {
            context.getSource().sendFailure(Component.literal(com.uniyaml.core.Docs.fmt(
                    "UniYAML: 未知结构 `" + id + "`（先用 /uniyaml structure list 看有哪些）",
                    "UniYAML: unknown structure `" + id + "` (see /uniyaml structure list)")));
            return 0;
        }
        var origin = net.minecraft.core.BlockPos.containing(context.getSource().getPosition());
        var pos = new com.uniyaml.core.structure.StructureMatcher.Pos(
                origin.getX(), origin.getY(), origin.getZ());
        var result = com.uniyaml.core.structure.StructureMatcher.match(def, pos,
                new com.uniyaml.runtime.StructureWorld(context.getSource().getLevel()));
        if (result.matched()) {
            context.getSource().sendSuccess(() -> Component.literal(com.uniyaml.core.Docs.fmt(
                    "UniYAML: " + def.id() + " 成形（" + result.rotation() * 90 + " 度"
                            + (result.mirrored() ? "，镜像" : "") + "）",
                    "UniYAML: " + def.id() + " formed (" + result.rotation() * 90 + " deg"
                            + (result.mirrored() ? ", mirrored" : "") + ")")), false);
            return 1;
        }
        context.getSource().sendFailure(Component.literal(com.uniyaml.core.Docs.fmt(
                "UniYAML: " + def.id() + " 未成形，差 " + result.mismatches().size() + " 格（" + def.sizeText() + "）",
                "UniYAML: " + def.id() + " did not form, " + result.mismatches().size()
                        + " cell(s) off (" + def.sizeText() + ")")));
        for (var mismatch : result.first(5)) {
            context.getSource().sendFailure(Component.literal(
                    "  (" + mismatch.x() + ", " + mismatch.y() + ", " + mismatch.z() + ") "
                            + com.uniyaml.core.Docs.fmt("期望 ", "expected ") + mismatch.expected().describe()
                            + com.uniyaml.core.Docs.fmt("，实际 ", ", got ") + mismatch.actual().id()));
        }
        return 0;
    }

    /** {@code /uniyaml structure build <id>}: place the pattern around the source position. */
    private static int structureBuild(CommandContext<CommandSourceStack> context) {
        String id = StringArgumentType.getString(context, "id");
        var def = com.uniyaml.runtime.StructureRuntime.INSTANCE.get(id);
        if (def == null) {
            context.getSource().sendFailure(Component.literal(com.uniyaml.core.Docs.fmt(
                    "UniYAML: 未知结构 `" + id + "`", "UniYAML: unknown structure `" + id + "`")));
            return 0;
        }
        var origin = net.minecraft.core.BlockPos.containing(context.getSource().getPosition());
        var world = new com.uniyaml.runtime.StructureWorld(context.getSource().getLevel());
        int written = world.build(def, new com.uniyaml.core.structure.StructureMatcher.Pos(
                origin.getX(), origin.getY(), origin.getZ()), 0, false);
        context.getSource().sendSuccess(() -> Component.literal(com.uniyaml.core.Docs.fmt(
                "UniYAML: 已放置 " + def.id() + "（" + written + " 格，" + def.sizeText() + "）",
                "UniYAML: placed " + def.id() + " (" + written + " blocks, " + def.sizeText() + ")")), true);
        return written;
    }

    /**
     * {@code /uniyaml hand}: the item in the main hand as a ready-to-paste {@code items_patch}
     * block, the same idea as KubeJS' {@code /kjs hand}.
     */
    /** {@code /uniyaml blocks <id>}: effective properties after blocks_patch. */
    private static int blocks(CommandContext<CommandSourceStack> context) {
        String id = StringArgumentType.getString(context, "id");
        com.uniyaml.UniYamlCommon.LOGGER.info("UniYAML: blocks 命令收到 {}", id);
        var location = net.minecraft.resources.ResourceLocation.tryParse(id);
        if (location == null
                || !net.minecraft.core.registries.BuiltInRegistries.BLOCK.containsKey(location)) {
            context.getSource().sendFailure(Component.literal(
                    com.uniyaml.core.Docs.fmt("UniYAML: 找不到方块 ", "UniYAML: no such block ") + id));
            return 0;
        }
        var state = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(location)
                .defaultBlockState();
        float hardness = state.getDestroySpeed(null, null);
        int light = state.getLightEmission();
        String line = "UniYAML: " + id + " hardness=" + hardness + " light=" + light;
        com.uniyaml.UniYamlCommon.LOGGER.info(line);
        context.getSource().sendSuccess(() -> Component.literal(line), false);
        return (int) Math.round(hardness * 100);
    }

    private static int hand(CommandContext<CommandSourceStack> context) {
        net.minecraft.server.level.ServerPlayer player = context.getSource().getPlayer();
        if (player == null) {
            context.getSource().sendFailure(Component.literal(com.uniyaml.core.Docs.fmt(
                    "UniYAML: 需要玩家执行", "UniYAML: run this as a player")));
            return 0;
        }
        net.minecraft.world.item.ItemStack stack = player.getMainHandItem();
        if (stack.isEmpty()) {
            context.getSource().sendFailure(Component.literal(com.uniyaml.core.Docs.fmt(
                    "UniYAML: 主手没有物品", "UniYAML: the main hand is empty")));
            return 0;
        }
        net.minecraft.resources.ResourceLocation id =
                net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
        context.getSource().sendSuccess(() -> Component.literal(
                "UniYAML: " + id + " x" + stack.getCount() + "  " + stack.getHoverName().getString()
                        + com.uniyaml.core.Docs.fmt("（照抄下面改成你要的数值）",
                        " (copy below and change the numbers)")), false);
        context.getSource().sendSuccess(() -> Component.literal("items_patch:"), false);
        context.getSource().sendSuccess(() -> Component.literal("  " + id + ":"), false);
        context.getSource().sendSuccess(() -> Component.literal(
                "    max_stack_size: " + stack.getMaxStackSize()), false);
        if (stack.getMaxDamage() > 0) {
            context.getSource().sendSuccess(() -> Component.literal(
                    "    max_damage: " + stack.getMaxDamage()), false);
        }
        context.getSource().sendSuccess(() -> Component.literal(
                "    rarity: " + stack.getRarity().name().toLowerCase(java.util.Locale.ROOT)), false);
        String tags = stack.getItem().builtInRegistryHolder().tags()
                .map(tag -> "#" + tag.location())
                .sorted()
                .collect(java.util.stream.Collectors.joining(", "));
        if (!tags.isEmpty()) {
            context.getSource().sendSuccess(() -> Component.literal("    # " + tags), false);
        }
        return 1;
    }

    /** {@code /uniyaml perf}: our per-tick cost and the heap, so "is the stutter ours" has an answer. */
    private static int perf(CommandContext<CommandSourceStack> context) {
        Runtime runtime = Runtime.getRuntime();
        long used = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024);
        long max = runtime.maxMemory() / (1024 * 1024);
        context.getSource().sendSuccess(() -> Component.literal(com.uniyaml.core.Docs.fmt(
                "UniYAML: 堆 " + used + "/" + max + " MB，结构 " + com.uniyaml.runtime.StructureRuntime.INSTANCE.size() + " 个",
                "UniYAML: heap " + used + "/" + max + " MB, " + com.uniyaml.runtime.StructureRuntime.INSTANCE.size() + " structure(s)")), false);
        var samples = com.uniyaml.core.Perf.snapshot();
        if (samples.isEmpty()) {
            context.getSource().sendSuccess(() -> Component.literal(com.uniyaml.core.Docs.fmt(
                    "  还没有 tick 采样（等一个 tick）", "  no tick samples yet (wait a tick)")), false);
            return 1;
        }
        for (var entry : samples.entrySet()) {
            long[] sample = entry.getValue();
            long average = sample[1] == 0 ? 0 : sample[0] / sample[1];
            context.getSource().sendSuccess(() -> Component.literal(
                    "  " + entry.getKey()
                            + com.uniyaml.core.Docs.fmt(" 平均 ", " avg ") + com.uniyaml.core.Perf.format(average)
                            + com.uniyaml.core.Docs.fmt(" 峰值 ", " max ") + com.uniyaml.core.Perf.format(sample[2])
                            + "  n=" + sample[1]), false);
        }
        return 1;
    }

    private static int reloadAll(CommandContext<CommandSourceStack> context) {
        return report(context, ScriptManager.INSTANCE.reload(context.getSource().getServer()));
    }

    private static int reloadOne(CommandContext<CommandSourceStack> context) {
        String file = StringArgumentType.getString(context, "file");
        return report(context, ScriptManager.INSTANCE.reload(
                context.getSource().getServer(), Path.of(file)));
    }

    private static int report(CommandContext<CommandSourceStack> context, ScriptManager.ReloadResult result) {
        // Reload resources when content changed, otherwise recipes/tags never reach the game.
        if (result.contentChanged()) {
            ScriptManager.requestHandlerSuppression();
            context.getSource().getServer().reloadResources(
                    context.getSource().getServer().getPackRepository().getSelectedIds());
        }

        if (result.ok()) {
            context.getSource().sendSuccess(() -> Component.literal(
                    "UniYAML: " + result.summary()
                            + (result.contentChanged() ? com.uniyaml.core.Docs.fmt("，已触发资源重载", ", resource reload triggered") : "")), true);
            return 1;
        }

        context.getSource().sendFailure(Component.literal(
                "UniYAML: " + result.summary() + "，" + result.errorCount() + com.uniyaml.core.Docs.fmt(" 条错误（完整片段见日志）", " error(s); see the log for full snippets")));
        for (Diagnostic diagnostic : result.diagnostics()) {
            context.getSource().sendFailure(Component.literal(
                    "  " + diagnostic.span().shortLocation() + "  "
                            + diagnostic.code() + "  " + diagnostic.message()));
            if (diagnostic.hint() != null && !diagnostic.hint().isBlank()) {
                context.getSource().sendFailure(Component.literal(
                        "     → " + diagnostic.hint().split("\n", 2)[0]));
            }
        }
        context.getSource().sendFailure(Component.literal(
                com.uniyaml.core.Docs.fmt("改好文件后再执行一次 /uniyaml reload；示例见 config/uniyaml/scripts/example.yaml", "fix the files then run /uniyaml reload again; examples live in config/uniyaml/scripts/example.yaml")));
        return 0;
    }

    private static int status(CommandContext<CommandSourceStack> context) {
        ScriptManager manager = ScriptManager.INSTANCE;
        context.getSource().sendSuccess(() -> Component.literal(
                com.uniyaml.core.Docs.fmt("脚本目录: ", "Scripts: ") + manager.scriptsDir()), false);
        context.getSource().sendSuccess(() -> Component.literal(
                com.uniyaml.core.Docs.fmt("已生效文件: ", "Active files: ") + manager.loadedFiles().size()
                        + com.uniyaml.core.Docs.fmt("，已注册执行器: ", ", executors: ") + String.join(", ", manager.executableIds())), false);
        context.getSource().sendSuccess(() -> Component.literal(
                com.uniyaml.core.Docs.fmt("已定义指令: ", "Directives: ") + String.join(", ", manager.directives().ids())), false);
        // Next-step hints: the two things a first-time user usually has not done yet.
        if (!com.uniyaml.core.registry.RegistrySnapshot.INSTANCE.loaded()) {
            context.getSource().sendSuccess(() -> Component.literal(com.uniyaml.core.Docs.fmt(
                    "提示: 还没有注册表快照；启动一次服务器（或 --scan）后补全与引用校验才完整",
                    "Hint: no registry snapshot yet; start the server once (or run --scan) for full completion")), false);
        }
        if (com.uniyaml.core.contract.ContractLibrary.INSTANCE.typeCount() == 0) {
            context.getSource().sendSuccess(() -> Component.literal(com.uniyaml.core.Docs.fmt(
                    "提示: 还没有契约；执行一次 /uniyaml probe all 让模组配方类型也参与校验",
                    "Hint: no contracts yet; run /uniyaml probe all once so modded recipe types are validated")), false);
        }
        return 1;
    }

    private static int recipes(CommandContext<CommandSourceStack> context) {
        var data = com.uniyaml.core.ScriptData.INSTANCE;
        if (data.size() == 0) {
            context.getSource().sendSuccess(() -> Component.literal(
                    com.uniyaml.core.Docs.fmt("UniYAML: 当前没有生成任何数据包内容", "UniYAML: no datapack content generated yet")), false);
            return 1;
        }

        context.getSource().sendSuccess(() -> Component.literal(
                com.uniyaml.core.Docs.fmt("UniYAML: 已生成 ", "UniYAML: generated ") + data.size() + com.uniyaml.core.Docs.fmt(" 个数据包文件", " datapack file(s)")), false);

        int shown = 0;
        for (String path : data.paths().keySet()) {
            if (shown++ >= 20) {
                context.getSource().sendSuccess(() -> Component.literal(com.uniyaml.core.Docs.fmt("  …（其余省略）", "  ... (rest omitted)")), false);
                break;
            }
            context.getSource().sendSuccess(() -> Component.literal("  " + path), false);
        }
        return 1;
    }

    private static int events(CommandContext<CommandSourceStack> context) {
        var bindings = com.uniyaml.core.event.EventBindings.INSTANCE.all();
        if (bindings.isEmpty()) {
            context.getSource().sendSuccess(() -> Component.literal(
                    com.uniyaml.core.Docs.fmt("UniYAML: 当前没有事件绑定", "UniYAML: no event bindings")), false);
            return 1;
        }

        int total = com.uniyaml.core.event.EventBindings.INSTANCE.size();
        context.getSource().sendSuccess(() -> Component.literal(
                com.uniyaml.core.Docs.fmt("UniYAML: 已绑定 ", "UniYAML: bound ") + bindings.size() + com.uniyaml.core.Docs.fmt(" 类事件，共 ", " event type(s), ") + total + com.uniyaml.core.Docs.fmt(" 条", " binding(s)")), false);

        bindings.forEach((eventId, list) -> {
            boolean wired = com.uniyaml.core.event.EventRegistry.get(eventId)
                    .map(com.uniyaml.core.event.EventSpec::wired).orElse(false);
            list.forEach(binding -> context.getSource().sendSuccess(() -> Component.literal(
                    "  " + eventId + (wired ? "" : com.uniyaml.core.Docs.fmt("（未接线，不会触发）", " (not wired, will not fire)"))
                            + "  ← " + binding.span().shortLocation()
                            + "（" + binding.conditions().size() + com.uniyaml.core.Docs.fmt(" 条件 / ", " condition(s) / ")
                            + binding.actions().size() + com.uniyaml.core.Docs.fmt(" 动作）", " action(s))")), false));
        });
        return 1;
    }

    private static int probeAll(CommandContext<CommandSourceStack> context) {
        var server = context.getSource().getServer();
        boolean wrote = com.uniyaml.platform.Platforms.get().refreshContracts(server);
        if (!wrote) {
            context.getSource().sendFailure(Component.literal(
                    com.uniyaml.core.Docs.fmt("UniYAML: 没有执行契约探测；检查 config/uniyaml/probe.txt", "UniYAML: contract probing did not run; check config/uniyaml/probe.txt")));
            return 0;
        }
        com.uniyaml.core.contract.ContractLibrary.INSTANCE.setLenient(false);
        com.uniyaml.platform.Platforms.get().markContractsApplied();
        context.getSource().sendSuccess(() -> Component.literal(
                com.uniyaml.core.Docs.fmt("UniYAML: 契约已重新生成，正在重载脚本", "UniYAML: contracts regenerated, reloading scripts")), false);
        return report(context, ScriptManager.INSTANCE.reload(server));
    }

    private static int probe(CommandContext<CommandSourceStack> context) {
        String typeId = StringArgumentType.getString(context, "type");
        var server = context.getSource().getServer();

        var oracle = com.uniyaml.platform.Platforms.get().recipeOracle(server.registryAccess());
        if (oracle == null) {
            context.getSource().sendFailure(Component.literal(
                    com.uniyaml.core.Docs.fmt("当前加载器不提供配方探测（需要 codec 级 API，例如 NeoForge 的 Recipe.CONDITIONAL_CODEC）", "this loader cannot probe recipes (needs a codec-level API such as NeoForge Recipe.CONDITIONAL_CODEC)")));
            return 0;
        }

        com.uniyaml.core.contract.RecipeProbe probe =
                new com.uniyaml.core.contract.RecipeProbe(oracle);

        // Candidates come from the vanilla baseline for now; bytecode extraction can widen this.
        java.util.Set<String> candidates = new java.util.TreeSet<>();
        com.uniyaml.core.recipe.RecipeSchemas.all().forEach(type -> candidates.addAll(type.fieldNames()));
        candidates.add("bogus_field");

        long start = System.nanoTime();
        com.uniyaml.core.contract.ProbedContract contract = probe.probe(typeId, candidates);
        long millis = (System.nanoTime() - start) / 1_000_000;

        context.getSource().sendSuccess(() -> Component.literal(
                com.uniyaml.core.Docs.fmt("探测 ", "probed ") + typeId + "（" + millis + "ms）：" + contract.fields().size() + com.uniyaml.core.Docs.fmt(" 个字段", " field(s)")), false);

        for (com.uniyaml.core.contract.ProbedContract.Field field : contract.fields()) {
            context.getSource().sendSuccess(() -> Component.literal(
                    "  " + field.name() + "  " + field.shape().label()
                            + (field.required() ? com.uniyaml.core.Docs.fmt("  必填 ", "  required ") : com.uniyaml.core.Docs.fmt("  可选", "  optional"))), false);
        }
        for (String note : contract.notes()) {
            context.getSource().sendFailure(Component.literal(com.uniyaml.core.Docs.fmt("  注意: ", "  Note: ") + note));
        }
        return 1;
    }

    private static int errors(CommandContext<CommandSourceStack> context) {
        var diagnostics = ScriptManager.INSTANCE.lastDiagnostics();
        if (diagnostics.isEmpty()) {
            context.getSource().sendSuccess(() -> Component.literal(com.uniyaml.core.Docs.fmt("UniYAML: 上次重载没有诊断", "UniYAML: last reload had no diagnostics")), false);
            return 1;
        }
        context.getSource().sendSuccess(() -> Component.literal(
                com.uniyaml.core.Docs.fmt("UniYAML: 上次重载 ", "UniYAML: last reload had ") + diagnostics.size() + com.uniyaml.core.Docs.fmt(" 条诊断", " diagnostic(s)")), false);
        for (Diagnostic diagnostic : diagnostics) {
            context.getSource().sendSuccess(() -> Component.literal(
                    "  " + diagnostic.span().shortLocation() + "  "
                            + diagnostic.code() + "  " + diagnostic.message()), false);
        }
        return 1;
    }

    private static int listDocs(CommandContext<CommandSourceStack> context) {
        context.getSource().sendSuccess(() -> Component.literal(
                com.uniyaml.core.Docs.fmt("可用指令（/uniyaml docs <指令> 查看字段）:", "Directives (use /uniyaml docs <directive> for fields):")), false);
        for (Directive directive : ScriptManager.INSTANCE.directives().all()) {
            context.getSource().sendSuccess(() -> Component.literal(
                    "  " + directive.id() + "  —  " + directive.doc()), false);
        }
        return 1;
    }

    private static int showDoc(CommandContext<CommandSourceStack> context, Directive directive) {
        context.getSource().sendSuccess(() -> Component.literal(
                com.uniyaml.core.Docs.fmt("指令 ", "Directive ") + directive.id() + " — " + directive.doc()), false);

        if (directive.fields().isEmpty()) {
            context.getSource().sendSuccess(() -> Component.literal(
                    com.uniyaml.core.Docs.fmt("  值类型: ", "  value type: ") + directive.kind().label()), false);
        }

        for (FieldSpec field : directive.fields()) {
            String kind = field.kind() == ValueKind.ENUM
                    ? "enum(" + String.join("|", field.enumValues()) + ")"
                    : field.kind().label();
            context.getSource().sendSuccess(() -> Component.literal(
                    "  " + field.name() + "  " + kind
                            + (field.required() ? com.uniyaml.core.Docs.fmt("  必填 ", "  required ") : com.uniyaml.core.Docs.fmt("  可选", "  optional"))
                            + "  " + field.doc()), false);
        }
        return 1;
    }
}
