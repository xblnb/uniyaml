package com.uniyaml.fabric;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Fabric 侧入口（探针版本）。
 *
 * <p>这一版只验证两件事：Fabric 工具链在这台机器上能构建，
 * 以及纯 Java 核心层在两个加载器上是同一份代码。</p>
 */
public final class UniYamlFabric implements ModInitializer {

    public static final Logger LOGGER = LoggerFactory.getLogger("uniyaml");
    public static final String MOD_ID = "uniyaml";

    @Override
    public void onInitialize() {
        LOGGER.info("UniYAML: Fabric 入口启动（共享核心层探针）");

        var source = new com.uniyaml.core.SourceFile(
                java.nio.file.Path.of("probe.yaml"),
                "log: \"hello from fabric\"\n"
                        + "items:\n"
                        + "  uniyaml:probe:\n"
                        + "    texture: minecraft:item/stick\n");
        var compiled = new com.uniyaml.core.ScriptCompiler(com.uniyaml.core.DirectiveRegistry.builtin()).compile(source);

        LOGGER.info("UniYAML: 共享编译器产出 {} 条指令、{} 条诊断（跨加载器同一份代码）",
                compiled.instructions().size(), compiled.diagnostics().size());
    }
}
