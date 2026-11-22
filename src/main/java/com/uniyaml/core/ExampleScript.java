package com.uniyaml.core;

/** The example script written on first run. */
public final class ExampleScript {

    public static final String FILE_NAME = "example.yaml";

    private ExampleScript() {
    }

    public static String content() {
        return """
                # yaml-language-server: $schema=../uniyaml.schema.json
                # ── UniYAML 快速开始 ─────────────────────────────────────────
                # 1. 把下面 result 里的 count 改一下（例如 1 → 4）
                # 2. 回到游戏执行：/uniyaml reload
                # 3. 工作台里 1 煤 + 1 木棍，得到的就是新数量
                #
                # 查其它写法：/uniyaml docs recipes   列出全部：/uniyaml docs
                # 看生成了哪些数据包文件：/uniyaml recipes
                recipes:
                  uniyaml:quickstart_torch:
                    type: minecraft:crafting_shapeless
                    ingredients: [minecraft:coal, minecraft:stick]
                    result: {item: minecraft:torch, count: 1}

                # 想改「原版已有的配方」？用原版 id 覆盖它（去掉下面 4 行的 # 即可）：
                #   minecraft:torch:
                #     type: minecraft:crafting_shaped
                #     pattern: ["C"]
                #     key: {C: minecraft:coal}
                #     result: {item: minecraft:torch, count: 8}

                # 这一行会写进日志，用来确认脚本确实执行了
                log:
                  - "UniYAML 示例已生效（改 example.yaml 的 count 再 /uniyaml reload）"
                """;
    }
}
