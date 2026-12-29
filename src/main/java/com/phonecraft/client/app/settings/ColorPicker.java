package com.phonecraft.client.app.settings;

import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.RingtonePlayer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

/** Some colors to choose from, and a slider each for the hue, strength and brightness of any other. */
final class ColorPicker {
    private static final int PRESET = 11;
    private static final int PRESET_STEP = 14;
    private static final int SLIDER = 12;
    private static final int SLIDER_STEP = 15;
    private static final int SLIDER_TOP = PRESET + 5;
    private static final int MARGIN = 6;
    private static final int HUE = 0;
    static final int HEIGHT = SLIDER_TOP + 3 * SLIDER_STEP;

    private final int[] presets;
    /** Hue, strength and brightness, each from 0 to 1. */
    private final float[] parts;
    /** The slider that is being moved, or -1. */
    private int moving = -1;
    private double mouseX;

    ColorPicker(int color, int... presets) {
        this.presets = presets;
        parts = split(color);
    }

    /** The color chosen, as 0xRRGGBB. */
    int color() {
        return join(parts);
    }

    void render(GuiGraphics graphics, int top) {
        for (int i = 0; i < presets.length; i++) {
            Area preset = preset(i, top);
            PhoneDraw.panel(graphics, preset.x(), preset.y(), PRESET, PRESET, 0xFF000000 | presets[i], 0xFF000000 | presets[i]);
        }
        for (int i = 0; i < parts.length; i++) {
            renderSlider(graphics, i, slider(i, top));
        }
    }

    /** Every place on a slider has the color that a click there gives. */
    private void renderSlider(GuiGraphics graphics, int part, Area area) {
        float[] shown = part == HUE ? withVisibleHue() : parts.clone();
        for (int x = 0; x < area.width(); x += 2) {
            shown[part] = (float) x / area.width();
            graphics.fill(area.x() + x, area.y() + 2, Math.min(area.x() + x + 2, area.x() + area.width()), area.y() + SLIDER - 2, 0xFF000000 | join(shown));
        }
        int knob = area.x() + Math.round(parts[part] * (area.width() - 1));
        graphics.fill(knob - 2, area.y(), knob + 3, area.y() + SLIDER, 0xFF14161B);
        graphics.fill(knob - 1, area.y() + 1, knob + 2, area.y() + SLIDER - 1, 0xFFFFFFFF);
    }

    /** Returns whether this chose a color. With a slider that is only so once {@link #released} says it. */
    boolean clicked(double x, double y, int top) {
        for (int i = 0; i < presets.length; i++) {
            if (preset(i, top).contains(x, y)) {
                RingtonePlayer.tap();
                System.arraycopy(split(presets[i]), 0, parts, 0, parts.length);
                return true;
            }
        }
        for (int i = 0; i < parts.length; i++) {
            if (slider(i, top).contains(x, y)) {
                moving = i;
                mouseX = x;
                move();
            }
        }
        return false;
    }

    boolean dragged(double moveX) {
        mouseX += moveX;
        move();
        return moving >= 0;
    }

    /** Returns whether a slider was let go. */
    boolean released() {
        boolean moved = moving >= 0;
        moving = -1;
        return moved;
    }

    private void move() {
        if (moving >= 0) {
            Area area = slider(moving, 0);
            if (moving == HUE) {
                System.arraycopy(withVisibleHue(), 0, parts, 0, parts.length);
            }
            parts[moving] = (float) Mth.clamp((mouseX - area.x()) / (area.width() - 1), 0, 1);
        }
    }

    /** White, gray and black look the same in every hue, so choosing one makes them colorful. */
    private float[] withVisibleHue() {
        boolean colorful = parts[1] >= 0.1F && parts[2] >= 0.1F;
        return colorful ? parts.clone() : new float[] {parts[HUE], 0.8F, 0.9F};
    }

    private Area preset(int index, int top) {
        return new Area((AppArea.width() - presets.length * PRESET_STEP + PRESET_STEP - PRESET) / 2 + index * PRESET_STEP, top, PRESET, PRESET);
    }

    private static Area slider(int index, int top) {
        return new Area(MARGIN, top + SLIDER_TOP + index * SLIDER_STEP, AppArea.width() - 2 * MARGIN, SLIDER);
    }

    private static int join(float[] parts) {
        // A hue of 1 is the same red as 0, but the helper only knows it by that.
        return Mth.hsvToRgb(parts[0] % 1, parts[1], parts[2]) & 0xFFFFFF;
    }

    private static float[] split(int color) {
        return java.awt.Color.RGBtoHSB(color >> 16 & 0xFF, color >> 8 & 0xFF, color & 0xFF, null);
    }
}
