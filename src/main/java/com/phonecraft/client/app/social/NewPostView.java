package com.phonecraft.client.app.social;

import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhoneTextField;
import com.phonecraft.client.PhoneUi;
import com.phonecraft.client.PhotoTextures;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.app.AppView;
import com.phonecraft.data.Post;
import com.phonecraft.network.Packets;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Write something about a photo and post it. */
final class NewPostView implements AppView {
    private static Area boxArea() {
        return AppArea.isShort() ? new Area(46, 21, AppArea.width() - 51, 60) : new Area(5, 74, AppArea.width() - 10, 62);
    }
    private static Area postArea() {
        return new Area(5, boxArea().y() + boxArea().height() + 5, AppArea.width() - 10, 18);
    }

    private final PhoneUi phone;
    private final UUID photo;
    private final PhoneTextField caption =
            new PhoneTextField(Post.MAX_CAPTION, false, Component.translatable("phonecraft.social.caption"));

    NewPostView(PhoneUi phone, UUID photo) {
        this.phone = phone;
        this.photo = photo;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        PhoneDraw.header(graphics, Component.translatable("phonecraft.social.new"));
        PhotoTextures.drawThumbnail(graphics, photo, AppArea.isShort() ? 5 : (AppArea.width() - PhotoTextures.THUMB_WIDTH) / 2, 21);
        caption.renderWrapped(graphics, boxArea());
        PhoneDraw.button(graphics, postArea(), Component.translatable("phonecraft.social.post"), mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (postArea().contains(x, y)) {
            RingtonePlayer.tap();
            ClientPhone.send(number -> new Packets.CreatePost(number, photo, caption.text()));
            phone.show(new SocialApp(phone));
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        return caption.keyPressed(key);
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        return caption.charTyped(character);
    }

    @Override
    public boolean back() {
        phone.show(new SocialApp(phone));
        return true;
    }
}
