package com.phonecraft.client.laptop;

import com.mojang.blaze3d.systems.RenderSystem;
import com.phonecraft.PhoneCraft;
import com.phonecraft.client.Area;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.Device;
import com.phonecraft.client.DeviceUi;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhoneUi;
import com.phonecraft.client.PhoneUi.Clip;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.client.Wallpaper;
import com.phonecraft.client.app.PhoneApp;
import com.phonecraft.client.app.browser.BrowserApp;
import com.phonecraft.client.call.CallBar;
import com.phonecraft.client.call.CallView;
import com.phonecraft.laptop.WindowBox;
import com.phonecraft.laptop.WindowBox.Snap;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;

/**
 * The interface of a laptop, or of a television that is set to it: a desktop with icons, windows that can be moved and resized, and a bar at the bottom. Every app
 * of a phone runs in a window, as if that was the display of a phone.
 */
public final class LaptopUi implements DeviceUi {
    private static final int TASKBAR = 20;
    private static final int START = 24;
    private static final int CLOCK = 38;
    private static final int TASK = 78;
    private static final int CELL_WIDTH = 46;
    private static final int CELL_HEIGHT = 43;
    private static final int ICON = 16;
    private static final int MAX_WINDOWS = 10;
    private static final int CALL_WIDTH = 160;
    private static final int MENU_WIDTH = 104;
    private static final int MENU_ROW = 14;
    private static final int CURSOR_DEPTH = 500;
    private static final long DOUBLE_CLICK_MILLIS = 450;
    /** How far a window that fills a part of the desktop has to be dragged before it comes loose. */
    private static final int TEAR = 4;
    private static final PhoneApp MOUSE = new PhoneApp(PhoneCraft.id("mouse"), Component.translatable("phonecraft.app.mouse"),
            PhoneCraft.id("textures/app/mouse.png"), ui -> ui.show(new CursorPage()), () -> 0, false);
    private static final PhoneApp CALL = new PhoneApp(PhoneCraft.id("call"), Component.translatable("phonecraft.app.phone"),
            PhoneCraft.id("textures/app/phone.png"), ui -> ui.show(new CallView(ui)), () -> 0, false);

    private enum Drag { NONE, WINDOW, EDGE, CONTENT }

    private final Device device;
    /** What the bar about a call is drawn on, which is as wide as its device. */
    private final WindowDevice callDevice;
    private final Runnable onShutDown;
    private int width;
    private int height;
    private boolean loaded;
    private UUID shownCall;
    /** From the back to the front. */
    private final List<LaptopWindow> windows = new ArrayList<>();
    /** In the order in which they were opened, as on the bar. */
    private final List<LaptopWindow> tasks = new ArrayList<>();
    private int opened;
    private StartMenu startMenu;
    /** Where the menu of the desktop is, or null. */
    private Area deskMenu;
    private ResourceLocation selected;

    // The mouse
    private double mouseX = PhoneUi.NOWHERE;
    private double mouseY = PhoneUi.NOWHERE;
    private boolean cursorShown;
    private boolean caught;
    private Drag drag = Drag.NONE;
    private LaptopWindow dragged;
    private double grabX;
    private double grabY;
    private int edgeX;
    private int edgeY;
    /** The size that a window gets when the mouse lets go, for one that does not follow the mouse, or null. */
    private WindowBox outline;
    private Object lastClicked;
    private long lastClick;

    public LaptopUi(Device device, int width, int height, Runnable onShutDown) {
        this.device = device;
        this.width = width;
        this.height = height;
        this.onShutDown = onShutDown;
        callDevice = new WindowDevice(device);
        callDevice.setAppSize(CALL_WIDTH, TASKBAR);
    }

    @Override
    public int width() {
        return width;
    }

    @Override
    public int height() {
        return height;
    }

    /** A television gets another display when it is built larger. */
    @Override
    public void resize(int newWidth, int newHeight) {
        if (newWidth == width && newHeight == height) {
            return;
        }
        width = newWidth;
        height = newHeight;
        startMenu = null;
        deskMenu = null;
        drag = Drag.NONE;
        dragged = null;
        outline = null;
        device.run(() -> windows.forEach(window -> {
            window.box.resizeDesk(width, deskHeight());
            window.fit();
        }));
    }

    private int deskHeight() {
        return height - TASKBAR;
    }

    /** The window that gets the keyboard: the one in front, or null. */
    private LaptopWindow focused() {
        for (int i = windows.size() - 1; i >= 0; i--) {
            if (!windows.get(i).minimized) {
                return windows.get(i);
            }
        }
        return null;
    }

    private List<PhoneApp> apps() {
        List<PhoneApp> apps = PhoneUi.installedApps(device);
        apps.add(MOUSE);
        return apps;
    }

    // Windows

    private void open(PhoneApp app) {
        RingtonePlayer.tap();
        for (LaptopWindow window : windows) {
            if (window.app.id().equals(app.id())) {
                focus(window);
                return;
            }
        }
        if (windows.size() >= MAX_WINDOWS) {
            ClientPhone.showNotice(Component.translatable("phonecraft.laptop.too_many"));
            return;
        }
        LaptopWindow window = new LaptopWindow(device, app);
        app.launch().accept(window.ui);
        if (window.ui.isHome()) {
            return; // The app only did something, without a page of its own.
        }
        window.place(width, deskHeight(), opened++);
        tasks.add(window);
        windows.add(window);
        focus(window);
    }

    private void focus(LaptopWindow window) {
        LaptopWindow before = focused();
        window.minimized = false;
        windows.remove(window);
        windows.add(window);
        if (before != null && before != window) {
            before.blur();
        }
    }

    private void minimize(LaptopWindow window) {
        window.blur();
        window.minimized = true;
        letGo(window);
    }

    private void close(LaptopWindow window) {
        window.ui.closeApp();
        remove(window);
    }

    private void remove(LaptopWindow window) {
        windows.remove(window);
        tasks.remove(window);
        letGo(window);
    }

    private void letGo(LaptopWindow window) {
        if (dragged == window) {
            dragged = null;
            drag = Drag.NONE;
            outline = null;
        }
    }

    @Override
    public void closeApp() {
        device.run(() -> List.copyOf(windows).forEach(this::close));
    }

    /** A page can close its window, or go to a page that is open in another one. */
    private void tidy() {
        for (LaptopWindow window : List.copyOf(windows)) {
            if (window.ui.isHome()) {
                remove(window);
            }
        }
        for (int i = windows.size() - 1; i > 0; i--) {
            Object topic = windows.get(i).topic();
            for (int j = i - 1; j >= 0 && topic != null; j--) {
                if (topic.equals(windows.get(j).topic())) {
                    close(windows.get(j));
                    i--;
                }
            }
        }
    }

    @Override
    public void tick() {
        device.run(() -> {
            if (!loaded) {
                device.number().ifPresent(number -> {
                    loaded = true;
                    ClientPhone.use(number);
                });
            }
            UUID call = CallView.toShow(shownCall, true);
            if (call != null) {
                shownCall = call;
                showCall();
            }
            List.copyOf(windows).forEach(window -> window.ui.tick());
            tidy();
        });
    }

    private boolean isCallOpen() {
        return windows.stream().anyMatch(window -> window.ui.openApp() instanceof CallView && !window.minimized);
    }

    private void showCall() {
        for (LaptopWindow window : windows) {
            if (window.ui.openApp() instanceof CallView) {
                focus(window);
                return;
            }
        }
        open(CALL);
    }

    // Drawing

    /** Where the mouse is, to the smallest part of a unit, and whether to draw it. */
    public void point(double x, double y, boolean shown) {
        if (drag == Drag.NONE) {
            mouseX = x;
            mouseY = y;
        }
        cursorShown = shown;
    }

    /** What is drawn next is in front of everything that was drawn before, also of items, which stick out of the page. */
    private static void nextLayer(GuiGraphics graphics) {
        graphics.flush();
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
    }

    @Override
    public void render(GuiGraphics graphics, int pointX, int pointY, float partialTick, Clip clip) {
        device.run(() -> {
            boolean inMenu = startMenu != null && startMenu.contains(pointX, pointY) || deskMenu != null && deskMenu.contains(pointX, pointY);
            LaptopWindow under = inMenu || pointY >= deskHeight() || drag == Drag.WINDOW || drag == Drag.EDGE ? null : windowAt(pointX, pointY);
            Wallpaper.draw(graphics, device.settings(), width, height);
            renderIcons(graphics, under == null && !inMenu && drag == Drag.NONE, pointX, pointY);
            LaptopWindow front = focused();
            for (LaptopWindow window : List.copyOf(windows)) {
                if (window.minimized) {
                    continue;
                }
                if (window == dragged && drag == Drag.WINDOW) {
                    renderSnap(graphics);
                }
                nextLayer(graphics);
                window.render(graphics, window == under ? pointX : PhoneUi.NOWHERE, window == under ? pointY : PhoneUi.NOWHERE, partialTick, clip, window == front);
            }
            nextLayer(graphics);
            if (outline != null) {
                graphics.renderOutline(outline.x(), outline.y(), outline.width(), outline.height(), 0xFFFFFFFF);
                graphics.renderOutline(outline.x() + 1, outline.y() + 1, outline.width() - 2, outline.height() - 2, Theme.accent());
            }
            renderTaskbar(graphics, pointX, pointY);
            if (!isCallOpen()) {
                graphics.pose().pushPose();
                graphics.pose().translate(callX(), 4, 0);
                callDevice.run(() -> CallBar.render(graphics, pointX - callX(), pointY - 4));
                graphics.pose().popPose();
            }
            if (startMenu != null) {
                nextLayer(graphics);
                startMenu.render(graphics, pointX, pointY);
            }
            if (deskMenu != null) {
                nextLayer(graphics);
                renderDeskMenu(graphics, pointX, pointY);
            }
            nextLayer(graphics);
            renderNotice(graphics);
            if (cursorShown && !caught && (drag != Drag.NONE || pointX >= 0 && pointY >= 0 && pointX < width && pointY < height)) {
                graphics.flush();
                graphics.pose().pushPose();
                graphics.pose().translate(0, 0, CURSOR_DEPTH);
                cursor(pointX, pointY, inMenu ? null : under).draw(graphics, Math.clamp(mouseX, 0, width - 1), Math.clamp(mouseY, 0, height - 1), device.settings());
                graphics.pose().popPose();
            }
            graphics.flush();
        });
    }

    private Cursor cursor(int x, int y, LaptopWindow under) {
        if (drag == Drag.WINDOW) {
            return Cursor.MOVE;
        }
        int[] edges = drag == Drag.EDGE ? new int[] {edgeX, edgeY} : startMenu != null || deskMenu != null || y >= deskHeight() ? new int[2] : edgesAt(x, y);
        if (edges[0] != 0 || edges[1] != 0) {
            return edges[1] == 0 ? Cursor.WIDTH : edges[0] == 0 ? Cursor.HEIGHT : edges[0] == edges[1] ? Cursor.DIAGONAL : Cursor.OTHER_DIAGONAL;
        }
        if (under != null && under.ui.openApp() instanceof BrowserApp browser && under.partAt(x, y) == LaptopWindow.Part.CONTENT) {
            return switch (browser.cursorAt(x - under.box.contentX(), y - under.box.contentY())) {
                case HAND -> Cursor.HAND;
                case TEXT -> Cursor.TEXT;
                case ARROW -> Cursor.ARROW;
            };
        }
        return Cursor.ARROW;
    }

    private Area icon(int index) {
        int rows = deskHeight() / CELL_HEIGHT;
        return new Area(2 + index / rows * CELL_WIDTH, 4 + index % rows * CELL_HEIGHT, CELL_WIDTH, CELL_HEIGHT);
    }

    private void renderIcons(GuiGraphics graphics, boolean pointed, int x, int y) {
        List<PhoneApp> apps = apps();
        for (int i = 0; i < apps.size() && icon(i).x() + CELL_WIDTH <= width; i++) {
            PhoneApp app = apps.get(i);
            Area cell = icon(i);
            boolean isSelected = app.id().equals(selected);
            if (isSelected || pointed && cell.contains(x, y)) {
                PhoneDraw.panel(graphics, cell.x() + 1, cell.y() - 2, cell.width() - 2, cell.height() - 1, isSelected ? 0x70FFFFFF : 0x38FFFFFF, isSelected ? 0x70FFFFFF : 0x38FFFFFF);
            }
            int iconX = cell.x() + (cell.width() - ICON * 2) / 2;
            // A little darker behind it, for light wallpapers.
            graphics.fill(cell.x() + 3, cell.y() + ICON * 2 - 1, cell.x() + cell.width() - 3, cell.y() + ICON * 2 + 8, 0x40000000);
            graphics.blit(app.icon(), iconX, cell.y() - 1, ICON * 2, ICON * 2, 0, 0, ICON, ICON, ICON, ICON);
            PhoneDraw.centered(graphics, app.title(), cell.x() + cell.width() / 2, cell.y() + ICON * 2 - 1, cell.width() - 6, 0xFFFFFFFF, true);
            int badge = app.badge().getAsInt();
            if (badge > 0) {
                PhoneDraw.badge(graphics, iconX + ICON * 2 + 3, cell.y() - 3, badge);
            }
        }
    }

    /** Where the window would go if the mouse let go now. */
    private void renderSnap(GuiGraphics graphics) {
        Snap snap = WindowBox.snapAt(mouseX, mouseY, width);
        if (snap != Snap.NONE) {
            nextLayer(graphics);
            int left = snap == Snap.RIGHT ? width / 2 : 0;
            int right = snap == Snap.LEFT ? width / 2 : width;
            graphics.fill(left + 3, 3, right - 3, deskHeight() - 3, 0x60FFFFFF);
            graphics.renderOutline(left + 3, 3, right - left - 6, deskHeight() - 6, Theme.accent());
        }
    }

    private int taskWidth() {
        return tasks.isEmpty() ? TASK : Math.min(TASK, (width - START - CLOCK - 8) / tasks.size());
    }

    private Area task(int index) {
        return new Area(START + 4 + index * taskWidth(), deskHeight() + 2, taskWidth() - 2, TASKBAR - 4);
    }

    private void renderTaskbar(GuiGraphics graphics, int x, int y) {
        int top = deskHeight();
        graphics.fill(0, top, width, height, 0xF0171B27);
        graphics.fill(0, top, width, top + 1, 0xFF38415A);
        boolean onStart = x >= 0 && x < START && y >= top && y < height;
        if (onStart || startMenu != null) {
            graphics.fill(1, top + 2, START - 1, height - 1, startMenu != null ? 0x50FFFFFF : 0x28FFFFFF);
        }
        // A little phone.
        int accent = !Theme.isLight(Theme.accent()) ? Theme.mix(Theme.accent(), 0xFFFFFFFF, 0.35) : Theme.accent();
        PhoneDraw.panel(graphics, 7, top + 3, 10, 15, 0xFFE8ECF5, 0xFF9AA5BD);
        graphics.fill(9, top + 5, 15, top + 13, accent);
        graphics.fill(11, top + 14, 13, top + 16, 0xFF5C667C);
        LaptopWindow front = focused();
        for (int i = 0; i < tasks.size(); i++) {
            LaptopWindow window = tasks.get(i);
            Area area = task(i);
            int right = area.x() + area.width();
            graphics.fill(area.x(), area.y(), right, area.y() + area.height(), window == front ? 0x48FFFFFF : area.contains(x, y) ? 0x30FFFFFF : 0x14FFFFFF);
            graphics.fill(area.x(), area.y() + area.height() - 1, right, area.y() + area.height(), window == front ? accent : window.minimized ? 0x30FFFFFF : 0x80FFFFFF);
            graphics.blit(window.app.icon(), area.x() + 3, area.y() + 2, 11, 11, 0, 0, ICON, ICON, ICON, ICON);
            PhoneDraw.text(graphics, window.app.title(), area.x() + 17, area.y() + 4, area.width() - 19, 0xFFFFFFFF);
        }
        Component clock = PhoneDraw.clock(PhoneUi.dayTime());
        Component day = PhoneDraw.day(PhoneUi.dayTime());
        PhoneDraw.text(graphics, clock, width - 4 - PhoneDraw.width(clock), top + 2, CLOCK, 0xFFFFFFFF);
        PhoneDraw.text(graphics, day, width - 4 - Math.min(CLOCK, PhoneDraw.width(day)), top + 11, CLOCK, 0xFFB9C0D0);
    }

    private static final List<String> DESK_MENU = List.of("phonecraft.app.settings", "phonecraft.app.mouse", "phonecraft.laptop.show_desktop", "phonecraft.laptop.close_all");

    private void renderDeskMenu(GuiGraphics graphics, int x, int y) {
        graphics.fill(deskMenu.x() - 1, deskMenu.y() - 1, deskMenu.x() + deskMenu.width() + 1, deskMenu.y() + deskMenu.height() + 1, Theme.accentShade());
        graphics.fill(deskMenu.x(), deskMenu.y(), deskMenu.x() + deskMenu.width(), deskMenu.y() + deskMenu.height(), Theme.background());
        for (int i = 0; i < DESK_MENU.size(); i++) {
            Area row = new Area(deskMenu.x(), deskMenu.y() + i * MENU_ROW, deskMenu.width(), MENU_ROW);
            if (row.contains(x, y)) {
                graphics.fill(row.x(), row.y(), row.x() + row.width(), row.y() + row.height(), Theme.hover());
            }
            PhoneDraw.text(graphics, Component.translatable(DESK_MENU.get(i)), row.x() + 5, row.y() + 3, row.width() - 8, Theme.text());
        }
    }

    private void renderNotice(GuiGraphics graphics) {
        Component notice = ClientPhone.notice();
        if (notice.getString().isEmpty()) {
            return;
        }
        List<FormattedCharSequence> lines = PhoneDraw.wrap(notice.getString(), 150);
        int boxHeight = 10 + lines.size() * 9;
        int x = width - 164;
        int y = deskHeight() - boxHeight - 4;
        PhoneDraw.panel(graphics, x, y, 160, boxHeight, 0xFFFFE26B, 0xFFB08A2A);
        for (int i = 0; i < lines.size(); i++) {
            PhoneDraw.line(graphics, lines.get(i), x + 5, y + 4 + i * 9, 0xFF232838);
        }
    }

    private int callX() {
        return width - CALL_WIDTH - 4;
    }

    // Input

    private LaptopWindow windowAt(double x, double y) {
        for (int i = windows.size() - 1; i >= 0; i--) {
            if (!windows.get(i).minimized && windows.get(i).box.contains(x, y)) {
                return windows.get(i);
            }
        }
        return null;
    }

    /** The window of which the mouse is on an edge, or null. The edges reach a little outside of it. */
    private LaptopWindow edgeWindow(double x, double y) {
        for (int i = windows.size() - 1; i >= 0; i--) {
            LaptopWindow window = windows.get(i);
            if (window.minimized) {
                continue;
            }
            int[] edges = window.box.edgesAt(x, y);
            if (edges[0] != 0 || edges[1] != 0) {
                return window;
            }
            if (window.box.contains(x, y)) {
                return null;
            }
        }
        return null;
    }

    private int[] edgesAt(double x, double y) {
        LaptopWindow window = edgeWindow(x, y);
        return window == null ? new int[2] : window.box.edgesAt(x, y);
    }

    private boolean isDoubleClick(Object on) {
        long now = System.currentTimeMillis();
        boolean isDouble = on.equals(lastClicked) && now - lastClick < DOUBLE_CLICK_MILLIS;
        lastClicked = isDouble ? null : on;
        lastClick = now;
        return isDouble;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (caught) {
            LaptopWindow front = focused();
            if (front != null) {
                front.ui.mouseClicked(front.ui.width() / 2.0, front.ui.height() / 2.0, button);
            }
            return true;
        }
        if (x < 0 || y < 0 || x >= width || y >= height) {
            return false;
        }
        if (drag != Drag.NONE) {
            return true; // Another button while one is held.
        }
        mouseX = x;
        mouseY = y;
        device.run(() -> {
            click(x, y, button);
            tidy();
        });
        return true;
    }

    private void click(double x, double y, int button) {
        if (startMenu != null) {
            StartMenu menu = startMenu;
            boolean onMenu = menu.contains(x, y);
            if (!onMenu || menu.mouseClicked(x, y)) {
                startMenu = null;
            }
            if (onMenu || x < START && y >= deskHeight()) {
                return;
            }
        }
        if (deskMenu != null) {
            Area menu = deskMenu;
            deskMenu = null;
            if (menu.contains(x, y)) {
                RingtonePlayer.tap();
                choose((int) (y - menu.y()) / MENU_ROW);
                return;
            }
        }
        if (!isCallOpen()) {
            CallBar.Click onCall = callDevice.get(() -> CallBar.click(x - callX(), y - 4));
            if (onCall == CallBar.Click.OPEN) {
                showCall();
            }
            if (onCall != CallBar.Click.MISSED) {
                return;
            }
        }
        if (y >= deskHeight()) {
            clickTaskbar(x, y);
            return;
        }
        LaptopWindow edge = edgeWindow(x, y);
        if (edge != null && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            int[] edges = edge.box.edgesAt(x, y);
            // The corner with the button to close it belongs to the button.
            if (!edge.box.contains(x, y) || edge.partAt(x, y) == LaptopWindow.Part.CONTENT || edge.partAt(x, y) == LaptopWindow.Part.TITLE) {
                focus(edge);
                edgeX = edges[0];
                edgeY = edges[1];
                drag = Drag.EDGE;
                dragged = edge;
                return;
            }
        }
        LaptopWindow window = windowAt(x, y);
        if (window != null) {
            focus(window);
            clickWindow(window, x, y, button);
        } else {
            clickDesktop(x, y, button);
        }
    }

    private void clickWindow(LaptopWindow window, double x, double y, int button) {
        LaptopWindow.Part part = window.partAt(x, y);
        if (part == LaptopWindow.Part.CONTENT) {
            drag = Drag.CONTENT;
            dragged = window;
            window.ui.mouseClicked(x - window.box.contentX(), y - window.box.contentY(), button);
            return;
        }
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return;
        }
        if (part != LaptopWindow.Part.TITLE) {
            RingtonePlayer.tap();
        }
        switch (part) {
            case BACK -> window.ui.back();
            case CLOSE -> close(window);
            case MINIMIZE -> minimize(window);
            case MAXIMIZE -> toggleFull(window);
            default -> {
                if (isDoubleClick(window)) {
                    toggleFull(window);
                    return;
                }
                drag = Drag.WINDOW;
                dragged = window;
                grabX = x;
                grabY = y;
                if (window.box.snapped() == Snap.NONE) {
                    grabX -= window.box.x();
                    grabY -= window.box.y();
                }
            }
        }
    }

    private static void toggleFull(LaptopWindow window) {
        window.box.snap(window.box.snapped() == Snap.NONE ? Snap.FULL : Snap.NONE);
        window.fit();
    }

    private void clickTaskbar(double x, double y) {
        if (x < START) {
            RingtonePlayer.tap();
            startMenu = new StartMenu(deskHeight(), this::apps, this::open, onShutDown);
            return;
        }
        for (int i = 0; i < tasks.size(); i++) {
            if (task(i).contains(x, y)) {
                RingtonePlayer.tap();
                LaptopWindow window = tasks.get(i);
                if (window == focused()) {
                    minimize(window);
                } else {
                    focus(window);
                }
                return;
            }
        }
    }

    private void clickDesktop(double x, double y, int button) {
        selected = null;
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            int menuHeight = DESK_MENU.size() * MENU_ROW;
            deskMenu = new Area(Math.min((int) x, width - MENU_WIDTH - 1), Math.min((int) y, deskHeight() - menuHeight - 1), MENU_WIDTH, menuHeight);
            return;
        }
        List<PhoneApp> apps = apps();
        for (int i = 0; i < apps.size(); i++) {
            if (icon(i).contains(x, y)) {
                selected = apps.get(i).id();
                if (isDoubleClick(selected)) {
                    open(apps.get(i));
                }
                return;
            }
        }
    }

    private void choose(int row) {
        switch (row) {
            case 0 -> apps().stream().filter(app -> app.id().equals(PhoneCraft.id("settings"))).findFirst().ifPresent(this::open);
            case 1 -> open(MOUSE);
            case 2 -> List.copyOf(windows).forEach(this::minimize);
            default -> closeApp();
        }
    }

    @Override
    public boolean mouseDragged(double moveX, double moveY) {
        if (caught) {
            LaptopWindow front = focused();
            return front != null && front.ui.mouseDragged(moveX, moveY);
        }
        mouseX += moveX;
        mouseY += moveY;
        switch (drag) {
            case CONTENT -> dragged.ui.mouseDragged(moveX, moveY);
            case WINDOW -> {
                if (dragged.box.snapped() == Snap.NONE) {
                    dragged.box.moveTo(mouseX - grabX, mouseY - grabY);
                } else if (Math.abs(mouseX - grabX) + Math.abs(mouseY - grabY) > TEAR) {
                    dragged.box.tearOff(mouseX, mouseY);
                    grabX = mouseX - dragged.box.x();
                    grabY = mouseY - dragged.box.y();
                    dragged.fit();
                }
            }
            case EDGE -> {
                if (dragged.isSlowToResize()) {
                    if (outline == null) {
                        outline = new WindowBox(width, deskHeight(), dragged.box.x(), dragged.box.y(), dragged.box.width(), dragged.box.height());
                    }
                    outline.resizeTo(edgeX, edgeY, mouseX, mouseY);
                } else {
                    dragged.box.resizeTo(edgeX, edgeY, mouseX, mouseY);
                    dragged.fit();
                }
            }
            case NONE -> {}
        }
        return true;
    }

    @Override
    public void mouseReleased(double x, double y, int button) {
        LaptopWindow window = dragged;
        Drag was = drag;
        drag = Drag.NONE;
        dragged = null;
        if (caught) {
            LaptopWindow front = focused();
            if (front != null) {
                front.ui.mouseReleased(front.ui.width() / 2.0, front.ui.height() / 2.0, button);
            }
        } else if (was == Drag.CONTENT) {
            window.ui.mouseReleased(x - window.box.contentX(), y - window.box.contentY(), button);
        } else if (was == Drag.WINDOW && window.box.snapped() == Snap.NONE) {
            Snap snap = WindowBox.snapAt(mouseX, mouseY, width);
            if (snap != Snap.NONE) {
                window.box.snap(snap);
                window.fit();
            }
        } else if (was == Drag.EDGE && outline != null) {
            window.box = outline;
            window.fit();
        }
        outline = null;
    }

    @Override
    public void mouseScrolled(double x, double y, double amount) {
        if (startMenu != null) {
            startMenu.mouseScrolled(amount);
            return;
        }
        LaptopWindow window = caught ? focused() : y < deskHeight() ? windowAt(x, y) : null;
        if (window != null) {
            window.ui.mouseScrolled(x - window.box.contentX(), y - window.box.contentY(), amount);
        }
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (startMenu != null) {
            device.run(() -> {
                StartMenu menu = startMenu;
                if (menu.keyPressed(key)) {
                    startMenu = null;
                }
            });
            return true;
        }
        LaptopWindow front = focused();
        return front != null && front.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public void keyReleased(int key, int scanCode, int modifiers) {
        LaptopWindow front = focused();
        if (front != null) {
            front.keyReleased(key, scanCode, modifiers);
        }
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        if (startMenu != null) {
            startMenu.charTyped(character);
            return true;
        }
        LaptopWindow front = focused();
        return front != null && front.ui.charTyped(character, modifiers);
    }

    @Override
    public boolean wantsMouse() {
        LaptopWindow front = focused();
        return front != null && startMenu == null && deskMenu == null && drag != Drag.WINDOW && drag != Drag.EDGE && front.ui.wantsMouse();
    }

    @Override
    public void mouseCaught(boolean isCaught) {
        caught = isCaught;
        drag = Drag.NONE;
        dragged = null;
        windows.forEach(window -> window.ui.mouseCaught(isCaught && window == focused()));
    }

    @Override
    public void installApps(List<Path> files) {
        PhoneUi.installApps(device, files);
    }
}
