package com.phonecraft.client.laptop;

import com.phonecraft.client.Area;
import com.phonecraft.client.Device;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhoneUi;
import com.phonecraft.client.PhoneUi.Clip;
import com.phonecraft.client.Theme;
import com.phonecraft.client.app.AppView;
import com.phonecraft.client.app.PhoneApp;
import com.phonecraft.client.app.browser.BrowserApp;
import com.phonecraft.client.app.gallery.GalleryApp;
import com.phonecraft.client.app.lua.LuaAppView;
import com.phonecraft.client.app.photos.PhotosApp;
import com.phonecraft.laptop.WindowBox;
import com.phonecraft.laptop.WindowBox.Snap;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.gui.GuiGraphics;

/** A window on a laptop's desktop: an app, with a frame around it. */
final class LaptopWindow {
    private static final int BUTTON = 12;
    private static final int ICON = 16;
    private static final int RED = 0xFFE0485A;

    /** What is in the title bar at a place. */
    enum Part { BACK, MINIMIZE, MAXIMIZE, CLOSE, TITLE, CONTENT }

    final PhoneApp app;
    final PhoneUi ui;
    WindowBox box;
    boolean minimized;
    /** The keys that are held down in it. */
    private final Set<Integer> keys = new HashSet<>();

    LaptopWindow(Device laptop, PhoneApp app) {
        this.app = app;
        ui = new PhoneUi(new WindowDevice(laptop), WindowBox.MIN_WIDTH - 2 * WindowBox.BORDER, WindowBox.MIN_HEIGHT - WindowBox.TITLE - WindowBox.BORDER);
    }

    /** Opens it at a size that suits its app. Each next window is a little further down. */
    void place(int deskWidth, int deskHeight, int index) {
        AppView view = ui.openApp();
        int width = 156;
        int height = WindowBox.MIN_HEIGHT + 10;
        if (view instanceof BrowserApp || isGame(view)) {
            width = 330;
            height = 216;
        } else if (view instanceof PhotosApp || view instanceof GalleryApp) {
            width = 240;
        } else if (view instanceof LuaAppView lua) {
            width = lua.canBeSideways() ? 230 : WindowBox.MIN_WIDTH;
            height = lua.canBeSideways() ? height : WindowBox.MIN_HEIGHT;
        }
        int step = index % 5;
        box = new WindowBox(deskWidth, deskHeight, (deskWidth - width) / 2 - 40 + step * 28, 6 + step * 12, width, height);
        fit();
    }

    private static boolean isGame(AppView view) {
        return view.getClass().getPackageName().endsWith(".game");
    }

    /** Gives the app the room that the window has now. */
    void fit() {
        ui.resize(box.contentWidth(), box.contentHeight());
    }

    /** Apps that start again, or load for a while, when their size changes only do so once the mouse lets go. */
    boolean isSlowToResize() {
        return ui.openApp() instanceof LuaAppView || ui.openApp() instanceof BrowserApp;
    }

    /** What part of the server's answers the open page needs for itself, or null. Two pages with the same one would get in each other's way. */
    Object topic() {
        AppView view = ui.openApp();
        if (view == null || view instanceof LuaAppView) {
            return null;
        }
        String topic = view.getClass().getPackageName();
        return topic.endsWith(".lua") ? view.getClass() : topic;
    }

    // Drawing

    private Area button(int fromRight) {
        return new Area(box.x() + box.width() - WindowBox.BORDER - (fromRight + 1) * BUTTON, box.y() + 1, BUTTON, WindowBox.TITLE - 2);
    }

    private Area backButton() {
        return new Area(box.x() + 1, box.y() + 1, BUTTON, WindowBox.TITLE - 2);
    }

    /** The clip is that of the whole desktop. The mouse is nowhere unless it is on this window. */
    void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick, Clip clip, boolean focused) {
        int x = box.x();
        int y = box.y();
        int right = x + box.width();
        int bottom = y + box.height();
        if (box.snapped() != Snap.FULL) {
            graphics.fill(x + 2, bottom, right + 2, bottom + 2, 0x50000000);
            graphics.fill(right, y + 2, right + 2, bottom, 0x50000000);
        }
        int bar = focused ? Theme.accent() : Theme.surface();
        int onBar = focused ? Theme.onAccent() : Theme.muted();
        graphics.fill(x, y, right, bottom, focused ? Theme.accentShade() : Theme.shade());
        graphics.fill(x + 1, y + 1, right - 1, y + WindowBox.TITLE - 1, bar);

        Area back = backButton();
        if (back.contains(mouseX, mouseY)) {
            graphics.fill(back.x(), back.y(), back.x() + back.width(), back.y() + back.height(), 0x40FFFFFF);
        }
        for (int i = 0; i < 4; i++) {
            graphics.fill(back.x() + 4 + i, back.y() + 5 - i, back.x() + 5 + i, back.y() + 6 + i, onBar);
        }
        graphics.blit(app.icon(), x + BUTTON + 2, y + 2, 9, 9, 0, 0, ICON, ICON, ICON, ICON);
        PhoneDraw.text(graphics, app.title(), x + BUTTON + 14, y + 3, box.width() - 4 * BUTTON - 18, onBar);
        renderButtons(graphics, mouseX, mouseY, onBar);

        Clip inside = clip == null ? null : new Clip(clip.x() + (int) Math.round(box.contentX() * clip.scale()),
                clip.y() + (int) Math.round(box.contentY() * clip.scale()), clip.scale(), clip.surfaceHeight());
        graphics.fill(box.contentX(), box.contentY(), right - WindowBox.BORDER, bottom - WindowBox.BORDER, Theme.background());
        graphics.pose().pushPose();
        graphics.pose().translate(box.contentX(), box.contentY(), 0);
        ui.render(graphics, mouseX == PhoneUi.NOWHERE ? mouseX : mouseX - box.contentX(), mouseY == PhoneUi.NOWHERE ? mouseY : mouseY - box.contentY(), partialTick, inside);
        graphics.pose().popPose();
    }

    private void renderButtons(GuiGraphics graphics, int mouseX, int mouseY, int color) {
        for (int i = 0; i < 3; i++) {
            Area area = button(i);
            boolean hovered = area.contains(mouseX, mouseY);
            if (hovered) {
                graphics.fill(area.x(), area.y(), area.x() + area.width(), area.y() + area.height(), i == 0 ? RED : 0x40FFFFFF);
            }
            int left = area.x() + 3;
            int top = area.y() + 3;
            if (i == 0) {
                for (int step = 0; step < 6; step++) {
                    graphics.fill(left + step, top + step, left + step + 1, top + step + 1, hovered ? 0xFFFFFFFF : color);
                    graphics.fill(left + 5 - step, top + step, left + 6 - step, top + step + 1, hovered ? 0xFFFFFFFF : color);
                }
            } else if (i == 1 && box.snapped() == Snap.NONE) {
                graphics.renderOutline(left, top, 6, 6, color);
                graphics.fill(left, top, left + 6, top + 2, color);
            } else if (i == 1) {
                graphics.renderOutline(left, top + 2, 5, 4, color);
                graphics.fill(left + 2, top, left + 7, top + 1, color);
                graphics.fill(left + 6, top, left + 7, top + 4, color);
            } else {
                graphics.fill(left, top + 4, left + 6, top + 6, color);
            }
        }
    }

    // Input

    Part partAt(double x, double y) {
        if (y >= box.contentY()) {
            return Part.CONTENT;
        }
        return backButton().contains(x, y) ? Part.BACK : button(0).contains(x, y) ? Part.CLOSE : button(1).contains(x, y) ? Part.MAXIMIZE
                : button(2).contains(x, y) ? Part.MINIMIZE : Part.TITLE;
    }

    boolean keyPressed(int key, int scanCode, int modifiers) {
        keys.add(key);
        return ui.keyPressed(key, scanCode, modifiers);
    }

    void keyReleased(int key, int scanCode, int modifiers) {
        keys.remove(key);
        ui.keyReleased(key, scanCode, modifiers);
    }

    /** Another window gets the keyboard now. */
    void blur() {
        Set.copyOf(keys).forEach(key -> ui.keyReleased(key, 0, 0));
        keys.clear();
    }
}
