package com.phonecraft.client;

import com.phonecraft.PhoneCraft;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;

/** Drawing helpers shared by the phone and its apps: the pixel font, and panels with stepped corners. */
public final class PhoneDraw {
    private static final ResourceLocation PIXEL_FONT = PhoneCraft.id("pixel");
    private static final Style PIXEL = Style.EMPTY.withFont(PIXEL_FONT);

    private PhoneDraw() {}

    /** A raised panel. Corners and the shaded bottom edge are 2 units, the size of one pixel of the phone's art. */
    public static void panel(GuiGraphics graphics, int x, int y, int width, int height, int color, int shade) {
        graphics.fill(x + 2, y, x + width - 2, y + 2, color);
        graphics.fill(x, y + 2, x + width, y + height - 4, color);
        graphics.fill(x, y + height - 4, x + width, y + height - 2, shade);
        graphics.fill(x + 2, y + height - 2, x + width - 2, y + height, shade);
        graphics.fill(x + 2, y + height - 4, x + width - 2, y + height - 2, color);
    }

    /** The background of an item in a list. */
    public static void row(GuiGraphics graphics, Area area, boolean hovered) {
        panel(graphics, area.x(), area.y(), area.width(), area.height(), hovered ? Theme.hover() : Theme.surface(), Theme.shade());
    }

    /** The title bar at the top of an app, 16 units high. */
    public static void header(GuiGraphics graphics, Component title) {
        graphics.fill(0, 0, AppArea.width(), 16, Theme.accent());
        graphics.fill(0, 14, AppArea.width(), 16, Theme.accentShade());
        centered(graphics, title, AppArea.width() / 2, 4, AppArea.width() - 10, Theme.onAccent(), false);
    }

    public static void button(GuiGraphics graphics, Area area, Component label, int mouseX, int mouseY) {
        boolean hovered = area.contains(mouseX, mouseY);
        panel(graphics, area.x(), area.y(), area.width(), area.height(), hovered ? Theme.accentHover() : Theme.accent(), Theme.accentShade());
        centered(graphics, label, area.x() + area.width() / 2, area.y() + (area.height() - 9) / 2,
                area.width() - 4, Theme.onAccent(), false);
    }

    /** A red counter whose top right corner is at the given point. */
    public static void badge(GuiGraphics graphics, int right, int y, int count) {
        Component text = Component.literal(count > 99 ? "99" : Integer.toString(count));
        int width = Math.max(10, width(text) + 5);
        graphics.fill(right - width + 1, y, right - 1, y + 10, 0xFFE0485A);
        graphics.fill(right - width, y + 1, right, y + 9, 0xFFE0485A);
        centered(graphics, text, right - width / 2, y + 1, width, 0xFFFFFFFF, false);
    }

    /** A check mark on a small panel, 10 units wide and high. */
    public static void check(GuiGraphics graphics, int x, int y) {
        graphics.fill(x, y, x + 10, y + 10, Theme.accent());
        for (int i = 0; i < 6; i++) {
            int down = i < 2 ? 5 + i : 8 - i;
            graphics.fill(x + 2 + i, y + down - 1, x + 3 + i, y + down + 1, Theme.onAccent());
        }
    }

    /** A white picture, drawn in the color of text. */
    public static void icon(GuiGraphics graphics, ResourceLocation icon, int x, int y, int width, int height) {
        int color = Theme.text();
        graphics.setColor((color >> 16 & 0xFF) / 255F, (color >> 8 & 0xFF) / 255F, (color & 0xFF) / 255F, 1);
        graphics.blit(icon, x, y, 0, 0, width, height, width, height);
        graphics.setColor(1, 1, 1, 1);
    }

    /** Splits text into lines of the pixel font. */
    public static List<FormattedCharSequence> wrap(String text, int maxWidth) {
        return text.isEmpty() ? List.of() : font().split(pixel(text), maxWidth);
    }

    /** A line of a longer text: the indices in that text at which it starts and ends. */
    public record Span(int start, int end) {}

    /** Splits a text that can be edited into lines. Every character belongs to a line, and an empty text has one line. */
    public static List<Span> spans(String text, int maxWidth) {
        List<Span> spans = new ArrayList<>();
        font().getSplitter().splitLines(text, maxWidth, PIXEL, true, (style, start, end) -> spans.add(new Span(start, end)));
        if (text.isEmpty() || text.endsWith("\n")) {
            spans.add(new Span(text.length(), text.length()));
        }
        return spans;
    }

    /** How many characters of a line are to the left of x. */
    public static int indexAt(String line, int x) {
        return font().getSplitter().plainIndexAtWidth(line, Math.max(0, x), PIXEL);
    }

    public static void line(GuiGraphics graphics, FormattedCharSequence line, int x, int y, int color) {
        graphics.drawString(font(), line, x, y, color, false);
    }

    public static int width(FormattedCharSequence line) {
        return font().width(line);
    }

    public static Component clock(long dayTime) {
        long time = dayTime % 24000;
        return Component.literal(String.format("%02d:%02d", (time / 1000 + 6) % 24, time % 1000 * 60 / 1000));
    }

    /** The day starts at 6:00 in the game, but the date of a phone changes at midnight. */
    public static Component day(long dayTime) {
        return Component.translatable("phonecraft.day", (dayTime + 6000) / 24000 + 1);
    }

    public static int width(Component text) {
        return font().width(pixel(text.getString()));
    }

    /** Draws text shortened with an ellipsis when it is wider than maxWidth. */
    public static void text(GuiGraphics graphics, Component text, int x, int y, int maxWidth, int color) {
        graphics.drawString(font(), fit(text, maxWidth), x, y, color, false);
    }

    public static void centered(GuiGraphics graphics, Component text, int centerX, int y, int maxWidth, int color, boolean shadow) {
        Component fitted = fit(text, maxWidth);
        graphics.drawString(font(), fitted, centerX - font().width(fitted) / 2, y, color, shadow);
    }

    public static void scaledCentered(GuiGraphics graphics, Component text, int centerX, int y, int scale, int color) {
        scaled(graphics, text, centerX - width(text) * scale / 2, y, scale, color);
    }

    public static void scaled(GuiGraphics graphics, Component text, int x, int y, int scale, int color) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale(scale, scale, 1);
        graphics.drawString(font(), pixel(text.getString()), 0, 0, color, false);
        graphics.pose().popPose();
    }

    private static Component fit(Component text, int maxWidth) {
        Component full = pixel(text.getString());
        if (font().width(full) <= maxWidth) {
            return full;
        }
        int room = maxWidth - font().width(pixel("…"));
        return pixel(font().substrByWidth(full, room).getString() + "…");
    }

    private static Component pixel(String text) {
        return Component.literal(text).setStyle(PIXEL);
    }

    private static Font font() {
        return Minecraft.getInstance().font;
    }
}
