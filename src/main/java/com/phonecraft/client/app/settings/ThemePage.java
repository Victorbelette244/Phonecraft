package com.phonecraft.client.app.settings;

import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.Device;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.data.PhoneSettings;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Themes to choose from, and the accent color. */
final class ThemePage {
    private static final int[] PRESETS = {PhoneSettings.DEFAULT_ACCENT, 0x2FA7A0, 0x3E9B4F, 0xE8B33C, 0xE07A33, 0xC9404F, 0xD85C9E, 0x7E57C2};
    private static final int CARD_WIDTH = 36;
    private static final int CARD_HEIGHT = 28;
    private static final int CARD_GAP = 3;
    private static final int CARDS_TOP = 32;
    private static final int MARGIN = 6;

    private final ColorPicker accent = new ColorPicker(Device.current().settings().accent(), PRESETS);

    static int height() {
        return accentTop() + ColorPicker.HEIGHT + 2;
    }

    void render(GuiGraphics graphics) {
        PhoneSettings settings = Device.current().settings();
        Theme[] themes = Theme.values();
        PhoneDraw.text(graphics, themes[settings.theme()].title(), MARGIN, 21, AppArea.width() - 2 * MARGIN, Theme.text());
        for (int i = 0; i < themes.length; i++) {
            Area card = card(i);
            if (i == settings.theme()) {
                graphics.fill(card.x() - 1, card.y() - 1, card.x() + card.width() + 1, card.y() + card.height() + 1, Theme.text());
            }
            themes[i].drawSample(graphics, card, Theme.accent());
        }
        PhoneDraw.text(graphics, Component.translatable("phonecraft.settings.accent"), MARGIN, accentTop() - 11, AppArea.width() - 40, Theme.muted());
        graphics.fill(AppArea.width() - 32, accentTop() - 11, AppArea.width() - MARGIN, accentTop() - 3, 0xFF000000 | accent.color());
        accent.render(graphics, accentTop());
    }

    void mouseClicked(double x, double y) {
        PhoneSettings settings = Device.current().settings();
        for (int i = 0; i < PhoneSettings.THEMES; i++) {
            if (card(i).contains(x, y)) {
                RingtonePlayer.tap();
                Device.current().save(settings.withTheme(i));
            }
        }
        if (accent.clicked(x, y, accentTop())) {
            save();
        }
    }

    boolean mouseDragged(double moveX) {
        return accent.dragged(moveX);
    }

    /** The color is stored only now, and not at every step on the way. */
    void mouseReleased() {
        if (accent.released()) {
            save();
        }
    }

    private void save() {
        Device.current().save(Device.current().settings().withAccent(accent.color()));
    }

    // Places

    private static int columns() {
        return Math.min(PhoneSettings.THEMES, (AppArea.width() - 4) / (CARD_WIDTH + CARD_GAP));
    }

    private static Area card(int index) {
        int left = (AppArea.width() - columns() * (CARD_WIDTH + CARD_GAP) + CARD_GAP) / 2;
        return new Area(left + index % columns() * (CARD_WIDTH + CARD_GAP), CARDS_TOP + index / columns() * (CARD_HEIGHT + CARD_GAP),
                CARD_WIDTH, CARD_HEIGHT);
    }

    private static int accentTop() {
        return card(PhoneSettings.THEMES - 1).y() + CARD_HEIGHT + 16;
    }
}
