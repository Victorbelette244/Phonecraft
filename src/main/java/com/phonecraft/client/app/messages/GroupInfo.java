package com.phonecraft.client.app.messages;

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
import com.phonecraft.data.PhoneStorage;
import com.phonecraft.network.Packets;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** The page about a group: its name, who is in it, and leaving it. */
final class GroupInfo implements AppView {
    private static final int LIST_TOP = 39;
    private static final int ROW = 17;

    private final PhoneUi phone;
    private final String group;
    private final PhoneTextField name = new PhoneTextField(PhoneStorage.MAX_NAME, false, Component.translatable("phonecraft.group.name"));
    private boolean nameLoaded;
    /** Whom the next click removes, or an empty text. That is this phone's own number for leaving. */
    private String removing = "";
    private int scroll;

    GroupInfo(PhoneUi phone, String group) {
        this.phone = phone;
        this.group = group;
    }

    private static Area nameArea() {
        return new Area(4, 18, AppArea.width() - 48, 18);
    }

    private static Area saveArea() {
        return new Area(AppArea.width() - 42, 18, 38, 18);
    }

    private static Area addArea() {
        return new Area(4, AppArea.height() - 20, (AppArea.width() - 10) / 2, 18);
    }

    private static Area leaveArea() {
        return new Area(AppArea.width() - 4 - addArea().width(), addArea().y(), addArea().width(), 18);
    }

    private Area row(int index) {
        return new Area(4, LIST_TOP + index * ROW - scroll, AppArea.width() - 8, ROW - 1);
    }

    private static Area removeArea(Area row) {
        return new Area(row.x() + row.width() - 16, row.y(), 16, row.height());
    }

    private static String own() {
        return Device.current().numberInUse();
    }

    /** The owner can remove everyone else. */
    private static boolean canRemove(String member) {
        return ClientPhone.members().getFirst().equals(own()) && !member.equals(own());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        List<String> members = ClientPhone.members();
        if (!nameLoaded && !members.isEmpty()) {
            nameLoaded = true;
            name.set(ClientPhone.openName());
        }
        scroll = Math.clamp(scroll, 0, Math.max(0, members.size() * ROW - (addArea().y() - 2 - LIST_TOP)));
        for (int i = 0; i < members.size(); i++) {
            Area area = row(i);
            if (area.y() + area.height() < LIST_TOP || area.y() > addArea().y()) {
                continue;
            }
            String member = members.get(i);
            boolean mine = member.equals(own());
            PhoneDraw.row(graphics, area, !mine && area.contains(mouseX, mouseY) && mouseY >= LIST_TOP && mouseY < addArea().y() - 2);
            Component shown = mine ? Component.translatable("phonecraft.group.you") : Component.literal(ClientPhone.nameOf(member));
            PhoneDraw.text(graphics, shown, area.x() + 5, area.y() + 4, area.width() - 40, Theme.text());
            if (canRemove(member)) {
                boolean sure = member.equals(removing);
                PhoneDraw.centered(graphics, Component.literal(sure ? "?" : "x"), removeArea(area).x() + 8, area.y() + 4, 12, 0xFFE0485A, false);
            } else if (i == 0) {
                Component owner = Component.translatable("phonecraft.group.owner");
                PhoneDraw.text(graphics, owner, area.x() + area.width() - 5 - PhoneDraw.width(owner), area.y() + 4, 40, Theme.muted());
            }
        }
        graphics.fill(0, 0, AppArea.width(), LIST_TOP - 1, Theme.background());
        PhoneDraw.header(graphics, Component.translatable("phonecraft.messages.group"));
        name.render(graphics, nameArea());
        PhoneDraw.button(graphics, saveArea(), Component.translatable("phonecraft.messages.save"), mouseX, mouseY);
        graphics.fill(0, addArea().y() - 2, AppArea.width(), AppArea.height(), Theme.background());
        PhoneDraw.button(graphics, addArea(), Component.translatable("phonecraft.group.add"), mouseX, mouseY);
        PhoneDraw.button(graphics, leaveArea(), Component.translatable(
                !removing.isEmpty() && removing.equals(own()) ? "phonecraft.group.sure" : "phonecraft.group.leave"), mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        List<String> members = ClientPhone.members();
        if (members.isEmpty()) {
            return true;
        }
        String wasRemoving = removing;
        removing = "";
        if (saveArea().contains(x, y)) {
            save();
        } else if (addArea().contains(x, y)) {
            RingtonePlayer.tap();
            phone.show(new GroupEditor(phone, group, members));
        } else if (leaveArea().contains(x, y)) {
            if (remove(own(), wasRemoving)) {
                phone.show(new MessagesApp(phone, null));
            }
        } else if (y >= LIST_TOP && y < addArea().y() - 2) {
            for (int i = 0; i < members.size(); i++) {
                String member = members.get(i);
                if (row(i).contains(x, y) && !member.equals(own())) {
                    if (canRemove(member) && removeArea(row(i)).contains(x, y)) {
                        remove(member, wasRemoving);
                    } else {
                        RingtonePlayer.tap();
                        phone.show(new ThreadView(phone, member, null));
                    }
                    break;
                }
            }
        }
        return true;
    }

    /** Asks at the first click. Returns whether this was the second. */
    private boolean remove(String member, String wasRemoving) {
        RingtonePlayer.tap();
        if (!member.equals(wasRemoving)) {
            removing = member;
            return false;
        }
        ClientPhone.send(number -> new Packets.RemoveMember(number, group, member));
        return true;
    }

    private void save() {
        RingtonePlayer.tap();
        ClientPhone.send(number -> new Packets.NameContact(number, group, name.text()));
        phone.show(new ThreadView(phone, group, null));
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        scroll -= (int) (amount * ROW);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            save();
            return true;
        }
        return name.keyPressed(key);
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        return name.charTyped(character);
    }

    @Override
    public boolean back() {
        phone.show(new ThreadView(phone, group, null));
        return true;
    }

    @Override
    public void opened() {
        ClientPhone.openThread(group);
    }

    @Override
    public void closed() {
        ClientPhone.closeThread();
    }
}
