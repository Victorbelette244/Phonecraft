package com.phonecraft.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.phonecraft.PhoneCraft;
import com.phonecraft.PhoneItem;
import com.phonecraft.client.app.AppView;
import com.phonecraft.client.app.AppView.FullScreen;
import com.phonecraft.client.app.PhoneApp;
import com.phonecraft.client.app.PhoneApps;
import com.phonecraft.client.app.lua.LuaAppView;
import com.phonecraft.client.app.versus.Matches;
import com.phonecraft.client.call.CallBar;
import com.phonecraft.client.call.CallView;
import com.phonecraft.client.light.Flashlights;
import com.phonecraft.client.music.MusicImporter;
import com.phonecraft.client.music.MusicPlayer;
import com.phonecraft.data.AppInfo;
import com.phonecraft.network.StoreService;
import com.phonecraft.tv.TvSize;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.Level;
import org.lwjgl.glfw.GLFW;

/**
 * The phone's interface: status bar, home screen, the open app and the bar with the buttons. It draws from (0, 0) and
 * takes clicks in the same coordinates, so it runs in front of the player, in a corner of the game, or on a television.
 */
public final class PhoneUi implements DeviceUi {
    public static final int STATUS_BAR = 12;
    static final int NAV_BAR = 14;
    /** The display of a phone held upright. */
    static final int UPRIGHT_WIDTH = AppArea.UPRIGHT_WIDTH;
    static final int UPRIGHT_HEIGHT = STATUS_BAR + AppArea.UPRIGHT_HEIGHT + NAV_BAR;
    /** Where the mouse is when it does not point at the display. */
    public static final int NOWHERE = -1000;
    /** How much of the bar at the bottom belongs to the button at each end. */
    private static final int NAV_BUTTON = 28;
    /** How far from the right end of the status bar the sign of the flashlight is. */
    private static final int TORCH_BUTTON = 27;
    private static final ResourceLocation LIT_ICON = PhoneCraft.id("textures/app/flashlight_on.png");
    private static final int CELL_WIDTH = 40;
    private static final int CELL_HEIGHT = 44;
    private static final int ICON = 16;
    /** In front of items, which stick out of the page. */
    private static final int NOTICE_DEPTH = 400;

    /** Where the app area starts on a surface of real pixels, how many of them a unit takes, and how high it is. */
    public record Clip(int x, int y, double scale, int surfaceHeight) {
        /** The app area can start higher than usual. */
        void enable(int raised) {
            int height = (int) (AppArea.height() * scale);
            RenderSystem.enableScissor(x, surfaceHeight - y + (int) (raised * scale) - height, (int) (AppArea.width() * scale), height);
        }
    }

    private final Device device;
    /** What the display is part of, or null for a television. */
    private final PhoneBody body;
    private final Runnable onEndButton;
    /** Whether this is a window of a laptop: only an app, without bars or a home screen. */
    private final boolean window;
    private int width = UPRIGHT_WIDTH;
    private int height = UPRIGHT_HEIGHT;
    private boolean sideways;
    private List<PhoneApp> apps = List.of();
    private int page;
    private AppView openApp;
    private FullScreen fullScreen = FullScreen.NO;
    private boolean loaded;
    /** The last call that this has shown by itself. */
    private UUID shownCall;

    /** The interface of the phone or tablet in the player's hand. */
    PhoneUi() {
        device = HandPhone.INSTANCE;
        body = HandPhone.INSTANCE.isTablet() ? PhoneBody.TABLET : PhoneBody.PHONE;
        onEndButton = this::turn;
        window = false;
        device.run(this::fitPhone);
    }

    /** The interface of a television. The button at the end of its bar switches it off. */
    public PhoneUi(Device device, int width, int height, Runnable onOff) {
        this.device = device;
        body = null;
        onEndButton = onOff;
        window = false;
        resize(width, height);
    }

    /** A window of a laptop. When its app closes, nothing is left to show. */
    public PhoneUi(Device device, int width, int height) {
        this.device = device;
        body = null;
        onEndButton = () -> {};
        window = true;
        loaded = true;
        resize(width, height);
    }

    @Override
    public int width() {
        return width;
    }

    @Override
    public int height() {
        return height;
    }

    PhoneBody body() {
        return body;
    }

    boolean isSideways() {
        return sideways;
    }

    /** A phone on its side has the bar with the buttons on the right. Everything else is high enough to keep it below. */
    private boolean isBarRight() {
        return sideways && body == PhoneBody.PHONE;
    }

    public boolean isHome() {
        return openApp == null;
    }

    /** The app that is open, or null. */
    public AppView openApp() {
        return openApp;
    }

    @Override
    public void resize(int newWidth, int newHeight) {
        if (newWidth == width && newHeight == height && device.appWidth == appWidth() && device.appHeight == appHeight()) {
            return;
        }
        width = newWidth;
        height = newHeight;
        device.appWidth = appWidth();
        device.appHeight = appHeight();
        page = 0;
        if (openApp != null) {
            device.run(openApp::resized);
        }
    }

    /** An app that wants the whole display, or no longer does, can say so at any moment. */
    private void followApp() {
        fullScreen = openApp == null ? FullScreen.NO : openApp.fullScreen();
        if (!device.isTv()) {
            fitPhone();
        }
        resize(width, height);
    }

    /** Whether the app has the display to itself. */
    private boolean isBare() {
        return window || fullScreen != FullScreen.NO;
    }

    private int appTop() {
        return !isBare() ? STATUS_BAR : 0;
    }

    private int appWidth() {
        return !isBare() && isBarRight() ? width - NAV_BAR : width;
    }

    private int appHeight() {
        return !isBare() ? height - STATUS_BAR - (isBarRight() ? 0 : NAV_BAR) : height;
    }

    /** Turns the phone the way its owner wants it. A phone stands up by itself for an app that only works upright. */
    private void fitPhone() {
        if (body == PhoneBody.TABLET) {
            sideways = isWantedSideways();
            TvSize size = sideways ? TvSize.TABLET : TvSize.UPRIGHT_TABLET;
            resize(size.width(), size.height());
            return;
        }
        sideways = isWantedSideways() && (openApp == null || openApp.canBeSideways());
        resize(sideways ? UPRIGHT_HEIGHT : UPRIGHT_WIDTH, sideways ? UPRIGHT_WIDTH : UPRIGHT_HEIGHT);
    }

    private boolean isWantedSideways() {
        return switch (fullScreen) {
            case NO, AS_HELD -> device.settings().sideways();
            case WIDE -> true;
            case TALL -> false;
        };
    }

    /** Turns the phone on its side, or back. */
    void turn() {
        device.run(() -> {
            if (body == PhoneBody.PHONE && openApp != null && !openApp.canBeSideways()) {
                ClientPhone.showNotice(Component.translatable("phonecraft.notice.upright_only"));
                return;
            }
            RingtonePlayer.tap();
            device.save(device.settings().withSideways(!device.settings().sideways()));
            fitPhone();
        });
    }

    @Override
    public void tick() {
        device.run(() -> {
            followApp();
            if (!loaded) {
                // A brand new phone gets its number a moment after it is picked up.
                device.number().ifPresent(number -> {
                    loaded = true;
                    ClientPhone.use(number);
                });
            }
            UUID call = window ? null : CallView.toShow(shownCall, openApp == null);
            if (call != null) {
                shownCall = call;
                show(new CallView(this));
            }
            if (openApp != null) {
                openApp.tick();
                if (openApp.isDone()) {
                    closeApp();
                }
            }
        });
    }

    // Drawing

    /** The clip is null while the display is not flat, because clipping works on the surface and not on what is drawn. */
    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick, Clip clip) {
        device.run(() -> {
            followApp();
            if (openApp == null && !window) {
                Wallpaper.draw(graphics, device.settings(), width, height);
            } else {
                graphics.fill(0, 0, width, height, Theme.background());
            }
            if (clip != null) {
                graphics.flush();
                clip.enable(STATUS_BAR - appTop());
            }
            graphics.pose().pushPose();
            graphics.pose().translate(0, appTop(), 0);
            if (openApp == null && !window) {
                renderHome(graphics, mouseX, mouseY - appTop());
            } else if (openApp != null) {
                openApp.render(graphics, mouseX, mouseY - appTop(), partialTick);
            }
            graphics.pose().popPose();
            if (clip != null) {
                graphics.flush();
                RenderSystem.disableScissor();
            }
            if (window) {
                return; // The desktop shows the rest.
            }
            if (fullScreen == FullScreen.NO) {
                renderStatusBar(graphics);
                renderNavBar(graphics);
            }
            if (!(openApp instanceof CallView)) {
                graphics.pose().pushPose();
                graphics.pose().translate(0, STATUS_BAR, 200);
                CallBar.render(graphics, mouseX, mouseY - STATUS_BAR);
                graphics.pose().popPose();
            }
            renderNotice(graphics);
        });
    }

    private void renderNotice(GuiGraphics graphics) {
        Component notice = ClientPhone.notice();
        if (notice.getString().isEmpty()) {
            return;
        }
        int boxWidth = Math.min(AppArea.width() - 8, 180);
        int x = (AppArea.width() - boxWidth) / 2;
        int y = STATUS_BAR + 20;
        List<FormattedCharSequence> lines = PhoneDraw.wrap(notice.getString(), boxWidth - 10);
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, NOTICE_DEPTH);
        PhoneDraw.panel(graphics, x, y, boxWidth, 10 + lines.size() * 9, 0xFFFFE26B, 0xFFB08A2A);
        for (int i = 0; i < lines.size(); i++) {
            PhoneDraw.line(graphics, lines.get(i), x + (boxWidth - PhoneDraw.width(lines.get(i))) / 2, y + 4 + i * 9, 0xFF232838);
        }
        graphics.pose().popPose();
    }

    /** What is written on the bars: white over a wallpaper. */
    private int barColor() {
        return openApp == null ? 0xFFFFFFFF : Theme.text();
    }

    private void renderStatusBar(GuiGraphics graphics) {
        graphics.fill(0, 0, width, STATUS_BAR, openApp != null && Theme.isLight(Theme.background()) ? 0x18000000 : 0x50000000);
        int color = barColor();
        PhoneDraw.text(graphics, PhoneDraw.clock(dayTime()), 4, 2, 60, color);
        if (MusicPlayer.playback().playing()) {
            // Two notes.
            graphics.fill(32, 2, 37, 4, color);
            graphics.fill(32, 2, 33, 9, color);
            graphics.fill(36, 2, 37, 9, color);
            graphics.fill(30, 8, 33, 10, color);
            graphics.fill(34, 8, 37, 10, color);
        }
        if (isLit()) {
            renderTorch(graphics, width - TORCH_BUTTON + 2, 2);
        }
        boolean connected = device.number().isPresent();
        for (int bar = 0; bar < 4; bar++) {
            int x = width - 15 + bar * 3;
            graphics.fill(x, 8 - bar * 2, x + 2, 10, connected ? color : color & 0x60FFFFFF);
        }
    }

    /** A small flashlight that shines. A click on it switches it off. */
    private static void renderTorch(GuiGraphics graphics, int x, int y) {
        graphics.fill(x + 1, y, x + 6, y + 1, 0xFFFFF6B8);
        graphics.fill(x + 1, y + 2, x + 6, y + 4, 0xFFFFE26B);
        graphics.fill(x + 2, y + 4, x + 5, y + 8, 0xFFFFE26B);
        graphics.fill(x + 3, y + 5, x + 4, y + 6, 0xFFB08A2A);
    }

    /** Whether the flashlight of the phone or tablet is on. */
    private boolean isLit() {
        return device == HandPhone.INSTANCE && PhoneItem.isLit(HandPhone.INSTANCE.stack());
    }

    private void renderNavBar(GuiGraphics graphics) {
        int color = barColor();
        if (isBarRight()) {
            int center = STATUS_BAR + (height - STATUS_BAR) / 2;
            graphics.fill(width - 8, center - 18, width - 6, center + 18, color & 0xC0FFFFFF);
            renderBackArrow(graphics, width - 10, height - 10);
            renderTurnButton(graphics, width - 11, STATUS_BAR + 6);
            return;
        }
        int top = height - NAV_BAR;
        graphics.fill(width / 2 - 18, top + 6, width / 2 + 18, top + 8, color & 0xC0FFFFFF);
        renderBackArrow(graphics, 8, top + 6);
        if (device.isTv()) {
            // A power button: a ring with a line through its top.
            int x = width - 16;
            graphics.fill(x + 1, top + 10, x + 7, top + 11, color);
            graphics.fill(x, top + 5, x + 1, top + 10, color);
            graphics.fill(x + 7, top + 5, x + 8, top + 10, color);
            graphics.fill(x + 1, top + 4, x + 2, top + 5, color);
            graphics.fill(x + 6, top + 4, x + 7, top + 5, color);
            graphics.fill(x + 3, top + 2, x + 5, top + 7, color);
        } else {
            renderTurnButton(graphics, width - 16, top + 3);
        }
    }

    /** A stepped arrow pointing left. */
    private void renderBackArrow(GuiGraphics graphics, int x, int y) {
        for (int step = 0; step < 3 && openApp != null; step++) {
            graphics.fill(x + step * 2, y - step * 2, x + 2 + step * 2, y + 2 + step * 2, barColor());
        }
    }

    /** The outline of a phone as it would be after turning it. */
    private void renderTurnButton(GuiGraphics graphics, int x, int y) {
        int outlineWidth = sideways ? 6 : 10;
        int outlineHeight = sideways ? 10 : 6;
        graphics.renderOutline(x, isBarRight() || !sideways ? y + (isBarRight() ? 0 : 1) : y - 1, outlineWidth, outlineHeight, barColor());
    }

    /** The home screen of a phone has a big clock, unless it is on its side and has no room for one. */
    private void renderHome(GuiGraphics graphics, int mouseX, int mouseY) {
        int areaWidth = AppArea.width();
        if (!AppArea.isShort()) {
            PhoneDraw.scaledCentered(graphics, PhoneDraw.clock(dayTime()), areaWidth / 2, 8, 3, 0xFFFFFFFF);
            PhoneDraw.centered(graphics, PhoneDraw.day(dayTime()), areaWidth / 2, 32, areaWidth, 0xFFFFFFFF, true);
        }
        apps = installedApps(device);
        page = Math.min(page, lastPage());
        for (int dot = 0; dot <= lastPage() && lastPage() > 0; dot++) {
            int x = areaWidth / 2 - (lastPage() * 8 + 4) / 2 + dot * 8;
            graphics.fill(x, dotsY(), x + 4, dotsY() + 4, dot == page ? 0xFFFFFFFF : 0x60FFFFFF);
        }
        for (int i = page * perPage(); i < Math.min(apps.size(), (page + 1) * perPage()); i++) {
            Area cell = cell(i % perPage());
            int iconX = cell.x() + (cell.width() - ICON * 2) / 2;
            graphics.blit(apps.get(i).id().equals(Flashlights.APP) && isLit() ? LIT_ICON : apps.get(i).icon(), iconX, cell.y(), ICON * 2, ICON * 2, 0, 0, ICON, ICON, ICON, ICON);
            if (cell.contains(mouseX, mouseY)) {
                PhoneDraw.panel(graphics, iconX, cell.y(), ICON * 2, ICON * 2, 0x40FFFFFF, 0x40FFFFFF);
            }
            PhoneDraw.centered(graphics, apps.get(i).title(), cell.x() + cell.width() / 2, cell.y() + ICON * 2 + 2,
                    cell.width(), 0xFFFFFFFF, true);
            int badge = apps.get(i).badge().getAsInt();
            if (badge > 0) {
                PhoneDraw.badge(graphics, iconX + ICON * 2 + 3, cell.y() - 3, badge);
            }
        }
    }

    private int columns() {
        return AppArea.width() / CELL_WIDTH;
    }

    private int perPage() {
        return columns() * Math.max(1, (AppArea.height() - gridTop()) / CELL_HEIGHT);
    }

    private static int gridTop() {
        return AppArea.isShort() ? 7 : 48;
    }

    private static int dotsY() {
        return AppArea.isShort() ? AppArea.height() - 7 : 43;
    }

    private Area cell(int index) {
        int cellWidth = AppArea.width() / columns();
        return new Area(index % columns() * cellWidth, gridTop() + index / columns() * CELL_HEIGHT, cellWidth, CELL_HEIGHT);
    }

    /** The phone's own apps, then the Lua apps on it. */
    public static List<PhoneApp> installedApps(Device device) {
        List<PhoneApp> all = PhoneApps.all();
        if (device.isTv()) {
            all.removeIf(PhoneApp::needsHand);
        }
        for (AppInfo app : ClientPhone.apps()) {
            all.add(new PhoneApp(PhoneCraft.id("lua/" + app.hash()), Component.literal(app.name()), LuaIcons.of(app),
                    phone -> phone.show(LuaAppView.open(app)), app.hash().equals(StoreService.VERSUS_HASH) ? Matches::waiting : () -> 0, false));
        }
        return all;
    }

    private int lastPage() {
        return Math.max(0, apps.size() - 1) / perPage();
    }

    /** The world's time of day, since that is the time that matters in the game. */
    public static long dayTime() {
        Level level = Minecraft.getInstance().level;
        return level == null ? 0 : level.getDayTime();
    }

    // Input

    /** Returns false for a click beside the display. */
    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (!isBare() && isLit() && x >= width - TORCH_BUTTON && x < width - TORCH_BUTTON + 11 && y >= 0 && y < STATUS_BAR) {
            Flashlights.toggle(HandPhone.INSTANCE.stack());
            return true;
        }
        if (x < 0 || x >= width || y < appTop() || y >= height) {
            return false;
        }
        return device.get(() -> {
            CallBar.Click onCall = window || openApp instanceof CallView ? CallBar.Click.MISSED : CallBar.click(x, y - STATUS_BAR);
            if (onCall != CallBar.Click.MISSED) {
                if (onCall == CallBar.Click.OPEN) {
                    show(new CallView(this));
                }
                return true;
            }
            double appY = y - appTop();
            if (x >= AppArea.width() || appY >= AppArea.height()) {
                clickNavBar(isBarRight() ? height - y : x, isBarRight() ? height - STATUS_BAR : width);
            } else if (openApp != null) {
                openApp.mouseClicked(x, appY, button);
            } else {
                clickHome(x, appY, button);
            }
            return true;
        });
    }

    /** The place is measured along the bar, from the end with the arrow. */
    private void clickNavBar(double place, int length) {
        if (place >= length - NAV_BUTTON) {
            onEndButton.run();
        } else if (openApp != null) {
            RingtonePlayer.tap();
            if (place < NAV_BUTTON) {
                goBack();
            } else {
                closeApp();
            }
        }
    }

    private void clickHome(double x, double y, int button) {
        if (y >= dotsY() - 3 && y < dotsY() + 7) {
            page = page < lastPage() ? page + 1 : 0;
            return;
        }
        for (int i = page * perPage(); i < Math.min(apps.size(), (page + 1) * perPage()); i++) {
            if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && cell(i % perPage()).contains(x, y)) {
                RingtonePlayer.tap();
                apps.get(i).launch().accept(this);
                return;
            }
        }
    }

    @Override
    public void mouseReleased(double x, double y, int button) {
        if (openApp != null) {
            device.run(() -> openApp.mouseReleased(x, y - appTop(), button));
        }
    }

    @Override
    public boolean mouseDragged(double moveX, double moveY) {
        return openApp != null && device.get(() -> openApp.mouseDragged(moveX, moveY));
    }

    @Override
    public void mouseScrolled(double x, double y, double amount) {
        device.run(() -> {
            if (openApp == null) {
                page = Math.clamp(page - (int) Math.signum(amount), 0, lastPage());
            } else {
                openApp.mouseScrolled(x, y - appTop(), amount);
            }
        });
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        return openApp != null && device.get(() -> openApp.keyPressed(key, scanCode, modifiers));
    }

    @Override
    public void keyReleased(int key, int scanCode, int modifiers) {
        if (openApp != null) {
            device.run(() -> openApp.keyReleased(key, scanCode, modifiers));
        }
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        return openApp != null && device.get(() -> openApp.charTyped(character, modifiers));
    }

    boolean isUpClose() {
        return openApp != null && openApp.isUpClose();
    }

    @Override
    public boolean wantsMouse() {
        return openApp != null && device.get(openApp::wantsMouse);
    }

    @Override
    public void mouseCaught(boolean caught) {
        if (openApp != null) {
            device.run(() -> openApp.mouseCaught(caught));
        }
    }

    @Override
    public void installApps(List<Path> files) {
        installApps(device, files);
    }

    public static void installApps(Device device, List<Path> files) {
        device.run(() -> {
            List<Path> music = files.stream().filter(MusicImporter::isMusic).toList();
            if (!music.isEmpty() && !MusicImporter.refuse()) {
                MusicImporter.add(music);
            }
            files.stream().filter(file -> !MusicImporter.isMusic(file)).forEach(AppImporter::install);
        });
    }

    /** Opens a page, closing the one that was open. */
    public void show(AppView view) {
        closeApp();
        openApp = view;
        device.run(view::opened);
        if (!device.isTv()) {
            device.run(this::fitPhone);
        }
    }

    public void back() {
        device.run(this::goBack);
    }

    private void goBack() {
        if (openApp != null && !openApp.back()) {
            closeApp();
        }
    }

    @Override
    public void closeApp() {
        if (openApp != null) {
            AppView closing = openApp;
            openApp = null;
            device.run(closing::closed);
            device.run(this::followApp);
        }
    }
}
