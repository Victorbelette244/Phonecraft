package com.phonecraft.client.laptop;

import com.phonecraft.PhoneItem;
import com.phonecraft.client.Area;
import com.phonecraft.client.Device;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhoneTextField;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.client.app.PhoneApp;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** The menu with all apps of a laptop, which can be searched by typing, and the button that switches it off. */
final class StartMenu {
    private static final int WIDTH = 206;
    private static final int COLUMNS = 2;
    private static final int ROWS = 9;
    private static final int ROW = 20;
    private static final int LIST_TOP = 24;
    private static final int FOOTER = 20;
    private static final int HEIGHT = LIST_TOP + ROWS * ROW + 2 + FOOTER;
    private static final int ICON = 16;

    private final PhoneTextField search = new PhoneTextField(30, false, Component.translatable("phonecraft.laptop.search"));
    private final Supplier<List<PhoneApp>> all;
    private final Consumer<PhoneApp> open;
    private final Runnable shutDown;
    private final Area area;
    private int scroll;

    StartMenu(int deskHeight, Supplier<List<PhoneApp>> all, Consumer<PhoneApp> open, Runnable shutDown) {
        this.all = all;
        this.open = open;
        this.shutDown = shutDown;
        area = new Area(2, deskHeight - HEIGHT - 2, WIDTH, HEIGHT);
    }

    boolean contains(double x, double y) {
        return area.contains(x, y);
    }

    /** Those that start with what was typed come first. */
    private List<PhoneApp> found() {
        String wanted = search.text().strip().toLowerCase(Locale.ROOT);
        return all.get().stream().filter(app -> app.title().getString().toLowerCase(Locale.ROOT).contains(wanted))
                .sorted(Comparator.comparing(app -> !app.title().getString().toLowerCase(Locale.ROOT).startsWith(wanted))).toList();
    }

    private static int maxScroll(List<PhoneApp> apps) {
        return Math.max(0, Math.ceilDiv(apps.size(), COLUMNS) - ROWS);
    }

    private Area cell(int index) {
        int width = (WIDTH - 12) / COLUMNS;
        return new Area(area.x() + 4 + index % COLUMNS * width, area.y() + LIST_TOP + (index / COLUMNS - scroll) * ROW, width - 2, ROW - 2);
    }

    private Area shutDownArea() {
        Component label = Component.translatable("phonecraft.laptop.shut_down");
        int width = PhoneDraw.width(label) + 12;
        return new Area(area.x() + WIDTH - 4 - width, area.y() + HEIGHT - FOOTER + 2, width, 15);
    }

    void render(GuiGraphics graphics, int mouseX, int mouseY) {
        int right = area.x() + WIDTH;
        int bottom = area.y() + HEIGHT;
        graphics.fill(area.x() - 1, area.y() - 1, right + 1, bottom + 1, Theme.accentShade());
        graphics.fill(area.x(), area.y(), right, bottom, Theme.background());
        search.render(graphics, new Area(area.x() + 4, area.y() + 4, WIDTH - 8, 16));
        List<PhoneApp> apps = found();
        scroll = Math.clamp(scroll, 0, maxScroll(apps));
        for (int i = scroll * COLUMNS; i < Math.min(apps.size(), (scroll + ROWS) * COLUMNS); i++) {
            Area cell = cell(i);
            // Enter opens the first one that was found.
            if (cell.contains(mouseX, mouseY) || i == 0 && !search.text().isEmpty()) {
                PhoneDraw.panel(graphics, cell.x(), cell.y(), cell.width(), cell.height(), Theme.hover(), Theme.hover());
            }
            graphics.blit(apps.get(i).icon(), cell.x() + 2, cell.y() + 1, 0, 0, ICON, ICON, ICON, ICON);
            PhoneDraw.text(graphics, apps.get(i).title(), cell.x() + 22, cell.y() + 5, cell.width() - 24, Theme.text());
        }
        if (apps.isEmpty()) {
            PhoneDraw.centered(graphics, Component.translatable("phonecraft.laptop.nothing"), area.x() + WIDTH / 2, area.y() + LIST_TOP + 20, WIDTH, Theme.muted(), false);
        }
        if (maxScroll(apps) > 0) {
            int track = ROWS * ROW - 2;
            int length = track * ROWS / (ROWS + maxScroll(apps));
            int top = area.y() + LIST_TOP + (track - length) * scroll / maxScroll(apps);
            graphics.fill(right - 4, top, right - 2, top + length, Theme.faint());
        }
        graphics.fill(area.x(), bottom - FOOTER, right, bottom - FOOTER + 1, Theme.edge());
        Device.current().number().ifPresent(number ->
                PhoneDraw.text(graphics, Component.literal(PhoneItem.format(number)), area.x() + 6, bottom - FOOTER + 6, 90, Theme.muted()));
        PhoneDraw.button(graphics, shutDownArea(), Component.translatable("phonecraft.laptop.shut_down"), mouseX, mouseY);
    }

    /** Returns whether the menu closes now. */
    boolean mouseClicked(double x, double y) {
        if (shutDownArea().contains(x, y)) {
            RingtonePlayer.tap();
            shutDown.run();
            return true;
        }
        List<PhoneApp> apps = found();
        for (int i = scroll * COLUMNS; i < Math.min(apps.size(), (scroll + ROWS) * COLUMNS); i++) {
            if (cell(i).contains(x, y)) {
                open.accept(apps.get(i));
                return true;
            }
        }
        return false;
    }

    void mouseScrolled(double amount) {
        scroll = Math.clamp(scroll - (int) Math.signum(amount), 0, maxScroll(found()));
    }

    /** Returns whether the menu closes now. */
    boolean keyPressed(int key) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            List<PhoneApp> apps = found();
            if (!apps.isEmpty()) {
                open.accept(apps.getFirst());
                return true;
            }
        }
        search.keyPressed(key);
        return false;
    }

    void charTyped(char character) {
        search.charTyped(character);
        scroll = 0;
    }
}
