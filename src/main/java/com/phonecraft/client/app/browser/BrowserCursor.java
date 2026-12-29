package com.phonecraft.client.app.browser;

import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/** The shape that a web page gives the mouse, such as a hand over a link. */
public final class BrowserCursor {
    /** A screen on which the mouse can be over a web page. */
    public interface Shown {}

    /** The shapes that a laptop can show. */
    public enum Shape { ARROW, HAND, TEXT }

    private static boolean changed;

    private BrowserCursor() {}

    /**
     * Changes the shape, unless the mouse is not on a page: while playing, the game holds it to look around. The page of a
     * television or of the phone in the offhand can change its shape at any time.
     */
    static void show(Runnable change) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof Shown && !minecraft.mouseHandler.isMouseGrabbed()) {
            changed = true;
            change.run();
        }
    }

    /** Back to the arrow, because a screen closes. */
    public static void reset() {
        if (changed) {
            changed = false;
            GLFW.glfwSetCursor(Minecraft.getInstance().getWindow().getWindow(), 0);
        }
    }
}
