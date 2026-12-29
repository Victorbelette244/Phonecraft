package com.phonecraft.client.call;

import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PixelIcon;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.network.Packets.CallState.Stage;
import com.phonecraft.network.Packets.UseCall.Action;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Shows a call over whatever app is open, or on the player's own screen while the phone is put away. */
public final class CallBar {
    static final int GREEN = 0xFF2FA85A;
    static final int RED = 0xFFD8404A;
    static final int DARK = 0xFF1B2030;
    private static final int RINGING_HEIGHT = 27;
    private static final int ACTIVE_HEIGHT = 12;
    private static final int BUTTON = 20;
    private static final int SCREEN_WIDTH = 170;
    private static final int SCREEN_HEIGHT = 32;

    /** What a click on the bar did. OPEN is for showing the call. */
    public enum Click { MISSED, HANDLED, OPEN }

    private CallBar() {}

    private static Area area(Calls.Call call) {
        return new Area(0, 0, AppArea.width(), call.state.stage() == Stage.INCOMING ? RINGING_HEIGHT : ACTIVE_HEIGHT);
    }

    private static Area answerArea() {
        return new Area(AppArea.width() - 3 - BUTTON, 3, BUTTON, BUTTON);
    }

    private static Area declineArea() {
        return new Area(AppArea.width() - 6 - 2 * BUTTON, 3, BUTTON, BUTTON);
    }

    private static boolean isShown(Calls.Call call) {
        return call != null && !call.state.stage().isOver();
    }

    /** In front of an app or the home screen of the device in use. */
    public static void render(GuiGraphics graphics, int mouseX, int mouseY) {
        Calls.Call call = Calls.current();
        if (!isShown(call)) {
            return;
        }
        Area bar = area(call);
        if (call.state.stage() == Stage.INCOMING) {
            graphics.fill(0, 0, bar.width(), bar.height(), DARK);
            graphics.fill(0, bar.height() - 1, bar.width(), bar.height(), GREEN);
            PhoneDraw.text(graphics, call.name(), 5, 4, declineArea().x() - 8, 0xFFFFFFFF);
            PhoneDraw.text(graphics, call.status(), 5, 14, declineArea().x() - 8, 0xFFB9C0D0);
            round(graphics, declineArea(), PixelIcon.HANG_UP, RED, declineArea().contains(mouseX, mouseY));
            round(graphics, answerArea(), call.state.video() ? PixelIcon.VIDEO : PixelIcon.CALL, GREEN, answerArea().contains(mouseX, mouseY));
        } else {
            graphics.fill(0, 0, bar.width(), bar.height(), GREEN);
            Component time = call.status();
            PhoneDraw.text(graphics, call.name(), 5, 2, bar.width() - 14 - PhoneDraw.width(time), 0xFFFFFFFF);
            PhoneDraw.text(graphics, time, bar.width() - 5 - PhoneDraw.width(time), 2, 60, 0xFFFFFFFF);
        }
    }

    public static Click click(double x, double y) {
        Calls.Call call = Calls.current();
        if (!isShown(call) || !area(call).contains(x, y)) {
            return Click.MISSED;
        }
        RingtonePlayer.tap();
        if (call.state.stage() == Stage.INCOMING && declineArea().contains(x, y)) {
            Calls.use(Action.HANG_UP);
            return Click.HANDLED;
        }
        if (call.state.stage() == Stage.INCOMING && answerArea().contains(x, y)) {
            Calls.use(Action.ANSWER);
        }
        return Click.OPEN;
    }

    /** A button with cut off corners. */
    static void round(GuiGraphics graphics, Area area, PixelIcon icon, int color, boolean hovered) {
        int right = area.x() + area.width();
        int bottom = area.y() + area.height();
        graphics.fill(area.x() + 2, area.y(), right - 2, bottom, color);
        graphics.fill(area.x() + 1, area.y() + 1, right - 1, bottom - 1, color);
        graphics.fill(area.x(), area.y() + 2, right, bottom - 2, color);
        if (hovered) {
            graphics.fill(area.x() + 1, area.y() + 1, right - 1, bottom - 1, 0x30FFFFFF);
        }
        icon.draw(graphics, area.x() + (area.width() - 9) / 2, area.y() + (area.height() - 9) / 2, 0xFFFFFFFF);
    }

    /** At the top of the player's own screen, with the keys that do what the buttons on the phone would. */
    static void renderOnScreen(GuiGraphics graphics) {
        Minecraft minecraft = Minecraft.getInstance();
        Calls.Call call = Calls.onScreen();
        if (call == null || minecraft.options.hideGui || minecraft.getDebugOverlay().showDebugScreen()) {
            return;
        }
        boolean incoming = call.state.stage() == Stage.INCOMING;
        boolean muted = call.state.own().muted();
        int x = (graphics.guiWidth() - SCREEN_WIDTH) / 2;
        int y = 4;
        PhoneDraw.panel(graphics, x, y, SCREEN_WIDTH, SCREEN_HEIGHT, 0xE01B2030, 0xE0101420);
        graphics.fill(x + 2, y + 3, x + 4, y + SCREEN_HEIGHT - 3, call.state.stage().isOver() ? RED : GREEN);
        (muted ? PixelIcon.MICROPHONE_OFF : call.state.video() ? PixelIcon.VIDEO : PixelIcon.CALL).draw(graphics, x + 10, y + 5, muted ? RED : 0xFFFFFFFF);
        Component status = call.status();
        PhoneDraw.text(graphics, call.name(), x + 24, y + 5, SCREEN_WIDTH - 34 - PhoneDraw.width(status), 0xFFFFFFFF);
        PhoneDraw.text(graphics, status, x + SCREEN_WIDTH - 6 - PhoneDraw.width(status), y + 5, 120, 0xFFB9C0D0);
        Component below = call.isMine() && call.state.stage() == Stage.ACTIVE ? Calls.microphoneProblem() : null;
        if (below == null && !call.state.stage().isOver()) {
            Component hangUp = Component.translatable(incoming ? "phonecraft.call.key.decline" : "phonecraft.call.key.hang_up", Calls.HANG_UP.getTranslatedKeyMessage());
            String other = incoming ? "phonecraft.call.key.answer" : muted ? "phonecraft.call.key.unmute" : "phonecraft.call.key.mute";
            below = call.state.stage() == Stage.DIALING ? hangUp
                    : Component.translatable(other, Calls.ANSWER.getTranslatedKeyMessage()).append("   ").append(hangUp);
        }
        if (below != null) {
            PhoneDraw.text(graphics, below, x + 10, y + 18, SCREEN_WIDTH - 16, 0xFFFFE26B);
        }
    }
}
