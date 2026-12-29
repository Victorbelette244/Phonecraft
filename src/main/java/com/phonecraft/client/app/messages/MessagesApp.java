package com.phonecraft.client.app.messages;

import com.phonecraft.PhoneItem;
import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.Device;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhoneTextField;
import com.phonecraft.client.PhoneUi;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.client.app.AppView;
import com.phonecraft.data.Conversation;
import com.phonecraft.data.Group;
import com.phonecraft.data.PhoneMessage;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** The list of conversations, and the page to write to a number that is not in it. */
public final class MessagesApp implements AppView {
    private static final int LIST_TOP = 18;
    private static final int ROW = 27;
    private static final int NUMBER_LENGTH = 7;
    private static final String[] KEYS = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "<", "0", "OK"};
    private static Area newArea() {
        return new Area(4, AppArea.height() - 20, (AppArea.width() - 10) / 2, 18);
    }
    private static Area newGroupArea() {
        return new Area(AppArea.width() - 4 - newArea().width(), newArea().y(), newArea().width(), 18);
    }
    private static Area numberBoxArea() {
        return new Area(8, 22, AppArea.width() - 16, 18);
    }

    private final PhoneUi phone;
    private final UUID attachment;
    private final PhoneTextField number =
            new PhoneTextField(NUMBER_LENGTH, true, Component.translatable("phonecraft.messages.number_hint"));
    private boolean dialing;
    private int scroll;

    /** The attachment, if not null, is a photo to send to the conversation that gets chosen. */
    public MessagesApp(PhoneUi phone, UUID attachment) {
        this.phone = phone;
        this.attachment = attachment;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (dialing) {
            PhoneDraw.header(graphics, Component.translatable("phonecraft.messages.new"));
            number.render(graphics, numberBoxArea());
            for (int i = 0; i < KEYS.length; i++) {
                PhoneDraw.button(graphics, key(i), Component.literal(KEYS[i]), mouseX, mouseY);
            }
            return;
        }
        List<Conversation> conversations = ClientPhone.conversations();
        for (int i = 0; i < conversations.size(); i++) {
            Area area = row(i);
            if (area.y() + area.height() > 0 && area.y() < newArea().y()) {
                renderRow(graphics, conversations.get(i), area, area.contains(mouseX, mouseY) && mouseY < newArea().y() - 2);
            }
        }
        if (conversations.isEmpty()) {
            PhoneDraw.centered(graphics, Component.translatable("phonecraft.messages.empty"),
                    AppArea.width() / 2, AppArea.height() / 2 - 14, AppArea.width() - 8, Theme.muted(), false);
        }
        graphics.fill(0, newArea().y() - 2, AppArea.width(), AppArea.height(), Theme.background());
        PhoneDraw.button(graphics, newArea(), Component.translatable("phonecraft.messages.new_text"), mouseX, mouseY);
        PhoneDraw.button(graphics, newGroupArea(), Component.translatable("phonecraft.messages.new_group"), mouseX, mouseY);
        PhoneDraw.header(graphics, Component.translatable(
                attachment == null ? "phonecraft.app.messages" : "phonecraft.messages.send_to"));
    }

    private static void renderRow(GuiGraphics graphics, Conversation conversation, Area area, boolean hovered) {
        PhoneDraw.panel(graphics, area.x(), area.y(), area.width(), area.height(), hovered ? Theme.hover() : Theme.surface(), Theme.shade());
        String name = conversation.name().isEmpty() ? PhoneItem.format(conversation.peer()) : conversation.name();
        boolean unread = conversation.unread() > 0;
        PhoneDraw.text(graphics, Component.literal(name), area.x() + 5, area.y() + 4, area.width() - 40, Theme.text());
        PhoneDraw.text(graphics, lastText(conversation), area.x() + 5, area.y() + 14,
                area.width() - (unread ? 26 : 10), unread ? Theme.highlight() : Theme.muted());
        Component time = PhoneDraw.clock(conversation.last().time());
        PhoneDraw.text(graphics, time, area.x() + area.width() - 5 - PhoneDraw.width(time), area.y() + 4, 40, Theme.muted());
        if (unread) {
            PhoneDraw.badge(graphics, area.x() + area.width() - 5, area.y() + 13, conversation.unread());
        }
    }

    /** In a group, this says who wrote it. */
    private static Component lastText(Conversation conversation) {
        PhoneMessage last = conversation.last();
        String own = Device.current().numberInUse();
        Component text = ClientPhone.preview(last, own);
        return !Group.isId(conversation.peer()) || last.event().isPresent() || last.from().equals(own) ? text
                : Component.literal(ClientPhone.nameOf(last.from()) + ": ").append(text);
    }

    private Area row(int index) {
        return new Area(4, LIST_TOP + index * ROW - scroll, AppArea.width() - 8, ROW - 1);
    }

    private static Area key(int index) {
        // Two rows of six where there is little height.
        int columns = AppArea.isShort() ? 6 : 3;
        int step = AppArea.isShort() ? 30 : 36;
        int left = (AppArea.width() - columns * step + 2) / 2;
        return new Area(left + index % columns * step, 46 + index / columns * 32, step - 2, 29);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (dialing) {
            for (int i = 0; i < KEYS.length; i++) {
                if (key(i).contains(x, y)) {
                    RingtonePlayer.tap();
                    press(KEYS[i]);
                }
            }
            return true;
        }
        if (newArea().contains(x, y)) {
            RingtonePlayer.tap();
            dialing = true;
            return true;
        }
        if (newGroupArea().contains(x, y)) {
            RingtonePlayer.tap();
            phone.show(new GroupEditor(phone, null, List.of()));
            return true;
        }
        List<Conversation> conversations = ClientPhone.conversations();
        for (int i = 0; i < conversations.size() && y >= LIST_TOP && y < newArea().y() - 2; i++) {
            if (row(i).contains(x, y)) {
                RingtonePlayer.tap();
                open(conversations.get(i).peer());
                break;
            }
        }
        return true;
    }

    private void press(String key) {
        switch (key) {
            case "<" -> number.backspace();
            case "OK" -> dial();
            default -> number.insert(key);
        }
    }

    private void dial() {
        if (number.text().length() == NUMBER_LENGTH) {
            open(number.text());
        }
    }

    private void open(String peer) {
        phone.show(new ThreadView(phone, peer, attachment));
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        int bottom = LIST_TOP + ClientPhone.conversations().size() * ROW;
        scroll = Math.clamp(scroll - (int) (amount * ROW / 2), 0, Math.max(0, bottom - newArea().y() + 4));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (!dialing) {
            return false;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            dial();
            return true;
        }
        return number.keyPressed(key);
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        return dialing && number.charTyped(character);
    }

    @Override
    public boolean back() {
        boolean wasDialing = dialing;
        dialing = false;
        return wasDialing;
    }
}
