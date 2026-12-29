package com.phonecraft.client;

import com.phonecraft.PhoneCraft;
import com.phonecraft.data.MotionAlerts;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** The notification in the corner of the screen when someone walks by a camera, with the photo. */
record MotionToast(MotionAlerts.Alert alert) implements Toast {
    private static final ResourceLocation ICON = PhoneCraft.id("textures/app/cameras.png");
    private static final long SHOWN_MILLIS = 7000;

    @Override
    public int height() {
        return alert.photo() ? PhotoTextures.THUMB_HEIGHT + 12 : 32;
    }

    @Override
    public Visibility render(GuiGraphics graphics, ToastComponent toasts, long shownFor) {
        PhoneDraw.panel(graphics, 0, 0, width(), height(), Theme.background(), Theme.field());
        int x = 30;
        if (alert.photo()) {
            PhotoTextures.drawThumbnail(graphics, alert.id(), 6, 5);
            x = 6 + PhotoTextures.THUMB_WIDTH + 6;
            graphics.blit(ICON, x, 36, 0, 0, 16, 16, 16, 16);
        } else {
            graphics.blit(ICON, 7, 7, 0, 0, 16, 16, 16, 16);
        }
        PhoneDraw.text(graphics, Component.literal(alert.camera()), x, 6, width() - x - 6, Theme.highlight());
        PhoneDraw.text(graphics, Component.translatable("phonecraft.cameras.alerts.passed", alert.who()), x, 17, width() - x - 6, Theme.text());
        return shownFor < SHOWN_MILLIS * toasts.getNotificationDisplayTimeMultiplier() ? Visibility.SHOW : Visibility.HIDE;
    }
}
