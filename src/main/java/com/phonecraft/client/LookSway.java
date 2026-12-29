package com.phonecraft.client;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

/** While the player looks around, there is no mouse for a device to turn to. It sways the way they look instead. */
final class LookSway {
    /** At how many degrees per second it turns as far as it does. */
    private static final float FULL = 250;

    private float yaw;
    private float pitch;
    private long lastFrame;
    private float x;
    private float y;

    void follow() {
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        long now = System.nanoTime();
        float reach = lastFrame == 0 ? Float.MAX_VALUE : Math.max(0.001F, (now - lastFrame) / 1e9F) * FULL;
        x = Math.clamp(Mth.wrapDegrees(camera.getYRot() - yaw) / reach, -1, 1);
        y = Math.clamp((camera.getXRot() - pitch) / reach, -1, 1);
        yaw = camera.getYRot();
        pitch = camera.getXRot();
        lastFrame = now;
    }

    /** Where the mouse would be for this, in a window of this size. */
    int mouseX(int width) {
        return Math.round(width / 2F * (1 + x));
    }

    int mouseY(int height) {
        return Math.round(height / 2F * (1 + y));
    }
}
