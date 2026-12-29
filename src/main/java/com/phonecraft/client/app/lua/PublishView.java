package com.phonecraft.client.app.lua;

import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhoneTextField;
import com.phonecraft.client.PhoneUi;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.client.app.AppView;
import com.phonecraft.data.AppInfo;
import com.phonecraft.data.Listing;
import com.phonecraft.network.Packets;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** Describe one of your apps and put it in the store. Doing it again updates it there. */
final class PublishView implements AppView {
    private static Area boxArea() {
        return new Area(5, 40, AppArea.width() - 10, Math.min(92, AppArea.height() - 66));
    }
    private static Area publishArea() {
        return new Area(5, boxArea().y() + boxArea().height() + 5, AppArea.width() - 10, 18);
    }

    private final PhoneUi phone;
    private final AppInfo app;
    private final PhoneTextField description =
            new PhoneTextField(Listing.MAX_DESCRIPTION, false, Component.translatable("phonecraft.store.hint"));

    PublishView(PhoneUi phone, AppInfo app) {
        this.phone = phone;
        this.app = app;
        UUID player = Minecraft.getInstance().player.getUUID();
        ClientPhone.listings().stream().filter(listing -> listing.owner().equals(player) && listing.name().equals(app.name()))
                .findFirst().ifPresent(listing -> description.set(listing.description()));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        PhoneDraw.header(graphics, Component.literal(app.name()));
        int y = 20;
        for (FormattedCharSequence line : PhoneDraw.wrap(Component.translatable("phonecraft.store.describe").getString(), AppArea.width() - 12)) {
            PhoneDraw.line(graphics, line, 6, y, Theme.muted());
            y += 9;
        }
        description.renderWrapped(graphics, boxArea());
        PhoneDraw.button(graphics, publishArea(), Component.translatable("phonecraft.store.publish"), mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (publishArea().contains(x, y) && !description.text().isBlank()) {
            RingtonePlayer.tap();
            ClientPhone.send(number -> new Packets.Publish(number, app.name(), description.text()));
            phone.show(new StoreApp(phone));
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        return description.keyPressed(key);
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        return description.charTyped(character);
    }

    @Override
    public boolean back() {
        phone.show(new AppsApp(phone));
        return true;
    }
}
