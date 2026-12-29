package com.phonecraft.client.app.notes;

import com.phonecraft.client.Area;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhoneDraw.Span;
import com.phonecraft.client.Theme;
import com.phonecraft.data.NoteBook;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringUtil;
import org.lwjgl.glfw.GLFW;

/** A sheet of paper with a cursor that can go anywhere in the text. */
final class NoteEditor {
    private static final int LINE = 10;
    private static final int PADDING = 5;

    private String text;
    private int cursor;
    private int firstLine;
    private boolean followCursor = true;

    NoteEditor(String text) {
        this.text = text;
        cursor = text.length();
    }

    String text() {
        return text;
    }

    /** Replaces the text by one from elsewhere. */
    void set(String value) {
        text = value;
        cursor = Math.min(cursor, text.length());
    }

    private void insert(String value) {
        String clean = StringUtil.filterText(value.replace("\t", "    "), true);
        int room = NoteBook.MAX_LENGTH - text.length();
        if (clean.length() > room) {
            clean = clean.substring(0, room > 0 && Character.isHighSurrogate(clean.charAt(room - 1)) ? room - 1 : room);
        }
        text = text.substring(0, cursor) + clean + text.substring(cursor);
        cursor += clean.length();
        followCursor = true;
    }

    private int step(int codePoints) {
        boolean atEnd = codePoints < 0 ? cursor == 0 : cursor == text.length();
        return atEnd ? cursor : text.offsetByCodePoints(cursor, codePoints);
    }

    private void remove(int from, int to) {
        text = text.substring(0, from) + text.substring(to);
        cursor = from;
    }

    void charTyped(char character) {
        if (StringUtil.isAllowedChatCharacter(character)) {
            insert(String.valueOf(character));
        }
    }

    void keyPressed(int key, Area area) {
        followCursor = true;
        List<Span> lines = lines(area);
        int line = lineOf(lines, cursor);
        switch (key) {
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> insert("\n");
            case GLFW.GLFW_KEY_BACKSPACE -> remove(step(-1), cursor);
            case GLFW.GLFW_KEY_DELETE -> remove(cursor, step(1));
            case GLFW.GLFW_KEY_LEFT -> cursor = step(-1);
            case GLFW.GLFW_KEY_RIGHT -> cursor = step(1);
            case GLFW.GLFW_KEY_UP -> cursor = line == 0 ? 0 : indexAt(lines.get(line - 1), cursorX(lines.get(line)));
            case GLFW.GLFW_KEY_DOWN -> cursor = line == lines.size() - 1 ? text.length() : indexAt(lines.get(line + 1), cursorX(lines.get(line)));
            case GLFW.GLFW_KEY_HOME -> cursor = lines.get(line).start();
            case GLFW.GLFW_KEY_END -> cursor = lastIndex(lines.get(line));
            default -> {
                if (Screen.isPaste(key)) {
                    insert(Minecraft.getInstance().keyboardHandler.getClipboard());
                }
            }
        }
    }

    void clicked(double x, double y, Area area) {
        List<Span> lines = lines(area);
        int line = firstLine + (int) Math.floor((y - area.y() - PADDING) / LINE);
        cursor = line >= lines.size() ? text.length() : indexAt(lines.get(Math.max(0, line)), (int) x - area.x() - PADDING + 2);
    }

    void scrolled(double amount, Area area) {
        followCursor = false;
        firstLine = Math.clamp(firstLine - (int) Math.signum(amount) * 2L, 0, Math.max(0, lines(area).size() - visibleLines(area)));
    }

    // Lines

    private List<Span> lines(Area area) {
        return PhoneDraw.spans(text, area.width() - PADDING * 2 - 1);
    }

    private static int visibleLines(Area area) {
        return (area.height() - PADDING * 2) / LINE;
    }

    private static int lineOf(List<Span> lines, int index) {
        int line = lines.size() - 1;
        while (line > 0 && lines.get(line).start() > index) {
            line--;
        }
        return line;
    }

    /** The last place in a line for the cursor, which is before the line break or the space it was split at. */
    private int lastIndex(Span line) {
        boolean split = line.end() > line.start() && line.end() <= text.length()
                && (text.charAt(line.end() - 1) == '\n' || text.charAt(line.end() - 1) == ' ' && line.end() < text.length());
        return split ? line.end() - 1 : line.end();
    }

    private int indexAt(Span line, int x) {
        return Math.min(lastIndex(line), line.start() + PhoneDraw.indexAt(text.substring(line.start(), line.end()), x));
    }

    private int cursorX(Span line) {
        return PhoneDraw.width(Component.literal(text.substring(line.start(), cursor)));
    }

    void render(GuiGraphics graphics, Area area, boolean canEdit) {
        List<Span> lines = lines(area);
        int visible = visibleLines(area);
        int cursorLine = lineOf(lines, cursor);
        if (followCursor) {
            firstLine = Math.clamp(firstLine, cursorLine - visible + 1, cursorLine);
        }
        firstLine = Math.clamp(firstLine, 0, Math.max(0, lines.size() - visible));
        PhoneDraw.panel(graphics, area.x(), area.y(), area.width(), area.height(), Theme.field(), Theme.edge());
        int x = area.x() + PADDING;
        if (text.isEmpty()) {
            PhoneDraw.text(graphics, Component.translatable("phonecraft.notes.hint"), x + 2, area.y() + PADDING, area.width() - 12, Theme.faint());
        }
        for (int i = firstLine; i < Math.min(lines.size(), firstLine + visible); i++) {
            Span line = lines.get(i);
            int y = area.y() + PADDING + (i - firstLine) * LINE;
            String shown = text.substring(line.start(), line.end()).stripTrailing();
            PhoneDraw.text(graphics, Component.literal(shown), x, y, area.width(), Theme.text());
            if (canEdit && i == cursorLine && System.currentTimeMillis() / 500 % 2 == 0) {
                int cursorX = x + cursorX(line) - (cursor == line.start() ? 1 : 0);
                graphics.fill(cursorX, y - 1, cursorX + 1, y + 8, Theme.text());
            }
        }
    }
}
