package com.phonecraft.client.call;

import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhoneUi;
import com.phonecraft.client.PixelIcon;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.app.AppView;
import com.phonecraft.client.camera.ScenePicture;
import com.phonecraft.network.Packets.CallState.Stage;
import com.phonecraft.network.Packets.Filming;
import com.phonecraft.network.Packets.UseCall.Action;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;

/** The call that this device is in: who it is with, their picture if they film, and the buttons. */
public final class CallView implements AppView {
    private static final int BUTTON = 22;
    private static final int GAP = 5;
    private static final int FACE = 48;
    private static final int GRAY = 0xFF4A5268;
    private static final int LINE = 10;

    private enum Control { ANSWER, MUTE, CAMERA, FLIP, HANG_UP }

    private final PhoneUi phone;
    /** Whether the call was placed from here, probably from the Phone app. */
    private boolean placed;

    public CallView(PhoneUi phone) {
        this.phone = phone;
    }

    private static List<Control> controls(Calls.Call call) {
        List<Control> controls = new ArrayList<>();
        switch (call.state.stage()) {
            case INCOMING -> controls.addAll(List.of(Control.HANG_UP, Control.ANSWER));
            case DIALING, ACTIVE -> {
                controls.add(Control.MUTE);
                controls.add(Control.CAMERA);
                if (call.state.own().filming() != Filming.OFF) {
                    controls.add(Control.FLIP);
                }
                controls.add(Control.HANG_UP);
            }
            default -> {}
        }
        return controls;
    }

    private static Area area(int index, int count) {
        int width = count * (BUTTON + GAP) - GAP;
        return new Area((AppArea.width() - width) / 2 + index * (BUTTON + GAP), AppArea.height() - BUTTON - 6, BUTTON, BUTTON);
    }

    @Override
    public void tick() {
        Calls.Call call = Calls.current();
        if (call == null) {
            if (placed) {
                phone.show(new DialerApp());
            } else {
                phone.closeApp();
            }
            return;
        }
        placed = call.outgoing;
        if (isFilmed(call)) {
            ScenePicture.tick(call.state.other().picture());
        }
    }

    private static boolean isFilmed(Calls.Call call) {
        return call.state.stage() == Stage.ACTIVE && call.state.other().filming() != Filming.OFF;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, AppArea.width(), AppArea.height(), CallBar.DARK);
        Calls.Call call = Calls.current();
        if (call == null) {
            return;
        }
        if (isFilmed(call) && ScenePicture.draw(graphics, call.state.other().picture())) {
            graphics.fill(0, 0, AppArea.width(), 14, 0x90000000);
            Component status = call.status();
            int left = 4;
            if (call.state.other().muted()) {
                PixelIcon.MICROPHONE_OFF.draw(graphics, left, 2, 0xFFFFFFFF);
                left += 13;
            }
            PhoneDraw.text(graphics, call.name(), left, 3, AppArea.width() - left - 12 - PhoneDraw.width(status), 0xFFFFFFFF);
            PhoneDraw.text(graphics, status, AppArea.width() - 4 - PhoneDraw.width(status), 3, 60, 0xFFFFFFFF);
        } else {
            renderPerson(graphics, call);
        }
        List<Control> controls = controls(call);
        if (IntStream.range(0, controls.size()).noneMatch(i -> area(i, controls.size()).contains(mouseX, mouseY))) {
            renderHint(graphics, call);
        }
        for (int i = 0; i < controls.size(); i++) {
            Area area = area(i, controls.size());
            boolean hovered = area.contains(mouseX, mouseY);
            renderControl(graphics, controls.get(i), call, area, hovered);
            if (hovered) {
                PixelIcon.label(graphics, area, label(controls.get(i), call));
            }
        }
    }

    /** The face of the other player, with a ring around it while they speak. Until they answer nobody knows who it will be. */
    private static void renderPerson(GuiGraphics graphics, Calls.Call call) {
        boolean small = AppArea.isShort();
        int x = small ? 14 : (AppArea.width() - FACE) / 2;
        int y = small ? (AppArea.height() - BUTTON - FACE) / 2 - 4 : Math.max(12, (AppArea.height() - BUTTON - FACE) / 2 - 24);
        UUID other = call.state.other().player().orElse(null);
        float level = other == null ? 0 : Speaker.level(other);
        int ring = level > 0.02F ? 2 + Math.round(level * 5) : 2;
        graphics.fill(x - ring, y - ring, x + FACE + ring, y + FACE + ring, level > 0.02F ? CallBar.GREEN : GRAY);
        if (other == null) {
            graphics.fill(x, y, x + FACE, y + FACE, 0xFF2B3247);
            graphics.pose().pushPose();
            graphics.pose().translate(x + (FACE - 36) / 2F, y + (FACE - 36) / 2F, 0);
            graphics.pose().scale(4, 4, 1);
            PixelIcon.PERSON.draw(graphics, 0, 0, 0xFFB9C0D0);
            graphics.pose().popPose();
        } else {
            PlayerInfo info = Minecraft.getInstance().getConnection().getPlayerInfo(other);
            PlayerFaceRenderer.draw(graphics, info == null ? DefaultPlayerSkin.get(other) : info.getSkin(), x, y, FACE);
        }
        Component status = call.state.stage() == Stage.ACTIVE && call.state.other().muted()
                ? call.status().copy().append(" - ").append(Component.translatable("phonecraft.call.is_muted")) : call.status();
        if (small) {
            int left = x + FACE + 14;
            PhoneDraw.text(graphics, call.name(), left, y + 12, AppArea.width() - left - 6, 0xFFFFFFFF);
            PhoneDraw.text(graphics, status, left, y + 26, AppArea.width() - left - 6, 0xFFB9C0D0);
        } else {
            PhoneDraw.centered(graphics, call.name(), AppArea.width() / 2, y + FACE + 12, AppArea.width() - 8, 0xFFFFFFFF, false);
            PhoneDraw.centered(graphics, status, AppArea.width() / 2, y + FACE + 25, AppArea.width() - 8, 0xFFB9C0D0, false);
        }
    }

    /** What the player's own phone films, or what is wrong with the microphone. */
    private static void renderHint(GuiGraphics graphics, Calls.Call call) {
        Component problem = call.isMine() && call.state.stage() == Stage.ACTIVE ? Calls.microphoneProblem() : null;
        Component hint = problem != null ? problem : call.state.stage() != Stage.ACTIVE ? null : switch (call.state.own().filming()) {
            case OFF -> null;
            case FRONT -> Component.translatable("phonecraft.call.shows_you");
            case BACK -> Component.translatable("phonecraft.call.shows_view");
        };
        if (hint == null) {
            return;
        }
        var lines = PhoneDraw.wrap(hint.getString(), AppArea.width() - 12);
        // Not over the picture of someone, who is in its middle.
        int y = isFilmed(call) ? 16 : AppArea.height() - BUTTON - 11 - lines.size() * LINE;
        graphics.fill(0, y - 2, AppArea.width(), y + lines.size() * LINE, 0x90000000);
        for (int i = 0; i < lines.size(); i++) {
            PhoneDraw.line(graphics, lines.get(i), (AppArea.width() - PhoneDraw.width(lines.get(i))) / 2, y + i * LINE, problem != null ? 0xFFFFE26B : 0xFFFFFFFF);
        }
    }

    private static void renderControl(GuiGraphics graphics, Control control, Calls.Call call, Area area, boolean hovered) {
        boolean muted = call.state.own().muted();
        boolean films = call.state.own().filming() != Filming.OFF;
        switch (control) {
            case ANSWER -> CallBar.round(graphics, area, call.state.video() ? PixelIcon.VIDEO : PixelIcon.CALL, CallBar.GREEN, hovered);
            case HANG_UP -> CallBar.round(graphics, area, PixelIcon.HANG_UP, CallBar.RED, hovered);
            case CAMERA -> CallBar.round(graphics, area, films ? PixelIcon.VIDEO : PixelIcon.VIDEO_OFF, GRAY, hovered);
            case FLIP -> CallBar.round(graphics, area, PixelIcon.TURN, GRAY, hovered);
            case MUTE -> {
                CallBar.round(graphics, area, muted ? PixelIcon.MICROPHONE_OFF : PixelIcon.MICROPHONE, muted ? 0xFF8C2F3C : GRAY, hovered);
                if (call.isMine() && !muted) {
                    // It fills up from below as the player speaks.
                    int height = Math.round(Microphone.level() * (BUTTON - 4));
                    graphics.fill(area.x() + 1, area.y() + BUTTON - 2 - height, area.x() + 3, area.y() + BUTTON - 2, 0xFF6BE08A);
                }
            }
        }
    }

    private static Component label(Control control, Calls.Call call) {
        return Component.translatable("phonecraft.call." + switch (control) {
            case ANSWER -> "answer";
            case HANG_UP -> call.state.stage() == Stage.INCOMING ? "decline" : "hang_up";
            case MUTE -> call.state.own().muted() ? "unmute" : "mute";
            case CAMERA -> call.state.own().filming() == Filming.OFF ? "camera_on" : "camera_off";
            case FLIP -> call.state.own().filming() == Filming.FRONT ? "show_view" : "show_you";
        });
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        Calls.Call call = Calls.current();
        if (call == null) {
            return true;
        }
        List<Control> controls = controls(call);
        for (int i = 0; i < controls.size(); i++) {
            if (area(i, controls.size()).contains(x, y)) {
                RingtonePlayer.tap();
                Filming filming = call.state.own().filming();
                Calls.use(switch (controls.get(i)) {
                    case ANSWER -> Action.ANSWER;
                    case HANG_UP -> Action.HANG_UP;
                    case MUTE -> call.state.own().muted() ? Action.UNMUTE : Action.MUTE;
                    case CAMERA -> filming == Filming.OFF ? Action.CAMERA_FRONT : Action.CAMERA_OFF;
                    case FLIP -> filming == Filming.FRONT ? Action.CAMERA_BACK : Action.CAMERA_FRONT;
                });
                break;
            }
        }
        return true;
    }

    /** Decides what a device should show by itself: a call placed from it, or one that goes on while it is at its home screen. */
    public static UUID toShow(UUID shownBefore, boolean atHome) {
        Calls.Call call = Calls.current();
        return call != null && !call.state.call().equals(shownBefore)
                && (call.outgoing || call.state.stage() == Stage.ACTIVE && atHome) ? call.state.call() : null;
    }
}
