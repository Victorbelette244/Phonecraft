package com.phonecraft.client;

import com.phonecraft.network.Packets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.MultiLineLabel;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** Asks on the first join whether to download the built-in AI. Leaving with Escape asks again at the next join. */
public final class AiChoiceScreen extends Screen {
    private static final int TEXT_WIDTH = 300;
    private static final int BUTTON_WIDTH = 200;
    private static boolean pending;

    private MultiLineLabel text = MultiLineLabel.EMPTY;
    private boolean download;

    private AiChoiceScreen() {
        super(Component.translatable("phonecraft.ai_choice.title"));
    }

    static void setPending(boolean ask) {
        pending = ask;
    }

    /** Opens as soon as the world is there and nothing else is on the screen. */
    static void openIfPending() {
        Minecraft minecraft = Minecraft.getInstance();
        if (pending && minecraft.player != null && minecraft.screen == null && minecraft.getOverlay() == null) {
            pending = false;
            minecraft.setScreen(new AiChoiceScreen());
        }
    }

    @Override
    protected void init() {
        text = MultiLineLabel.create(font, Component.translatable("phonecraft.ai_choice.text"), TEXT_WIDTH);
        int left = (width - BUTTON_WIDTH) / 2;
        int top = height / 2 + 20;
        addRenderableWidget(CycleButton.onOffBuilder(download).create(left, top, BUTTON_WIDTH, 20,
                Component.translatable("phonecraft.ai_choice.download"), (button, value) -> download = value));
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> {
            PacketDistributor.sendToServer(new Packets.SetBuiltInAi(download));
            onClose();
        }).bounds(left, top + 26, BUTTON_WIDTH, 20).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, height / 2 - 70, 0xFFFFFF);
        text.renderCentered(graphics, width / 2, height / 2 - 50, 10, 0xC8CEDB);
    }
}
