package com.phonecraft.lua;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.util.StringUtil;

/**
 * What an app says about itself in the comments at the top of its file. The icon has 16 rows, or none if missing.
 * An app that can be sideways fits any screen. Others always get that of a phone held upright.
 */
public record AppManifest(String name, String author, List<String> icon, boolean sideways) {
    public static final int MAX_NAME = 16;
    public static final int MAX_AUTHOR = 24;
    public static final int ICON_SIZE = 16;
    /** Largest app, in bytes of source text. */
    public static final int MAX_SOURCE = 100_000;

    public static AppManifest parse(String source, String fallbackName) {
        String name = "";
        String author = "";
        List<String> icon = new ArrayList<>();
        boolean sideways = false;
        boolean inIcon = false;
        for (String line : (Iterable<String>) source.lines()::iterator) {
            if (line.isBlank()) {
                continue;
            }
            if (!line.startsWith("--")) {
                break;
            }
            String text = line.substring(2).strip();
            String lower = text.toLowerCase(Locale.ROOT);
            if (inIcon && icon.size() < ICON_SIZE && text.matches("[0-9a-fA-F.]{" + ICON_SIZE + "}")) {
                icon.add(text);
            } else if (lower.startsWith("name:")) {
                name = clean(text.substring(5), MAX_NAME);
            } else if (lower.startsWith("author:")) {
                author = clean(text.substring(7), MAX_AUTHOR);
            } else if (lower.startsWith("sideways:")) {
                sideways = lower.substring(9).strip().equals("yes");
            } else if (lower.startsWith("icon:")) {
                inIcon = true;
            }
        }
        if (name.isEmpty()) {
            name = clean(fallbackName, MAX_NAME);
        }
        return new AppManifest(name.isEmpty() ? "App" : name, author, icon.size() == ICON_SIZE ? List.copyOf(icon) : List.of(),
                sideways);
    }

    private static String clean(String text, int maxLength) {
        return StringUtil.truncateStringIfNecessary(StringUtil.filterText(text).strip(), maxLength, false).strip();
    }
}
