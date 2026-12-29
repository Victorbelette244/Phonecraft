package com.phonecraft.client;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.StringUtil;
import org.lwjgl.glfw.GLFW;

/** A text box. Typing always goes to its end, and the end is what shows of a text that is too long. */
public final class PhoneTextField {
    private final int maxLength;
    private final boolean digitsOnly;
    private final Component hint;
    private String text = "";

    public PhoneTextField(int maxLength, boolean digitsOnly, Component hint) {
        this.maxLength = maxLength;
        this.digitsOnly = digitsOnly;
        this.hint = hint;
    }

    public String text() {
        return text;
    }

    public Component hint() {
        return hint;
    }

    public void set(String value) {
        text = "";
        insert(value);
    }

    public void insert(String value) {
        String clean = digitsOnly ? value.replaceAll("[^0-9]", "") : StringUtil.filterText(value);
        text = StringUtil.truncateStringIfNecessary(text + clean, maxLength, false);
    }

    public void backspace() {
        if (!text.isEmpty()) {
            text = text.substring(0, text.offsetByCodePoints(text.length(), -1));
        }
    }

    public boolean charTyped(char character) {
        if (!StringUtil.isAllowedChatCharacter(character)) {
            return false;
        }
        insert(String.valueOf(character));
        return true;
    }

    public boolean keyPressed(int key) {
        if (key == GLFW.GLFW_KEY_BACKSPACE) {
            backspace();
            return true;
        }
        if (Screen.isPaste(key)) {
            insert(Minecraft.getInstance().keyboardHandler.getClipboard());
            return true;
        }
        return false;
    }

    /** Draws the text over several lines, the end of it if there are too many. */
    public void renderWrapped(GuiGraphics graphics, Area area) {
        PhoneDraw.panel(graphics, area.x(), area.y(), area.width(), area.height(), Theme.field(), Theme.edge());
        boolean empty = text.isEmpty();
        boolean cursor = !empty && System.currentTimeMillis() / 500 % 2 == 0;
        List<FormattedCharSequence> lines = PhoneDraw.wrap(empty ? hint.getString() : text + (cursor ? "_" : ""), area.width() - 11);
        int visible = (area.height() - 10) / 10;
        int first = Math.max(0, lines.size() - visible);
        for (int i = first; i < lines.size(); i++) {
            PhoneDraw.line(graphics, lines.get(i), area.x() + 5, area.y() + 5 + (i - first) * 10, empty ? Theme.faint() : Theme.text());
        }
    }

    public void render(GuiGraphics graphics, Area area) {
        render(graphics, area, true);
    }

    /** Only the box that typing goes to shows a cursor. */
    public void render(GuiGraphics graphics, Area area, boolean focused) {
        PhoneDraw.panel(graphics, area.x(), area.y(), area.width(), area.height(), Theme.field(), Theme.edge());
        int room = area.width() - 12;
        int y = area.y() + (area.height() - 9) / 2;
        if (text.isEmpty()) {
            PhoneDraw.text(graphics, hint, area.x() + 5, y, room, Theme.faint());
            return;
        }
        String visible = text;
        while (PhoneDraw.width(Component.literal(visible)) > room) {
            visible = visible.substring(visible.offsetByCodePoints(0, 1));
        }
        PhoneDraw.text(graphics, Component.literal(visible), area.x() + 5, y, room + 1, Theme.text());
        if (focused && System.currentTimeMillis() / 500 % 2 == 0) {
            int x = area.x() + 5 + PhoneDraw.width(Component.literal(visible)) + 1;
            graphics.fill(x, y, x + 1, y + 8, Theme.text());
        }
    }
}
