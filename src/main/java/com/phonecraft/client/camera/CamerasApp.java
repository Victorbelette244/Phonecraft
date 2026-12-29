package com.phonecraft.client.camera;

import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.Device;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhoneTextField;
import com.phonecraft.client.PixelIcon;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.client.app.AppView;
import com.phonecraft.network.Packets;
import com.phonecraft.network.Packets.UseCameras.Action;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.apache.commons.lang3.text.WordUtils;
import org.lwjgl.glfw.GLFW;

/** The list of the cameras that the player may watch. */
public final class CamerasApp implements AppView {
    private static final int TOP = 39;
    private static final int ROW = 25;
    private static final int ALERTS_ROW = 18;
    private static final int REFRESH_TICKS = 40;

    /** The ID of a camera, long enough for one that is pasted with spaces around it. */
    private final PhoneTextField code = new PhoneTextField(16, false, Component.translatable("phonecraft.cameras.code"));
    /** The cameras in the list when the ID was sent, or null. The ID goes away when there is a new one. */
    private Set<UUID> linkedBefore;
    private int scroll;
    private int age;
    /** The camera that is open, or null for the list. */
    private LiveView open;
    /** The list of alerts while that is open, or null. */
    private AlertsPage alerts;

    public CamerasApp() {
        ClientPhone.openCameras();
    }

    /** The camera that is open, or null if there is none or the player may no longer watch it. */
    private LiveView open(Packets.CameraList list) {
        return open != null && list != null && (open.info() != null || open.isLost()) ? open : null;
    }

    private Area row(int index) {
        return new Area(4, TOP + ALERTS_ROW + index * ROW - scroll, AppArea.width() - 8, ROW - 2);
    }

    /** Above the cameras. */
    private Area alertsArea() {
        return new Area(4, TOP - scroll, AppArea.width() - 8, ALERTS_ROW - 2);
    }

    private static Area codeArea() {
        return new Area(4, 18, AppArea.width() - 46, 18);
    }

    private static Area linkArea() {
        return new Area(AppArea.width() - 40, 18, 36, 18);
    }

    private static Area showMineArea() {
        return new Area(AppArea.width() / 2 - 50, AppArea.height() / 2 - 9, 100, 18);
    }

    @Override
    public void tick() {
        Packets.CameraList list = ClientPhone.cameras();
        if (open(list) != null) {
            open.tick();
        } else if (list != null) {
            open = null;
        }
        if (linkedBefore != null && list != null && !linkedBefore.containsAll(ids(list))) {
            linkedBefore = null;
            code.set("");
        }
        if (++age % REFRESH_TICKS == 0) {
            ClientPhone.useCameras(Action.REFRESH, null, "", null);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        Packets.CameraList list = ClientPhone.cameras();
        if (open(list) != null) {
            open.render(graphics, mouseX, mouseY, partialTick);
            return;
        }
        if (alerts != null) {
            alerts.render(graphics, mouseX, mouseY);
            return;
        }
        if (list == null) {
            PhoneDraw.centered(graphics, Component.translatable("phonecraft.lua.loading"),
                    AppArea.width() / 2, AppArea.height() / 2 - 4, AppArea.width() - 8, Theme.muted(), false);
        } else if (list.user().isEmpty()) {
            PhoneDraw.button(graphics, showMineArea(), Component.translatable("phonecraft.cameras.show_mine"), mouseX, mouseY);
        } else if (list.cameras().isEmpty()) {
            int y = 52;
            for (var line : PhoneDraw.wrap(Component.translatable("phonecraft.cameras.empty").getString(), AppArea.width() - 16)) {
                PhoneDraw.line(graphics, line, (AppArea.width() - PhoneDraw.width(line)) / 2, y, Theme.muted());
                y += 10;
            }
        } else {
            List<Packets.CameraInfo> cameras = list.cameras();
            scroll = Math.clamp(scroll, 0, Math.max(0, ALERTS_ROW + cameras.size() * ROW - (AppArea.height() - TOP)));
            renderAlertsRow(graphics, list.newAlerts(), mouseY >= TOP && alertsArea().contains(mouseX, mouseY));
            for (int i = 0; i < cameras.size(); i++) {
                Area area = row(i);
                if (area.y() + area.height() > 0 && area.y() < AppArea.height()) {
                    renderRow(graphics, cameras.get(i), area, mouseY >= TOP && area.contains(mouseX, mouseY));
                }
            }
        }
        if (list != null) {
            graphics.fill(0, 0, AppArea.width(), TOP - 1, Theme.background());
            code.render(graphics, codeArea());
            PhoneDraw.button(graphics, linkArea(), Component.translatable("phonecraft.cameras.link"), mouseX, mouseY);
        }
        PhoneDraw.header(graphics, Device.current().isTv() && list != null && !list.user().isEmpty()
                ? Component.translatable("phonecraft.cameras.of_user", list.user()) : Component.translatable("phonecraft.app.cameras"));
    }

    /** Nothing for the one that the player is in, or else its name, such as ", The Nether". */
    private static String dimension(ResourceLocation dimension) {
        if (Minecraft.getInstance().level.dimension().location().equals(dimension)) {
            return "";
        }
        String words = dimension.getPath().substring(dimension.getPath().lastIndexOf('/') + 1).replace('_', ' ');
        return ", " + Language.getInstance().getOrDefault(dimension.toLanguageKey("dimension"), WordUtils.capitalizeFully(words));
    }

    private void renderAlertsRow(GuiGraphics graphics, int fresh, boolean hovered) {
        Area area = alertsArea();
        PhoneDraw.row(graphics, area, hovered);
        PixelIcon.BELL.draw(graphics, area.x() + 5, area.y() + 3, Theme.text());
        PhoneDraw.text(graphics, Component.translatable("phonecraft.cameras.alerts"), area.x() + 18, area.y() + 3, area.width() - 36, Theme.text());
        if (fresh > 0) {
            PhoneDraw.badge(graphics, area.x() + area.width() - 4, area.y() + 2, fresh);
        }
    }

    private static void renderRow(GuiGraphics graphics, Packets.CameraInfo camera, Area area, boolean hovered) {
        PhoneDraw.row(graphics, area, hovered);
        PhoneDraw.text(graphics, Component.literal(camera.name()), area.x() + 5, area.y() + 2, area.width() - 10, Theme.text());
        String place = camera.place().getX() + " " + camera.place().getY() + " " + camera.place().getZ() + dimension(camera.dimension());
        Component about = !camera.own() ? Component.translatable("phonecraft.cameras.by", camera.ownerName())
                : camera.everyone() || !camera.shared().isEmpty() ? Component.translatable("phonecraft.cameras.shared_at", place) : Component.literal(place);
        PhoneDraw.text(graphics, about, area.x() + 5, area.y() + 11, area.width() - 10, Theme.muted());
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        Packets.CameraList list = ClientPhone.cameras();
        if (open(list) != null) {
            return open.mouseClicked(x, y, button);
        }
        if (alerts != null) {
            alerts.mouseClicked(x, y);
            return true;
        }
        if (list != null && linkArea().contains(x, y)) {
            link(list);
        }
        if (list == null || y < TOP) {
            return true;
        }
        if (list.user().isEmpty()) {
            if (showMineArea().contains(x, y)) {
                RingtonePlayer.tap();
                ClientPhone.openCameras();
            }
            return true;
        }
        if (!list.cameras().isEmpty() && alertsArea().contains(x, y)) {
            RingtonePlayer.tap();
            alerts = new AlertsPage();
            return true;
        }
        for (int i = 0; i < list.cameras().size(); i++) {
            if (row(i).contains(x, y)) {
                RingtonePlayer.tap();
                open = new LiveView(list.cameras().get(i).id());
                return true;
            }
        }
        return true;
    }

    private static Set<UUID> ids(Packets.CameraList list) {
        return list.cameras().stream().map(Packets.CameraInfo::id).collect(Collectors.toSet());
    }

    private void link(Packets.CameraList list) {
        if (!code.text().isBlank()) {
            RingtonePlayer.tap();
            linkedBefore = ids(list);
            ClientPhone.useCameras(Action.LINK, null, code.text(), null);
        }
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        if (open(ClientPhone.cameras()) != null) {
            return open.mouseScrolled(x, y, amount);
        }
        if (alerts != null) {
            alerts.mouseScrolled(amount);
            return true;
        }
        scroll -= (int) (amount * 12);
        return true;
    }

    @Override
    public void mouseReleased(double x, double y, int button) {
        if (open != null) {
            open.mouseReleased(x, y, button);
        }
    }

    @Override
    public boolean mouseDragged(double moveX, double moveY) {
        return open(ClientPhone.cameras()) != null && open.mouseDragged(moveX, moveY);
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        Packets.CameraList list = ClientPhone.cameras();
        if (open(list) != null) {
            return open.keyPressed(key, scanCode, modifiers);
        }
        if (alerts != null) {
            return false;
        }
        if (list != null && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
            link(list);
            return true;
        }
        return code.keyPressed(key);
    }

    @Override
    public void keyReleased(int key, int scanCode, int modifiers) {
        if (open != null) {
            open.keyReleased(key, scanCode, modifiers);
        }
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        if (open(ClientPhone.cameras()) != null) {
            return open.charTyped(character, modifiers);
        }
        return alerts == null && code.charTyped(Character.toUpperCase(character));
    }

    @Override
    public boolean back() {
        if (open == null) {
            if (alerts != null && !alerts.back()) {
                alerts = null;
                return true;
            }
            return alerts != null;
        }
        if (!open.back()) {
            open = null;
        }
        return true;
    }
}
