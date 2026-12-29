package com.phonecraft.client.app.browser;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Makes sense of what players type in the address bar. */
public final class WebAddress {
    static final String HOME = "https://duckduckgo.com";
    private static final String SEARCH = "https://duckduckgo.com/?q=";
    private static final Pattern SITE = Pattern.compile("(localhost|[^\\s/]+\\.[^\\s/.]{2,}|[0-9.]+)(:[0-9]+)?(/\\S*)?");

    private static final Pattern PHONE_SITE = Pattern.compile("(https?://)([a-z-]+\\.)?(?:m|mobile)\\.(?=[^/.]+\\.[^/]+)", Pattern.CASE_INSENSITIVE);

    private WebAddress() {}

    /** The address of a site, or that of a search for the text. */
    public static String of(String typed) {
        String text = typed.strip();
        if (isAllowed(text) && !text.contains(" ")) {
            return text;
        }
        return SITE.matcher(text).matches() ? "https://" + text : SEARCH + URLEncoder.encode(text, StandardCharsets.UTF_8);
    }

    /** Only websites, so that nothing shows files of the player's computer. */
    public static boolean isAllowed(String url) {
        String lower = url.toLowerCase(Locale.ROOT);
        return lower.startsWith("https://") || lower.startsWith("http://");
    }

    /** The address of the same page on the desktop version of a site, for sites that keep their phone version apart. */
    public static String desktop(String url) {
        Matcher matcher = PHONE_SITE.matcher(url);
        if (!matcher.lookingAt()) {
            return url;
        }
        // Either m.example.com or, as on Wikipedia, en.m.example.com.
        String site = matcher.group(2) == null ? matcher.group(1) + "www." : matcher.group(1) + matcher.group(2);
        return site + url.substring(matcher.end());
    }

    /** The name of the site, to show while the address is not being changed. */
    public static String site(String url) {
        try {
            String host = URI.create(url).getHost();
            return host == null ? url : host.startsWith("www.") ? host.substring(4) : host;
        } catch (IllegalArgumentException e) {
            return url;
        }
    }
}
