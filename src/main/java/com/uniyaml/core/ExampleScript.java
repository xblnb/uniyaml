package com.uniyaml.core;

/**
 * 首次运行写进 {@code config/uniyaml/scripts/example.yaml} 的示例。
 *
 * <p>这是"不读文档也能在 5 分钟内改一条配方"的入口，所以内容必须是：</p>
 * <ul>
 *   <li><b>能直接跑</b>——一份合法、无害的配方（新增一条火把配方）；</li>
 *   <li><b>改一个数字就能看到效果</b>——{@code count: 1} 改成 {@code 4}；</li>
 *   <li><b>自带下一步</b>——注释里写清 {@code /uniyaml reload} 和 {@code /uniyaml docs}；</li>
 *   <li><b>自带补全</b>——{@code yaml-language-server} 的 {@code $schema} 相对路径，
 *       和 README 里的示例脚本用同一套。</li>
 * </ul>
 *
 * <p>放在 core 里而不是 {@code ScriptManager}：CLI 的 {@code --scaffold} 要写出同一份内容，
 * 测试才能验证"玩家看到的就是我们验证过的"。</p>
 */
public final class ExampleScript {

    /** 脚本目录下的文件名。 */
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
