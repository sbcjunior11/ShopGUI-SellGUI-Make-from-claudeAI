package com.lifestealshop.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Text helpers: legacy '&' + '&#RRGGBB' colour parsing and placeholder replacement. */
public final class Text {

    private static final LegacyComponentSerializer LEGACY =
            LegacyComponentSerializer.builder().character('&').hexColors().build();

    private Text() {}

    /** For chat messages and inventory titles. */
    public static Component chat(String legacy) {
        return LEGACY.deserialize(legacy == null ? "" : legacy);
    }

    /** For item names and lore: italics are switched off so lines look clean. */
    public static Component gui(String legacy) {
        return chat(legacy).decoration(TextDecoration.ITALIC, false);
    }

    public static List<Component> gui(List<String> lines) {
        List<Component> out = new ArrayList<>(lines.size());
        for (String line : lines) out.add(gui(line));
        return out;
    }

    /** Replaces {key} placeholders. pairs = key1, value1, key2, value2 ... */
    public static String replace(String text, Object... pairs) {
        if (text == null) return "";
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            text = text.replace("{" + pairs[i] + "}", String.valueOf(pairs[i + 1]));
        }
        return text;
    }

    public static List<String> replace(List<String> lines, Object... pairs) {
        List<String> out = new ArrayList<>(lines.size());
        for (String line : lines) out.add(replace(line, pairs));
        return out;
    }

    /** DIAMOND_SWORD -> Diamond Sword */
    public static String prettify(String id) {
        StringBuilder sb = new StringBuilder();
        for (String part : id.toLowerCase(Locale.ROOT).split("[_\\s]+")) {
            if (part.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return sb.toString();
    }

    public static String duration(long seconds) {
        long h = seconds / 3600, m = (seconds % 3600) / 60, s = seconds % 60;
        StringBuilder sb = new StringBuilder();
        if (h > 0) sb.append(h).append("h ");
        if (m > 0) sb.append(m).append("m ");
        if (s > 0 || sb.length() == 0) sb.append(s).append("s");
        return sb.toString().trim();
    }
}
