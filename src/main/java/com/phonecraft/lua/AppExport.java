package com.phonecraft.lua;

import java.util.regex.Pattern;

/** How an app looks as a file on a player's computer, so that importing that file gives the same app again. */
public final class AppExport {
    public static final String EXTENSION = ".lua";
    /** Names that Windows keeps for itself, whatever the extension is. */
    private static final Pattern RESERVED = Pattern.compile("(?i)con|prn|aux|nul|com\\d|lpt\\d");

    private AppExport() {}

    /** A name that every system allows. The number tells files with the same name apart, and the first has none. */
    public static String fileName(String app, int number) {
        String name = app.replaceAll("[^\\p{L}\\p{N} ._-]", "_").strip().replaceAll("^\\.+|\\.+$", "");
        if (name.isBlank() || RESERVED.matcher(name).matches()) {
            name = "App " + name;
        }
        return name.strip() + (number == 1 ? "" : " (" + number + ")") + EXTENSION;
    }

    /** The source text, which says at the top what the app is called and who made it. The text does not change if it did already. */
    public static String text(String source, String app, String author) {
        boolean named = AppManifest.parse(source, "a").name().equals(AppManifest.parse(source, "b").name());
        return named ? source : "-- name: " + app + "\n" + (author.isEmpty() ? "" : "-- author: " + author + "\n") + source;
    }
}
