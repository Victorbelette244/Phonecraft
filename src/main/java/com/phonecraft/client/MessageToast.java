package com.phonecraft.client;

import com.phonecraft.PhoneCraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** The notification in the corner of the screen when a text or money arrives, or something happens in a game. */
public record MessageToast(ResourceLocation icon, Component sender, Component text) implements Toast {
    static final ResourceLocation TEXT = PhoneCraft.id("textures/app/messages.png");
    static final ResourceLocation MONEY = ResourceLocation.withDefaultNamespace("textures/item/diamond.png");
    private static final long SHOWN_MILLIS = 5000;

    @Override
    public Visibility render(GuiGraphics graphics, ToastComponent toasts, long shownFor) {
        PhoneDraw.panel(graphics, 0, 0, width(), height(), Theme.background(), Theme.field());
        graphics.blit(icon, 7, 7, 0, 0, 16, 16, 16, 16);
        PhoneDraw.text(graphics, sender, 30, 6, width() - 36, Theme.highlight());
        PhoneDraw.text(graphics, text, 30, 17, width() - 36, Theme.text());
        return shownFor < SHOWN_MILLIS * toasts.getNotificationDisplayTimeMultiplier() ? Visibility.SHOW : Visibility.HIDE;
    }
}
