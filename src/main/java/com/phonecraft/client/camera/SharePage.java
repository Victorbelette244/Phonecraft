package com.phonecraft.client.camera;

import com.phonecraft.camera.CameraRegistry;
import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhoneTextField;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.network.Packets;
import com.phonecraft.network.Packets.UseCameras.Action;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** Where the owner of a camera names it, copies its ID and chooses who else may watch it. Others can only take it off their list. */
final class SharePage {
    private static final int TOP = 18;
    private static final int STEP = 21;
    private static final int ROW = 17;

    private final PhoneTextField name = new PhoneTextField(CameraRegistry.MAX_NAME, false, Component.translatable("phonecraft.cameras.name"));
    private int scroll;
    /** The button that was pressed once, and does what it says when it is pressed again. */
    private Action asked;

    /** Someone in the list, or everyone for the one without an id. */
    private record Person(UUID id, String name, boolean chosen) {}

    SharePage(String oldName) {
        name.set(oldName);
    }

    private Area nameArea() {
        return new Area(4, TOP - scroll, AppArea.width() - 48, 18);
    }

    private Area saveArea() {
        return new Area(AppArea.width() - 42, TOP - scroll, 38, 18);
    }

    private Area codeArea() {
        return new Area(4, TOP + STEP - scroll, AppArea.width() - 48, 18);
    }

    private Area copyArea() {
        return new Area(AppArea.width() - 42, TOP + STEP - scroll, 38, 18);
    }

    private Area newCodeArea() {
        return new Area(4, TOP + 2 * STEP - scroll, AppArea.width() / 2 - 5, 18);
    }

    private Area unlinkArea(Packets.CameraInfo camera) {
        return camera.code().isEmpty() ? new Area(4, TOP + STEP - scroll, AppArea.width() - 8, 18)
                : new Area(AppArea.width() / 2 + 1, TOP + 2 * STEP - scroll, AppArea.width() / 2 - 5, 18);
    }

    private int listTop(Packets.CameraInfo camera) {
        return TOP + (camera.code().isEmpty() ? 2 : 3) * STEP - scroll;
    }

    private Area row(Packets.CameraInfo camera, int index) {
        return new Area(4, listTop(camera) + index * ROW, AppArea.width() - 8, ROW - 1);
    }

    /** Everyone, then those who are online and those it is already shared with. */
    private static List<Person> people(Packets.CameraInfo camera) {
        Map<UUID, String> names = new HashMap<>(camera.shared());
        Minecraft.getInstance().getConnection().getOnlinePlayers().forEach(player -> names.put(player.getProfile().getId(), player.getProfile().getName()));
        List<Person> people = new ArrayList<>();
        names.forEach((id, playerName) -> {
            if (!playerName.equals(camera.ownerName())) {
                people.add(new Person(id, playerName, camera.shared().containsKey(id)));
            }
        });
        people.sort((first, second) -> String.CASE_INSENSITIVE_ORDER.compare(first.name, second.name));
        people.addFirst(new Person(null, Component.translatable("phonecraft.cameras.everyone").getString(), camera.everyone()));
        return people;
    }

    void render(GuiGraphics graphics, Packets.CameraInfo camera, int mouseX, int mouseY) {
        List<Person> people = camera.own() ? people(camera) : List.of();
        scroll = Math.clamp(scroll, 0, Math.max(0, listTop(camera) + scroll + people.size() * ROW - AppArea.height()));
        for (int i = 0; i < people.size(); i++) {
            Area area = row(camera, i);
            if (area.y() + area.height() < TOP || area.y() > AppArea.height()) {
                continue;
            }
            Person person = people.get(i);
            PhoneDraw.row(graphics, area, area.contains(mouseX, mouseY) && mouseY >= TOP);
            PhoneDraw.text(graphics, Component.literal(person.name), area.x() + 5, area.y() + 4, area.width() - 24, Theme.text());
            if (person.chosen) {
                PhoneDraw.check(graphics, area.x() + area.width() - 14, area.y() + 2);
            }
        }
        if (camera.own()) {
            name.render(graphics, nameArea());
            PhoneDraw.button(graphics, saveArea(), Component.translatable("phonecraft.messages.save"), mouseX, mouseY);
        } else {
            PhoneDraw.centered(graphics, Component.translatable("phonecraft.cameras.by", camera.ownerName()),
                    AppArea.width() / 2, TOP + 5 - scroll, AppArea.width() - 8, Theme.muted(), false);
        }
        if (!camera.code().isEmpty()) {
            Area area = codeArea();
            PhoneDraw.text(graphics, Component.translatable("phonecraft.cameras.code_is", camera.code()), area.x() + 5, area.y() + 5, area.width() - 6, Theme.text());
            PhoneDraw.button(graphics, copyArea(), Component.translatable("phonecraft.cameras.copy"), mouseX, mouseY);
            PhoneDraw.button(graphics, newCodeArea(), label(Action.NEW_CODE, "phonecraft.cameras.new_code"), mouseX, mouseY);
        }
        PhoneDraw.button(graphics, unlinkArea(camera), label(Action.UNLINK, "phonecraft.cameras.unlink"), mouseX, mouseY);
        PhoneDraw.header(graphics, camera.own() ? Component.translatable("phonecraft.cameras.share") : Component.literal(camera.name()));
    }

    private Component label(Action action, String key) {
        return Component.translatable(asked == action ? "phonecraft.gallery.confirm" : key);
    }

    /** Returns whether it was pressed for the second time. */
    private boolean confirm(Action action) {
        RingtonePlayer.tap();
        boolean again = asked == action;
        asked = again ? null : action;
        return again;
    }

    void mouseClicked(Packets.CameraInfo camera, double x, double y) {
        if (y < TOP) {
            return;
        }
        if (unlinkArea(camera).contains(x, y)) {
            if (confirm(Action.UNLINK)) {
                ClientPhone.useCameras(Action.UNLINK, camera.id(), "", null);
            }
            return;
        }
        if (!camera.code().isEmpty() && newCodeArea().contains(x, y)) {
            if (confirm(Action.NEW_CODE)) {
                ClientPhone.useCameras(Action.NEW_CODE, camera.id(), "", null);
                ClientPhone.showNotice(Component.translatable("phonecraft.cameras.code_changed"));
            }
            return;
        }
        asked = null;
        if (!camera.own()) {
            return;
        }
        if (saveArea().contains(x, y)) {
            save(camera.id());
            return;
        }
        if (!camera.code().isEmpty() && copyArea().contains(x, y)) {
            RingtonePlayer.tap();
            Minecraft.getInstance().keyboardHandler.setClipboard(camera.code());
            ClientPhone.showNotice(Component.translatable("phonecraft.cameras.copied"));
            return;
        }
        List<Person> people = people(camera);
        for (int i = 0; i < people.size(); i++) {
            if (row(camera, i).contains(x, y)) {
                RingtonePlayer.tap();
                Person person = people.get(i);
                if (person.id == null) {
                    ClientPhone.useCameras(person.chosen ? Action.EVERYONE_OFF : Action.EVERYONE_ON, camera.id(), "", null);
                } else {
                    ClientPhone.useCameras(person.chosen ? Action.UNSHARE : Action.SHARE, camera.id(), "", person.id);
                }
                return;
            }
        }
    }

    private void save(UUID camera) {
        RingtonePlayer.tap();
        ClientPhone.useCameras(Action.RENAME, camera, name.text(), null);
        ClientPhone.showNotice(Component.translatable("phonecraft.cameras.saved"));
    }

    void mouseScrolled(double amount) {
        scroll -= (int) (amount * 12);
    }

    boolean keyPressed(Packets.CameraInfo camera, int key) {
        if (!camera.own()) {
            return false;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            save(camera.id());
            return true;
        }
        return name.keyPressed(key);
    }

    boolean charTyped(char character) {
        return name.charTyped(character);
    }
}
