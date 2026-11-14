package com.uniyaml.runtime;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * 把脚本里的 {@code &a}/{@code §a} 颜色码转成 Minecraft 组件。
 *
 * <p>只支持传统颜色/格式码（0-9、a-f、k-o、r），够覆盖日常用法；
 * 不支持 hover/click 等富文本——那些应该走数据包或后续的富文本语法。</p>
 */
public final class TextParser {

    private TextParser() {
    }

    public static Component parse(String text) {
        MutableComponent result = Component.empty();
        StringBuilder buffer = new StringBuilder();
        ChatFormatting current = null;

        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ((c == '&' || c == '§') && i + 1 < text.length()) {
                ChatFormatting format = byCode(Character.toLowerCase(text.charAt(i + 1)));
                if (format != null) {
                    result.append(styled(buffer, current));
                    buffer.setLength(0);
                    current = format == ChatFormatting.RESET ? null : format;
                    i++;
                    continue;
                }
            }
            buffer.append(c);
        }

        result.append(styled(buffer, current));
        return result;
    }

    private static MutableComponent styled(StringBuilder buffer, ChatFormatting format) {
        String text = buffer.toString();
        return format == null ? Component.literal(text) : Component.literal(text).withStyle(format);
    }

    private static ChatFormatting byCode(char code) {
        for (ChatFormatting formatting : ChatFormatting.values()) {
            if (formatting.isColor() || formatting.isFormat()) {
                if (formatting.getChar() == code) {
                    return formatting;
                }
            }
        }
        return code == 'r' ? ChatFormatting.RESET : null;
    }
}
