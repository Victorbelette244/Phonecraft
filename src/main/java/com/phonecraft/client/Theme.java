package com.phonecraft.client;

import com.phonecraft.data.PhoneSettings;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * The colors of the interface. Those of the current device come from the theme and the accent color in its settings.
 * Lua apps choose their own colors, and photos and the home screen look the same in every theme.
 */
public enum Theme {
    MIDNIGHT(0xFF232838, 0xFF12151F, 0xFF38415A, 0xFF4B5675, 0xFF171B27, 0xFFFFFFFF, 0xFFD5DAE6, 0xFF9AA1B0, 0xFF7C859B),
    LIGHT(0xFFE9ECF3, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFD6DCEA, 0xFFB4BBCB, 0xFF1D2230, 0xFF363D50, 0xFF5D6579, 0xFF767E92),
    BLACK(0xFF000000, 0xFF101010, 0xFF1C1C1C, 0xFF303030, 0xFF0C0C0C, 0xFFFFFFFF, 0xFFDADADA, 0xFF9C9C9C, 0xFF7E7E7E),
    FOREST(0xFF1D2B20, 0xFF101A13, 0xFF2F4735, 0xFF426049, 0xFF121C15, 0xFFF4FFF0, 0xFFD3E3D0, 0xFF98B09A, 0xFF7C967F),
    NETHER(0xFF2C1519, 0xFF190A0D, 0xFF4C242A, 0xFF69343B, 0xFF1D0C10, 0xFFFFF3E8, 0xFFEBD3C8, 0xFFBE9590, 0xFFA27A77),
    CANDY(0xFFFBE4EF, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFF6CBDF, 0xFFDDA4C0, 0xFF43203A, 0xFF5B3350, 0xFF875A78, 0xFF9C708D);

    private static final int BLACK_TEXT = 0xFF14161B;
    private static final int WHITE_TEXT = 0xFFFFFFFF;

    final int background;
    private final int field;
    final int surface;
    private final int hover;
    final int shade;
    final int text;
    private final int body;
    private final int muted;
    private final int faint;

    Theme(int background, int field, int surface, int hover, int shade, int text, int body, int muted, int faint) {
        this.background = background;
        this.field = field;
        this.surface = surface;
        this.hover = hover;
        this.shade = shade;
        this.text = text;
        this.body = body;
        this.muted = muted;
        this.faint = faint;
    }

    public Component title() {
        return Component.translatable("phonecraft.theme." + name().toLowerCase(Locale.ROOT));
    }

    /** A small picture of an app in this theme. */
    public void drawSample(GuiGraphics graphics, Area area, int accent) {
        int right = area.x() + area.width();
        graphics.fill(area.x(), area.y(), right, area.y() + area.height(), background);
        graphics.fill(area.x(), area.y(), right, area.y() + 6, accent);
        graphics.fill(area.x() + 3, area.y() + 9, right - 3, area.y() + 16, surface);
        graphics.fill(area.x() + 3, area.y() + 16, right - 3, area.y() + 17, shade);
        graphics.fill(area.x() + 5, area.y() + 11, right - 13, area.y() + 13, text);
        graphics.fill(area.x() + 3, area.y() + 20, area.x() + 19, area.y() + 22, muted);
    }

    private static Theme current() {
        return values()[Device.current().settings().theme()];
    }

    /** Behind an app. */
    public static int background() {
        return current().background;
    }

    /** Inside a box to write in. */
    public static int field() {
        return current().field;
    }

    /** An item in a list. */
    public static int surface() {
        return current().surface;
    }

    /** An item in a list with the mouse on it. */
    public static int hover() {
        return current().hover;
    }

    /** The edge below an item in a list. */
    public static int shade() {
        return current().shade;
    }

    /** The edge of a box, and lines between things. */
    public static int edge() {
        return isLight(background()) ? shade() : surface();
    }

    public static int text() {
        return current().text;
    }

    /** Longer texts. */
    public static int body() {
        return current().body;
    }

    /** Text that matters less. */
    public static int muted() {
        return current().muted;
    }

    /** Text that matters least, such as times and hints. */
    public static int faint() {
        return current().faint;
    }

    /** Text that asks for attention. */
    public static int highlight() {
        return isLight(background()) ? 0xFFB05A00 : 0xFFFFE26B;
    }

    // The accent color

    /** Title bars, buttons and the player's own texts. */
    public static int accent() {
        return 0xFF000000 | Device.current().settings().accent();
    }

    public static int accentHover() {
        return mix(accent(), isLight(accent()) ? 0xFF000000 : 0xFFFFFFFF, 0.2);
    }

    /** The edge below something in the accent color. */
    public static int accentShade() {
        return mix(accent(), 0xFF000000, 0.35);
    }

    /** Text on the accent color. */
    public static int onAccent() {
        return onAccent(accent());
    }

    static int onAccent(int accent) {
        return isLight(accent) ? BLACK_TEXT : WHITE_TEXT;
    }

    /** The accent color for text on the background, made lighter or darker until it can be read. */
    public static int accentText() {
        int color = accent();
        boolean light = isLight(background());
        for (int i = 0; i < 10 && Math.abs(brightness(color) - brightness(surface())) < 0.38; i++) {
            color = mix(color, light ? 0xFF000000 : 0xFFFFFFFF, 0.15);
        }
        return color;
    }

    public static boolean isLight(int color) {
        return brightness(color) > 0.6;
    }

    /** How bright a color looks, from 0 to 1. */
    private static double brightness(int color) {
        return ((color >> 16 & 0xFF) * 0.299 + (color >> 8 & 0xFF) * 0.587 + (color & 0xFF) * 0.114) / 255;
    }

    public static int mix(int from, int to, double amount) {
        int mixed = 0xFF;
        for (int shift = 16; shift >= 0; shift -= 8) {
            int channel = from >> shift & 0xFF;
            mixed = mixed << 8 | (int) Math.round(channel + ((to >> shift & 0xFF) - channel) * amount);
        }
        return mixed;
    }

    static {
        if (values().length != PhoneSettings.THEMES) {
            throw new IllegalStateException("The number of themes differs from what a phone can store");
        }
    }
}
