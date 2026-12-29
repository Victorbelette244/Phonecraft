package com.phonecraft.client.app;

import net.minecraft.client.gui.GuiGraphics;

/**
 * An open app. The phone moves the origin to the top left of the app area and clips to it, so views draw and
 * receive clicks in their own coordinates, from (0, 0) to the size in {@link com.phonecraft.client.AppArea}.
 */
public interface AppView {

    void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick);

    default boolean mouseClicked(double mouseX, double mouseY, int button) {
        return false;
    }

    default void mouseReleased(double mouseX, double mouseY, int button) {}

    /** The mouse moved by this much with a button held down. */
    default boolean mouseDragged(double moveX, double moveY) {
        return false;
    }

    default boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        return false;
    }

    default boolean keyPressed(int key, int scanCode, int modifiers) {
        return false;
    }

    default void keyReleased(int key, int scanCode, int modifiers) {}

    default boolean charTyped(char character, int modifiers) {
        return false;
    }

    default void tick() {}

    /** Whether this app works on a phone that lies on its side. */
    default boolean canBeSideways() {
        return true;
    }

    /** Called when the size of the app area has changed. */
    default void resized() {}

    /** Goes back one page inside the app. Returns false on the first page, and the phone then goes home. */
    default boolean back() {
        return false;
    }

    /** Whether the app has the display to itself, without the bars, and which way a phone is held for it. AS_HELD changes nothing about that. */
    enum FullScreen { NO, WIDE, TALL, AS_HELD }

    default FullScreen fullScreen() {
        return FullScreen.NO;
    }

    /** Whether the mouse should stay in place now, so that its moves arrive as drags, as in a game where one looks around with it. */
    default boolean wantsMouse() {
        return false;
    }

    /** The app has the mouse now, or has lost it. On a television that someone else's game runs, it never gets it. */
    default void mouseCaught(boolean caught) {}

    /** Whether a phone should be held as close as the window allows, instead of at its usual size. */
    default boolean isUpClose() {
        return false;
    }

    /** Whether the app wants to be left, for an app without the bars. */
    default boolean isDone() {
        return false;
    }

    /** Called once when the app shows, after the one before it was closed. */
    default void opened() {}

    /** Called once when the app is left, whether by going home or by putting the phone away. */
    default void closed() {}
}
