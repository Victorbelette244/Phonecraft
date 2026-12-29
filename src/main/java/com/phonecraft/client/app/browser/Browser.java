package com.phonecraft.client.app.browser;

import com.phonecraft.client.Area;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.Device;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhoneTextField;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.client.app.AppView.FullScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** A web page with a bar above it: back, the address, and a button to switch between the phone and the full screen. */
final class Browser {
    static final int BAR = 18;
    /** Phone versions of websites are made for at least this width. */
    private static final int MIN_PAGE_WIDTH = 360;
    private static final int BUTTON = 16;
    /** How long the button to leave the full screen stays after the mouse moved. */
    private static final int LEAVE_MILLIS = 2500;
    /** How long a page keeps its new shape before it loads again in the version for that. A video turns a phone for a moment. */
    private static final int SETTLE_MILLIS = 700;
    /** The mouse this close to the top shows the button that brings hidden bars back. */
    private static final int TOP_EDGE = 14;

    private final PhoneTextField address = new PhoneTextField(2000, false, Component.translatable("phonecraft.browser.address"));
    private final Runnable onSwitch;
    private Area area;
    private WebView web;
    private boolean typingAddress;
    private boolean barsHidden;
    private boolean upright;
    private long shapeChanged;
    private int mouseX = -1;
    private int mouseY = -1;
    private long mouseMoved;

    /** The area includes the bar. Without anything to do on a switch, there is no button for it. */
    Browser(Area area, Runnable onSwitch) {
        this(area, onSwitch, null);
    }

    private Browser(Area area, Runnable onSwitch, WebView web) {
        this.area = area;
        this.onSwitch = onSwitch;
        this.web = web;
    }

    /** The same page in another place. This browser must not be used any more. */
    Browser moveTo(Area newArea, Runnable newSwitch) {
        Browser moved = new Browser(newArea, newSwitch, web);
        moved.barsHidden = barsHidden;
        moved.upright = upright;
        return moved;
    }

    void setArea(Area area) {
        this.area = area;
    }

    private FullScreen pageFullScreen() {
        return web == null || web.hasFailed() ? FullScreen.NO : web.fullScreen();
    }

    /** Whether the browser wants the whole display, for something on the page or because the player hid the bars. */
    FullScreen fullScreen() {
        return !isFull() && barsHidden ? FullScreen.AS_HELD : pageFullScreen();
    }

    private boolean isFull() {
        return pageFullScreen() != FullScreen.NO;
    }

    /** Leaves the full screen of the page, or else brings back the bars. Returns false if there was neither. */
    boolean showMore() {
        if (leaveFullScreen()) {
            return true;
        }
        boolean hidden = barsHidden;
        barsHidden = false;
        return hidden;
    }

    private void hideBars() {
        barsHidden = true;
        typingAddress = false;
        ClientPhone.showNotice(Component.translatable("phonecraft.browser.bars_hidden"));
    }

    /** Returns false if nothing was in full screen. */
    private boolean leaveFullScreen() {
        boolean full = isFull();
        if (full) {
            web.leaveFullScreen();
        }
        return full;
    }

    private boolean showsLeaveButton() {
        return isFull() && System.currentTimeMillis() - mouseMoved < LEAVE_MILLIS;
    }

    private Area page() {
        if (isFull() || barsHidden) {
            return area;
        }
        return new Area(area.x(), area.y() + BAR, area.width(), area.height() - BAR);
    }

    /** The shape of the mouse at a place. */
    BrowserCursor.Shape cursorAt(double x, double y) {
        return addressBox().contains(x, y) && !isFull() && !barsHidden ? BrowserCursor.Shape.TEXT
                : web != null && page().contains(x, y) ? web.pageShape() : BrowserCursor.Shape.ARROW;
    }

    private Area backButton() {
        return new Area(area.x() + 1, area.y() + 1, BUTTON, BUTTON);
    }

    /** In the middle of the top, where pages rarely have anything to click. */
    private Area showButton() {
        return new Area(area.x() + area.width() / 2 - 14, area.y(), 28, 11);
    }

    private boolean showsShowButton() {
        return barsHidden && !isFull() && mouseY >= area.y() && mouseY < area.y() + TOP_EDGE && mouseX >= area.x() && mouseX < area.x() + area.width();
    }

    private Area hideButton() {
        return new Area(area.x() + area.width() - (onSwitch == null ? 1 : 2) * (BUTTON + 1), area.y() + 1, BUTTON, BUTTON);
    }

    private Area switchButton() {
        return new Area(area.x() + area.width() - BUTTON - 1, area.y() + 1, BUTTON, BUTTON);
    }

    private Area addressBox() {
        int buttons = onSwitch == null ? 2 : 3;
        return new Area(area.x() + BUTTON + 2, area.y() + 1, area.width() - buttons * (BUTTON + 1) - 2, BUTTON);
    }

    /** How many pixels of the page fit in one unit of the screen. */
    private double scale() {
        return Math.max(Minecraft.getInstance().getWindow().getGuiScale(), (double) MIN_PAGE_WIDTH / area.width());
    }

    private int pageX(double x) {
        return (int) ((x - page().x()) * scale());
    }

    private int pageY(double y) {
        return (int) ((y - page().y()) * scale());
    }

    void render(GuiGraphics graphics, int newMouseX, int newMouseY) {
        Area page = page();
        int width = (int) (page.width() * scale());
        int height = (int) (page.height() * scale());
        if (web == null && WebView.isReady()) {
            upright = height > width;
            web = new WebView(WebAddress.HOME, width, height, upright);
            web.focus(true);
        }
        if (web != null) {
            followShape(height > width);
        }
        boolean moved = newMouseX != mouseX || newMouseY != mouseY;
        if (moved) {
            mouseX = newMouseX;
            mouseY = newMouseY;
            mouseMoved = System.currentTimeMillis();
        }
        if (web == null || web.hasFailed()) {
            graphics.fill(page.x(), page.y(), page.x() + page.width(), page.y() + page.height(), Theme.background());
            PhoneDraw.centered(graphics, Component.translatable(web == null ? "phonecraft.browser.starting" : "phonecraft.browser.failed"),
                    page.x() + page.width() / 2, page.y() + page.height() / 2 - 5, page.width() - 6, Theme.muted(), false);
        } else {
            web.resize(width, height);
            web.setSize(Device.current().settings().browserSize());
            if (moved) {
                web.mouseMoved(pageX(mouseX), pageY(mouseY));
            }
            web.draw(graphics, page);
        }
        if (isFull()) {
            typingAddress = false;
            if (showsLeaveButton()) {
                PhoneDraw.button(graphics, backButton(), Component.literal("<"), newMouseX, newMouseY);
            }
            return;
        }
        if (barsHidden) {
            if (showsShowButton()) {
                PhoneDraw.button(graphics, showButton(), Component.empty(), newMouseX, newMouseY);
                renderArrow(graphics, showButton(), false);
            }
            return;
        }
        graphics.fill(area.x(), area.y(), area.x() + area.width(), area.y() + BAR, Theme.background());
        if (web != null && web.isLoading()) {
            int step = (int) (System.currentTimeMillis() / 10 % area.width());
            graphics.fill(area.x() + step, area.y() + BAR - 1, Math.min(area.x() + step + 24, area.x() + area.width()), area.y() + BAR, Theme.accentHover());
        }
        PhoneDraw.button(graphics, backButton(), Component.literal("<"), newMouseX, newMouseY);
        PhoneDraw.button(graphics, hideButton(), Component.empty(), newMouseX, newMouseY);
        renderArrow(graphics, hideButton(), true);
        if (onSwitch != null) {
            renderSwitchButton(graphics, newMouseX, newMouseY);
        }
        Area box = addressBox();
        if (typingAddress) {
            address.render(graphics, box);
        } else {
            PhoneDraw.panel(graphics, box.x(), box.y(), box.width(), box.height(), Theme.field(), Theme.edge());
            String shown = web == null ? "" : WebAddress.site(web.address());
            PhoneDraw.centered(graphics, Component.literal(shown), box.x() + box.width() / 2, box.y() + 3, box.width() - 10, Theme.body(), false);
        }
    }

    /** Upright devices get the phone version of websites, and wide ones the desktop version. */
    private void followShape(boolean nowUpright) {
        long now = System.currentTimeMillis();
        if (isFull() || nowUpright == upright) {
            shapeChanged = now;
        } else if (now - shapeChanged > SETTLE_MILLIS) {
            upright = nowUpright;
            web.setMobile(upright);
        }
    }

    private static void renderArrow(GuiGraphics graphics, Area button, boolean up) {
        int x = button.x() + button.width() / 2;
        int y = button.y() + button.height() / 2 - 2;
        for (int step = 0; step < 4; step++) {
            int row = y + (up ? step : 3 - step);
            graphics.fill(x - step - 1, row, x - step + 1, row + 1, Theme.onAccent());
            graphics.fill(x + step - 1, row, x + step + 1, row + 1, Theme.onAccent());
        }
    }

    private void renderSwitchButton(GuiGraphics graphics, int newMouseX, int newMouseY) {
        PhoneDraw.button(graphics, switchButton(), Component.empty(), newMouseX, newMouseY);
        // Two corners of a frame.
        int x = switchButton().x() + 4;
        int y = switchButton().y() + 3;
        graphics.fill(x + 4, y, x + 8, y + 1, Theme.onAccent());
        graphics.fill(x + 7, y, x + 8, y + 4, Theme.onAccent());
        graphics.fill(x, y + 7, x + 4, y + 8, Theme.onAccent());
        graphics.fill(x, y + 4, x + 1, y + 8, Theme.onAccent());
    }

    void mouseClicked(double x, double y, int button) {
        if (isFull()) {
            if (showsLeaveButton() && backButton().contains(x, y)) {
                RingtonePlayer.tap();
                leaveFullScreen();
            } else {
                web.mousePressed(pageX(x), pageY(y), button);
            }
            return;
        }
        if (barsHidden) {
            if (showsShowButton() && showButton().contains(x, y)) {
                RingtonePlayer.tap();
                barsHidden = false;
            } else if (web != null) {
                web.mousePressed(pageX(x), pageY(y), button);
            }
            return;
        }
        boolean onAddress = addressBox().contains(x, y);
        if (onAddress && !typingAddress) {
            address.set("");
        }
        typingAddress = onAddress;
        if (web != null) {
            web.focus(!typingAddress);
        }
        if (onSwitch != null && switchButton().contains(x, y)) {
            RingtonePlayer.tap();
            onSwitch.run();
        } else if (hideButton().contains(x, y)) {
            RingtonePlayer.tap();
            hideBars();
        } else if (backButton().contains(x, y)) {
            RingtonePlayer.tap();
            goBack();
        } else if (page().contains(x, y) && web != null) {
            web.mousePressed(pageX(x), pageY(y), button);
        }
    }

    void mouseReleased(double x, double y, int button) {
        if (web != null) {
            web.mouseReleased(pageX(x), pageY(y), button);
        }
    }

    void mouseScrolled(double x, double y, double amount) {
        if (web != null && page().contains(x, y)) {
            web.scrolled(pageX(x), pageY(y), amount);
        }
    }

    void keyPressed(int key, int scanCode, int modifiers) {
        if (!typingAddress) {
            if (web != null) {
                web.keyPressed(key, scanCode, modifiers);
            }
        } else if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            if (web != null && !address.text().isBlank()) {
                web.load(WebAddress.of(address.text()));
                web.focus(true);
            }
            typingAddress = false;
        } else {
            address.keyPressed(key);
        }
    }

    void keyReleased(int key, int scanCode, int modifiers) {
        if (web != null && !typingAddress) {
            web.keyReleased(key, scanCode, modifiers);
        }
    }

    void charTyped(char character, int modifiers) {
        if (typingAddress) {
            address.charTyped(character);
        } else if (web != null) {
            web.charTyped(character, modifiers);
        }
    }

    /** Returns false when there is no earlier page. */
    boolean goBack() {
        return web != null && web.goBack();
    }

    void close() {
        if (web != null) {
            web.close();
            web = null;
        }
    }
}
