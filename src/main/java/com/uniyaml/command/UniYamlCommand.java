package com.uniyaml.command;

import java.util.List;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.uniyaml.script.ScriptError;
import com.uniyaml.script.ScriptManager;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/**
 * {@code /uniyaml reload|status}，权限等级 2（与 {@code /reload} 对齐）。
 */
public final class UniYamlCommand {

    private UniYamlCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(
                Commands.literal("uniyaml")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.literal("reload").executes(UniYamlCommand::reload))
                        .then(Commands.literal("status").executes(UniYamlCommand::status))
        );
    }

    private static int reload(CommandContext<CommandSourceStack> context) {
        ScriptManager.ReloadResult result =
                ScriptManager.INSTANCE.reload(context.getSource().getServer());

        int files = ScriptManager.INSTANCE.scripts().size();
        if (result.ok()) {
            context.getSource().sendSuccess(
                    () -> Component.literal("UniYAML: 已加载 " + files + " 个脚本文件，无错误"), true);
            return 1;
        }

        List<ScriptError> errors = result.errors();
        context.getSource().sendFailure(
                Component.literal("UniYAML: 已加载 " + files + " 个脚本文件，" + errors.size() + " 条错误"));
        for (ScriptError error : errors) {
            context.getSource().sendFailure(Component.literal(
                    "  " + error.file().getFileName() + " [" + error.directive() + "] " + error.message()));
        }
        return 0;
    }

    private static int status(CommandContext<CommandSourceStack> context) {
        ScriptManager manager = ScriptManager.INSTANCE;
        context.getSource().sendSuccess(() -> Component.literal(
                "UniYAML 脚本目录: " + manager.scriptsDir()), false);
        context.getSource().sendSuccess(() -> Component.literal(
                "已加载文件: " + manager.scripts().size()
                        + "，可用指令: " + String.join(", ", manager.directiveIds())), false);
        return 1;
    }
}
