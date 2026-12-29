package com.phonecraft.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/** Holds the mouse in place while a game on a device wants to be told how it moves, as when the player looks around. */
public final class MouseCatch {
    /** What has the mouse. */
    public interface Holder {
        boolean wantsMouse();

        /** Is told when it gets the mouse, and when it loses it. */
        void mouseCaught(boolean caught);

        void mouseTurned(double x, double y);
    }

    /** The mouse can jump just after it was caught. */
    private static final int FRAMES_TO_SETTLE = 3;
    /** How far the game turns for a move of the mouse, in degrees. */
    private static final double TURN = 0.15;

    private final Holder holder;
    private boolean caught;
    private int frames;
    private double lastX;
    private double lastY;

    public MouseCatch(Holder holder) {
        this.holder = holder;
    }

    public boolean isCaught() {
        return caught;
    }

    /** Must be called for every picture. */
    public void follow() {
        Minecraft minecraft = Minecraft.getInstance();
        if (!caught) {
            if (holder.wantsMouse() && minecraft.isWindowActive()) {
                caught = true;
                frames = 0;
                set(GLFW.GLFW_CURSOR_DISABLED);
                holder.mouseCaught(true);
            }
            return;
        }
        if (!holder.wantsMouse() || !minecraft.isWindowActive()) {
            release();
            return;
        }
        double x = minecraft.mouseHandler.xpos();
        double y = minecraft.mouseHandler.ypos();
        if (++frames > FRAMES_TO_SETTLE && (x != lastX || y != lastY)) {
            double speed = minecraft.options.sensitivity().get() * 0.6 + 0.2;
            double turn = speed * speed * speed * 8 * TURN;
            holder.mouseTurned((x - lastX) * turn, (y - lastY) * turn * (minecraft.options.invertYMouse().get() ? -1 : 1));
        }
        lastX = x;
        lastY = y;
    }

    public void release() {
        if (caught) {
            caught = false;
            set(GLFW.GLFW_CURSOR_NORMAL);
            holder.mouseCaught(false);
        }
    }

    private static void set(int mode) {
        var window = Minecraft.getInstance().getWindow();
        InputConstants.grabOrReleaseMouse(window.getWindow(), mode, window.getScreenWidth() / 2.0, window.getScreenHeight() / 2.0);
    }
}
