package com.phonecraft.client.app.browser;

import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.Device;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhoneUi;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.client.app.AppView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.fml.ModList;

/** The web browser. The pages come from the MCEF mod, which is optional: without it, this says how to get it. */
public final class BrowserApp implements AppView {
    private static final String MCEF_PAGE = "https://modrinth.com/mod/mcef";
    private static Area screenArea() {
        return new Area(0, 0, AppArea.width(), AppArea.height());
    }
    private static Area getArea() {
        return new Area(12, AppArea.height() / 2 + 20, AppArea.width() - 24, 18);
    }

    private final PhoneUi phone;
    private final Browser browser;
    private boolean movedAway;

    public BrowserApp(PhoneUi phone) {
        this.phone = phone;
        browser = ModList.get().isLoaded("mcef") ? new Browser(screenArea(), Device.current().isTv() ? null : this::openFullScreen) : null;
    }

    /** Shows the page of a full screen browser on the phone. */
    BrowserApp(PhoneUi phone, Browser from) {
        this.phone = phone;
        browser = from.moveTo(screenArea(), this::openFullScreen);
    }

    private void openFullScreen() {
        movedAway = true;
        phone.closeApp();
        Minecraft.getInstance().setScreen(new BrowserScreen(browser));
    }

    /** The shape of the mouse at a place in the app. */
    public BrowserCursor.Shape cursorAt(double x, double y) {
        return browser == null ? BrowserCursor.Shape.ARROW : browser.cursorAt(x, y);
    }

    @Override
    public FullScreen fullScreen() {
        return browser == null ? FullScreen.NO : browser.fullScreen();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (browser != null) {
            browser.setArea(screenArea());
            browser.render(graphics, mouseX, mouseY);
            return;
        }
        PhoneDraw.header(graphics, Component.translatable("phonecraft.app.browser"));
        int y = AppArea.isShort() ? 20 : 40;
        for (FormattedCharSequence line : PhoneDraw.wrap(Component.translatable("phonecraft.browser.missing").getString(), AppArea.width() - 16)) {
            PhoneDraw.line(graphics, line, (AppArea.width() - PhoneDraw.width(line)) / 2, y, Theme.body());
            y += 10;
        }
        if (Device.current().isTv()) {
            return; // A link would open for the player whose game runs the television, whoever clicked.
        }
        PhoneDraw.button(graphics, getArea(), Component.translatable("phonecraft.browser.get"), mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (browser != null) {
            browser.mouseClicked(x, y, button);
        } else if (!Device.current().isTv() && getArea().contains(x, y)) {
            RingtonePlayer.tap();
            ConfirmLinkScreen.confirmLinkNow(Minecraft.getInstance().screen, MCEF_PAGE);
        }
        return true;
    }

    @Override
    public void mouseReleased(double x, double y, int button) {
        if (browser != null) {
            browser.mouseReleased(x, y, button);
        }
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        if (browser != null) {
            browser.mouseScrolled(x, y, amount);
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (browser != null) {
            browser.keyPressed(key, scanCode, modifiers);
        }
        return browser != null;
    }

    @Override
    public void keyReleased(int key, int scanCode, int modifiers) {
        if (browser != null) {
            browser.keyReleased(key, scanCode, modifiers);
        }
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        if (browser != null) {
            browser.charTyped(character, modifiers);
        }
        return true;
    }

    @Override
    public boolean back() {
        return browser != null && (browser.showMore() || browser.goBack());
    }

    @Override
    public void closed() {
        if (browser != null && !movedAway) {
            browser.close();
        }
    }
}
