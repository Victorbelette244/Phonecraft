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
import com.phonecraft.data.Conversation;
import com.phonecraft.data.Group;
import com.phonecraft.data.PhoneStorage;
import com.phonecraft.network.Packets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** Chooses who is in a new group, or who else joins one. Known numbers are in a list, and any other can be typed. */
final class GroupEditor implements AppView {
    private static final int ROW = 17;
    private static final int NUMBER_LENGTH = 7;

    private final PhoneUi phone;
    /** The group to add to, or null for a new one. */
    private final String group;
    private final List<String> already;
    private final PhoneTextField name = new PhoneTextField(PhoneStorage.MAX_NAME, false, Component.translatable("phonecraft.group.name"));
    private final PhoneTextField number = new PhoneTextField(NUMBER_LENGTH, true, Component.translatable("phonecraft.messages.number_hint"));
    private final List<String> chosen = new ArrayList<>();
    /** Numbers that were typed. */
    private final List<String> typed = new ArrayList<>();
    private boolean typingName;
    private int scroll;

    GroupEditor(PhoneUi phone, String group, List<String> already) {
        this.phone = phone;
        this.group = group;
        this.already = already;
        typingName = group == null;
    }

    // Places

    private static Area nameArea() {
        return new Area(4, 18, AppArea.isShort() ? AppArea.width() / 2 - 6 : AppArea.width() - 8, 18);
    }

    /** Beside the name where there is little height. */
    private Area numberArea() {
        if (group != null) {
            return new Area(4, 18, AppArea.width() - 28, 18);
        }
        return AppArea.isShort() ? new Area(AppArea.width() / 2, 18, AppArea.width() / 2 - 24, 18) : new Area(4, 38, AppArea.width() - 28, 18);
    }

    private Area addArea() {
        return new Area(AppArea.width() - 22, numberArea().y(), 18, 18);
    }

    private static Area doneArea() {
        return new Area(4, AppArea.height() - 20, AppArea.width() - 8, 18);
    }

    private int listTop() {
        return numberArea().y() + 20;
    }

    private Area row(int index) {
        return new Area(4, listTop() + index * ROW - scroll, AppArea.width() - 8, ROW - 1);
    }

    // Who there is

    /** Typed numbers, then those with a name, then others this phone has written with. */
    private List<String> known() {
        List<String> numbers = new ArrayList<>(typed);
        ClientPhone.contacts().entrySet().stream().sorted((a, b) -> a.getValue().compareToIgnoreCase(b.getValue()))
                .forEach(contact -> numbers.add(contact.getKey()));
        ClientPhone.conversations().stream().map(Conversation::peer).filter(peer -> !Group.isId(peer)).forEach(numbers::add);
        return numbers.stream().distinct().filter(this::canJoin).toList();
    }

    private boolean canJoin(String other) {
        return !already.contains(other) && !other.equals(Device.current().numberInUse());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        List<String> known = known();
        scroll = Math.clamp(scroll, 0, Math.max(0, known.size() * ROW - (doneArea().y() - 2 - listTop())));
        for (int i = 0; i < known.size(); i++) {
            Area area = row(i);
            if (area.y() + area.height() < listTop() || area.y() > doneArea().y()) {
                continue;
            }
            PhoneDraw.row(graphics, area, area.contains(mouseX, mouseY) && mouseY >= listTop() && mouseY < doneArea().y() - 2);
            PhoneDraw.panel(graphics, area.x() + 4, area.y() + 3, 9, 9, Theme.field(), Theme.field());
            if (chosen.contains(known.get(i))) {
                graphics.fill(area.x() + 6, area.y() + 5, area.x() + 11, area.y() + 10, Theme.accentText());
            }
            PhoneDraw.text(graphics, Component.literal(ClientPhone.nameOf(known.get(i))), area.x() + 17, area.y() + 4, area.width() - 22, Theme.text());
        }
        if (known.isEmpty()) {
            PhoneDraw.centered(graphics, Component.translatable("phonecraft.group.nobody"), AppArea.width() / 2, listTop() + 12,
                    AppArea.width() - 8, Theme.muted(), false);
        }
        graphics.fill(0, 0, AppArea.width(), listTop() - 1, Theme.background());
        PhoneDraw.header(graphics, Component.translatable(group == null ? "phonecraft.group.new" : "phonecraft.group.add"));
        if (group == null) {
            name.render(graphics, nameArea(), typingName);
        }
        number.render(graphics, numberArea(), !typingName);
        PhoneDraw.button(graphics, addArea(), Component.literal("+"), mouseX, mouseY);
        graphics.fill(0, doneArea().y() - 2, AppArea.width(), AppArea.height(), Theme.background());
        PhoneDraw.button(graphics, doneArea(), Component.translatable(group == null ? "phonecraft.group.create" : "phonecraft.group.add_count",
                chosen.size()), mouseX, mouseY);
    }

    // Input

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (doneArea().contains(x, y)) {
            finish();
        } else if (addArea().contains(x, y)) {
            RingtonePlayer.tap();
            addTyped();
        } else if (numberArea().contains(x, y)) {
            typingName = false;
        } else if (group == null && nameArea().contains(x, y)) {
            typingName = true;
        } else if (y >= listTop() && y < doneArea().y() - 2) {
            List<String> known = known();
            for (int i = 0; i < known.size(); i++) {
                if (row(i).contains(x, y)) {
                    RingtonePlayer.tap();
                    if (!chosen.remove(known.get(i))) {
                        choose(known.get(i));
                    }
                }
            }
        }
        return true;
    }

    /** Leaves room for the owner of a new group. */
    private void choose(String other) {
        if (chosen.size() + Math.max(1, already.size()) < Group.MAX_MEMBERS) {
            chosen.add(other);
        } else {
            ClientPhone.showNotice(Component.translatable("phonecraft.notice.group_full"));
        }
    }

    private void addTyped() {
        String other = number.text();
        if (other.length() != NUMBER_LENGTH || !canJoin(other)) {
            return;
        }
        number.set("");
        scroll = 0;
        if (!known().contains(other)) {
            typed.addFirst(other);
        }
        if (!chosen.contains(other)) {
            choose(other);
        }
    }

    private void finish() {
        addTyped(); // A number that is still in the box was meant to be in the group.
        if (chosen.isEmpty()) {
            ClientPhone.showNotice(Component.translatable("phonecraft.group.choose"));
            return;
        }
        RingtonePlayer.tap();
        if (group == null) {
            String title = name.text().isBlank() ? Component.translatable("phonecraft.messages.group").getString() : name.text();
            ClientPhone.send(own -> new Packets.CreateGroup(own, title, chosen));
            phone.show(new MessagesApp(phone, null));
        } else {
            ClientPhone.send(own -> new Packets.AddMembers(own, group, chosen));
            phone.show(new GroupInfo(phone, group));
        }
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        scroll -= (int) (amount * ROW);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            if (typingName) {
                typingName = false;
            } else {
                addTyped();
            }
            return true;
        }
        return (typingName ? name : number).keyPressed(key);
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        return (typingName ? name : number).charTyped(character);
    }

    @Override
    public boolean back() {
        phone.show(group == null ? new MessagesApp(phone, null) : new GroupInfo(phone, group));
        return true;
    }
}
