package com.phonecraft.client.app.gallery;

import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/** How the colors of a picture are changed. Light, contrast and color go from -1 to 1. */
public record Look(float light, float contrast, float color, Filter filter) {
    public enum Filter {
        NONE, GRAY, SEPIA, WARM, COLD, VIVID, RETRO, NEGATIVE;

        private static final int[] RETRO_COLORS = {0x0F380F, 0x306230, 0x8BAC0F, 0xC8D83C};

        Component title() {
            return Component.translatable("phonecraft.edit.filter." + name().toLowerCase(Locale.ROOT));
        }

        int apply(int pixel) {
            int red = pixel >> 16 & 0xFF;
            int green = pixel >> 8 & 0xFF;
            int blue = pixel & 0xFF;
            float gray = gray(red, green, blue);
            return switch (this) {
                case NONE -> pixel;
                case GRAY -> rgb(gray, gray, gray);
                case SEPIA -> rgb(gray * 1.12F + 14, gray * 0.93F + 6, gray * 0.7F);
                case WARM -> rgb(red * 1.12F + 10, green * 1.02F + 3, blue * 0.8F);
                case COLD -> rgb(red * 0.82F, green + 2, blue * 1.12F + 14);
                case VIVID -> new Look(0.05F, 0.2F, 0.6F, NONE).apply(pixel);
                case RETRO -> RETRO_COLORS[Math.min(RETRO_COLORS.length - 1, (int) (gray * RETRO_COLORS.length / 256))];
                case NEGATIVE -> pixel ^ 0xFFFFFF;
            };
        }
    }

    public static final Look PLAIN = new Look(0, 0, 0, Filter.NONE);
    static final int SLIDERS = 3;
    private static final float MOST_LIGHT = 110;

    float slider(int index) {
        return index == 0 ? light : index == 1 ? contrast : color;
    }

    Look withSlider(int index, float value) {
        return new Look(index == 0 ? value : light, index == 1 ? value : contrast, index == 2 ? value : color, filter);
    }

    Look withFilter(Filter value) {
        return new Look(light, contrast, color, value);
    }

    public int apply(int pixel) {
        int red = pixel >> 16 & 0xFF;
        int green = pixel >> 8 & 0xFF;
        int blue = pixel & 0xFF;
        float gray = gray(red, green, blue);
        // At one end everything is as gray as the middle, at the other the differences are more than twice as large.
        float strength = contrast < 0 ? 1 + contrast * 0.8F : 1 + contrast * 1.5F;
        float saturation = 1 + color;
        return filter.apply(rgb(level(red, gray, strength, saturation), level(green, gray, strength, saturation),
                level(blue, gray, strength, saturation)));
    }

    private float level(int value, float gray, float strength, float saturation) {
        return (gray + (value - gray) * saturation - 128) * strength + 128 + light * MOST_LIGHT;
    }

    private static float gray(int red, int green, int blue) {
        return red * 0.3F + green * 0.59F + blue * 0.11F;
    }

    private static int rgb(float red, float green, float blue) {
        return channel(red) << 16 | channel(green) << 8 | channel(blue);
    }

    private static int channel(float value) {
        return Mth.clamp(Math.round(value), 0, 255);
    }
}
