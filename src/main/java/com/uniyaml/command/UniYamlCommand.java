package com.uniyaml.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.uniyaml.core.Diagnostic;
import com.uniyaml.script.ScriptManager;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/**
 * {@code /uniyaml reload|status}，权限等级 2（与 {@code /reload} 对齐）。
 *
 * <p>聊天框只给"谁错了、错在哪行"，完整片段带 caret 的版本写进服务端日志。</p>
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

        if (result.ok()) {
            context.getSource().sendSuccess(() -> Component.literal(
                    "UniYAML: " + result.loaded() + " 个文件生效，无错误"), true);
            return 1;
        }

        context.getSource().sendFailure(Component.literal(
                "UniYAML: " + result.loaded() + " 个文件生效，" + result.errorCount() + " 条错误（完整片段见日志）"));

        for (Diagnostic diagnostic : result.diagnostics()) {
            context.getSource().sendFailure(Component.literal(
                    "  " + diagnostic.span().shortLocation() + "  " + diagnostic.code() + "  " + diagnostic.message()));
        }
        return 0;
    }

    private static int status(CommandContext<CommandSourceStack> context) {
        ScriptManager manager = ScriptManager.INSTANCE;
        context.getSource().sendSuccess(() -> Component.literal(
                "脚本目录: " + manager.scriptsDir()), false);
        context.getSource().sendSuccess(() -> Component.literal(
                "已生效文件: " + manager.loadedFiles().size()
                        + "，已注册执行器: " + String.join(", ", manager.executableIds())), false);
        context.getSource().sendSuccess(() -> Component.literal(
                "已定义指令: " + String.join(", ", manager.directives().ids())), false);
        return 1;
    }
}
