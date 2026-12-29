package com.phonecraft.client.app.browser;

import com.phonecraft.client.Area;
import com.phonecraft.client.PhoneScreen;
import com.phonecraft.client.app.AppView.FullScreen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** The browser over the whole screen, for reading and for videos. Closing it goes back to the phone. */
public final class BrowserScreen extends Screen implements BrowserCursor.Shown {
    private static final int MARGIN = 10;

    private final Browser browser;
    private boolean movedAway;

    BrowserScreen(Browser from) {
        super(Component.translatable("phonecraft.app.browser"));
        browser = from.moveTo(new Area(0, 0, 1, 1), this::onClose);
    }

    @Override
    protected void init() {
        place();
    }

    /** A video that is in full screen gets all of it, and so does a page without the bars. */
    private void place() {
        int margin = browser.fullScreen() == FullScreen.NO ? MARGIN : 0;
        browser.setArea(new Area(margin, margin, width - 2 * margin, height - 2 * margin));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        movedAway = true;
        PhoneScreen phone = new PhoneScreen();
        minecraft.setScreen(phone);
        phone.ui().show(new BrowserApp(phone.ui(), browser));
    }

    /** Something else took the screen, such as the player's death. */
    @Override
    public void removed() {
        if (!movedAway) {
            browser.close();
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        place();
        browser.render(graphics, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        browser.mouseClicked(x, y, button);
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        browser.mouseReleased(x, y, button);
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        browser.mouseScrolled(x, y, scrollY);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE && browser.showMore()) {
            return true;
        }
        if (super.keyPressed(key, scanCode, modifiers)) {
            return true; // Escape
        }
        browser.keyPressed(key, scanCode, modifiers);
        return true;
    }

    @Override
    public boolean keyReleased(int key, int scanCode, int modifiers) {
        browser.keyReleased(key, scanCode, modifiers);
        return true;
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        browser.charTyped(character, modifiers);
        return true;
    }
}
