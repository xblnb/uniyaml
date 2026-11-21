package com.uniyaml.core.content;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.uniyaml.core.JsonWriter;

/**
 * 复合方块 blockstate 变体表：由本地代码生成，不读取、不打包任何 Minecraft 原版资源。
 *
 * <p>这里只依据方块状态属性（facing/half/shape/powered/face/up）和模型命名约定
 * 生成 JSON；不复制原版 blockstate 文件。</p>
 */
public final class BlockStateTemplates {

    private static final List<String> FACINGS = List.of("east", "south", "west", "north");
    private static final List<String> SIDES = List.of("north", "east", "south", "west");

    private BlockStateTemplates() {
    }

    public static String create(String type, Map<String, String> replace) {
        return switch (type) {
            case "stairs" -> JsonWriter.write(Map.of("variants",
                    stairs(replace.get("__STAIRS__"), replace.get("__INNER__"),
                            replace.get("__OUTER__"))));
            case "button" -> JsonWriter.write(Map.of("variants",
                    buttons(replace.get("__BUTTON__"), replace.get("__BUTTON_PRESSED__"))));
            case "fence" -> JsonWriter.write(Map.of("multipart",
                    multipart(replace.get("__POST__"), replace.get("__SIDE__"), null)));
            case "wall" -> JsonWriter.write(Map.of("multipart",
                    multipart(replace.get("__POST__"), replace.get("__SIDE__"),
                            replace.get("__SIDE_TALL__"))));
            default -> "{\"variants\":{}}";
        };
    }

    private static Map<String, Object> stairs(String straight, String inner, String outer) {
        Map<String, Object> variants = new LinkedHashMap<>();
        for (String facing : FACINGS) {
            int baseY = switch (facing) {
                case "east" -> 0;
                case "south" -> 90;
                case "west" -> 180;
                default -> 270;
            };
            for (String half : List.of("bottom", "top")) {
                int x = half.equals("top") ? 180 : 0;
                for (String shape : List.of("straight", "inner_left", "inner_right",
                        "outer_left", "outer_right")) {
                    String key = "facing=" + facing + ",half=" + half + ",shape=" + shape;
                    Map<String, Object> value = new LinkedHashMap<>();
                    value.put("model", shape.equals("straight") ? straight
                            : shape.startsWith("inner") ? inner : outer);
                    int y = baseY + switch (shape) {
                        case "inner_left", "outer_left" -> 270;
                        case "inner_right", "outer_right" -> 0;
                        default -> 0;
                    };
                    if (x != 0) {
                        value.put("x", x);
                    }
                    if (y != 0) {
                        value.put("y", y % 360);
                    }
                    if (!shape.equals("straight")) {
                        value.put("uvlock", true);
                    }
                    variants.put(key, value);
                }
            }
        }
        return variants;
    }

    private static Map<String, Object> buttons(String button, String pressed) {
        Map<String, Object> variants = new LinkedHashMap<>();
        for (String face : List.of("floor", "wall", "ceiling")) {
            for (String facing : FACINGS) {
                int y = switch (facing) {
                    case "east" -> 0;
                    case "south" -> 90;
                    case "west" -> 180;
                    default -> 270;
                };
                for (boolean powered : List.of(false, true)) {
                    String key = "face=" + face + ",facing=" + facing + ",powered=" + powered;
                    Map<String, Object> value = new LinkedHashMap<>();
                    value.put("model", powered ? pressed : button);
                    if (face.equals("ceiling")) {
                        value.put("x", 180);
                    } else if (face.equals("wall")) {
                        value.put("x", 90);
                    }
                    if (y != 0) {
                        value.put("y", y);
                    }
                    if (!face.equals("floor")) {
                        value.put("uvlock", true);
                    }
                    variants.put(key, value);
                }
            }
        }
        return variants;
    }

    private static List<Object> multipart(String post, String side, String sideTall) {
        List<Object> parts = new ArrayList<>();
        parts.add(com.uniyaml.core.JsonObjects.object("apply",
                com.uniyaml.core.JsonObjects.object("model", post)));
        int[] rotations = {0, 90, 180, 270};
        for (int i = 0; i < SIDES.size(); i++) {
            String direction = SIDES.get(i);
            Map<String, Object> apply = new LinkedHashMap<>();
            apply.put("model", side);
            if (rotations[i] != 0) {
                apply.put("y", rotations[i]);
            }
            apply.put("uvlock", true);
            // JsonObjects（保序）：Map.of 的迭代顺序来自 JVM 内的随机盐，
            // 同一个工程连续两次 --emit 会得到不同字节，哈希就不稳定了。
            parts.add(com.uniyaml.core.JsonObjects.object(
                    "when", com.uniyaml.core.JsonObjects.object(direction, "low"),
                    "apply", apply));
        }
        if (sideTall != null) {
            for (int i = 0; i < SIDES.size(); i++) {
                String direction = SIDES.get(i);
                Map<String, Object> apply = new LinkedHashMap<>();
                apply.put("model", sideTall);
                if (rotations[i] != 0) {
                    apply.put("y", rotations[i]);
                }
                apply.put("uvlock", true);
                parts.add(com.uniyaml.core.JsonObjects.object(
                        "when", com.uniyaml.core.JsonObjects.object(
                                "up", "true", direction, "true"),
                        "apply", apply));
            }
        }
        return parts;
    }
}
