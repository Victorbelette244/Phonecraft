package com.phonecraft.client;

import com.mojang.math.Axis;
import com.phonecraft.client.PhoneUi.Clip;
import com.phonecraft.client.app.browser.BrowserCursor;
import com.phonecraft.client.light.Flashlights;
import com.phonecraft.data.PhoneCase;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.joml.Vector2d;
import org.lwjgl.glfw.GLFW;

/** The phone or tablet held up in front of the player, with its interface on it. */
public final class PhoneScreen extends Screen implements BrowserCursor.Shown, GameHud.Hidden, MouseCatch.Holder {
    private static final int OPENING_TICKS = 7;
    private static final int TURNING_TICKS = 5;
    private static final int MARGIN = 4;

    private final PhoneUi ui;
    private double scale = 1;
    private int left;
    private int top;
    private int openTicks;
    private boolean sideways;
    /** How long ago the phone was turned. */
    private int turnTicks = TURNING_TICKS;
    /** Null until it is needed, and always with the legacy view. */
    private ModelView model;
    /** Where on the display the mouse was last while dragging. */
    private Vector2d dragged = new Vector2d();
    private final MouseCatch mouse = new MouseCatch(this);

    public PhoneScreen() {
        this(new PhoneUi());
    }

    PhoneScreen(PhoneUi ui) {
        super(Component.translatable("item.phonecraft.phone"));
        this.ui = ui;
        sideways = ui.isSideways();
    }

    public PhoneUi ui() {
        return ui;
    }

    /** For the legacy view: a tablet gets smaller if it does not fit. Every unit stays a whole number of real pixels where that is possible. */
    private void fit() {
        double guiScale = minecraft.getWindow().getGuiScale();
        int edge = ui.body().edge(phoneCase());
        double room = Math.min((double) width / (ui.width() + 2 * edge + MARGIN), (double) height / (ui.height() + 2 * edge + MARGIN));
        double wanted = Math.min(1, room) * guiScale;
        scale = ui.isUpClose() ? room : ui.body() == PhoneBody.PHONE ? 1 : (wanted >= 1 ? Math.floor(wanted) : wanted) / guiScale;
        left = (int) Math.floor((width - ui.width() * scale) / 2);
        top = (int) Math.floor((height - ui.height() * scale) / 2);
    }

    private static PhoneCase phoneCase() {
        return HandPhone.INSTANCE.settings().phoneCase();
    }

    /** Which place on the display is under a place on the screen. */
    private Vector2d unit(double x, double y) {
        if (mouse.isCaught()) {
            return new Vector2d(ui.width() / 2.0, ui.height() / 2.0);
        }
        return isFlat() || model == null ? new Vector2d((x - left) / scale, (y - top) / scale) : model.unit(x, y);
    }

    private static boolean isFlat() {
        return ClientConfig.LEGACY_PHONE.get();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        if (!HandPhone.INSTANCE.isHeld()) {
            onClose(); // the phone left the player's hand
            return;
        }
        openTicks = Math.min(OPENING_TICKS, openTicks + 1);
        turnTicks = Math.min(TURNING_TICKS, turnTicks + 1);
        ui.tick();
    }

    @Override
    public void removed() {
        mouse.release();
        closeModel();
        if (!CornerPhone.keep(ui)) {
            ui.closeApp();
        }
    }

    private void closeModel() {
        if (model != null) {
            model.close();
            model = null;
        }
    }

    // Drawing

    @Override
    public void render(GuiGraphics graphics, int mouseAtX, int mouseAtY, float partialTick) {
        mouse.follow();
        int mouseX = mouse.isCaught() ? width / 2 : mouseAtX;
        int mouseY = mouse.isCaught() ? height / 2 : mouseAtY;
        if (sideways != ui.isSideways()) {
            sideways = ui.isSideways();
            turnTicks = 0;
        }
        float opening = Math.min(1, (openTicks + partialTick) / OPENING_TICKS);
        float turning = Math.min(1, (turnTicks + partialTick) / TURNING_TICKS);
        // The angle that is left until it lies the way it should.
        float turn = turning < 1 ? (sideways ? 90 : -90) * (1 - easeOut(turning)) : 0;
        if (!isFlat()) {
            if (model == null) {
                model = new ModelView();
            }
            PhoneModel phone = new PhoneModel(HandPhone.INSTANCE.stack(), ui.body(), sideways, ui.width(), ui.height());
            // It comes up from the hand.
            float left = 1 - easeOut(opening);
            model.render(graphics, phone, new ModelView.Offset(90 * left, 110 * left, -60 * left, 25 * left, turn, 1 - 0.65F * left), ui.isUpClose() ? Float.MAX_VALUE : 1, 0, mouseX, mouseY,
                    (flat, x, y, clip) -> ui.render(flat, x, y, partialTick, clip));
            return;
        }
        closeModel();
        fit();
        graphics.pose().pushPose();
        if (opening < 1) {
            swingIn(graphics, easeOut(opening));
        }
        if (turning < 1) {
            graphics.pose().rotateAround(Axis.ZP.rotationDegrees(turn), width / 2F, height / 2F, 0);
        }
        // The phone leans a little towards the mouse.
        float slantX = 0.2F - Mth.clamp((mouseX - width / 2F) / (width / 2F), -1, 1) * 0.5F;
        float slantY = 0.35F - Mth.clamp((mouseY - height / 2F) / (height / 2F), -1, 1) * 0.2F;
        graphics.pose().translate(left, top, 0);
        graphics.pose().scale((float) scale, (float) scale, 1);
        ui.body().drawSides(graphics, phoneCase(), sideways, slantX * opening, slantY * opening);
        ui.body().drawFront(graphics, phoneCase(), sideways);
        double guiScale = minecraft.getWindow().getGuiScale();
        boolean settled = opening == 1 && turning == 1;
        Vector2d place = unit(mouseX, mouseY);
        ui.render(graphics, (int) Math.floor(place.x), (int) Math.floor(place.y), partialTick, settled ? new Clip((int) (left * guiScale),
                (int) Math.round((top + PhoneUi.STATUS_BAR * scale) * guiScale), scale * guiScale, minecraft.getWindow().getHeight()) : null);
        graphics.pose().popPose();
    }

    private static float easeOut(float progress) {
        return 1 - (1 - progress) * (1 - progress) * (1 - progress);
    }

    /** Brings the phone up from the hand, turning until it faces the player. */
    private void swingIn(GuiGraphics graphics, float progress) {
        float left = 1 - progress;
        graphics.pose().translate(width / 2F + 90 * left, height / 2F + 110 * left, 0);
        graphics.pose().mulPose(Axis.YP.rotationDegrees(-60 * left));
        graphics.pose().mulPose(Axis.XP.rotationDegrees(25 * left));
        graphics.pose().scale(0.35F + 0.65F * progress, 0.35F + 0.65F * progress, 0.35F + 0.65F * progress);
        graphics.pose().translate(-width / 2F, -height / 2F, 0);
    }

    // Input

    @Override
    public boolean wantsMouse() {
        return ui.wantsMouse();
    }

    @Override
    public void mouseCaught(boolean caught) {
        ui.mouseCaught(caught);
    }

    @Override
    public void mouseTurned(double x, double y) {
        if (mouse.isCaught()) {
            ui.mouseDragged(x, y);
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        dragged = unit(x, y);
        return ui.mouseClicked(dragged.x, dragged.y, button);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        Vector2d place = unit(x, y);
        ui.mouseReleased(place.x, place.y, button);
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double moveX, double moveY) {
        if (mouse.isCaught()) {
            return true;
        }
        Vector2d before = dragged;
        dragged = unit(x, y);
        return ui.mouseDragged(dragged.x - before.x, dragged.y - before.y);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        Vector2d place = unit(x, y);
        ui.mouseScrolled(place.x, place.y, scrollY);
        return true;
    }

    @Override
    public void onFilesDrop(List<Path> files) {
        ui.installApps(files);
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE && mouse.isCaught()) {
            mouse.release();
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE && !ui.isHome() && !isGoingToCorner()) {
            ui.back();
            return true;
        }
        if (key != GLFW.GLFW_KEY_ESCAPE && ui.keyPressed(key, scanCode, modifiers)) {
            return true;
        }
        // An app may want this key as a letter.
        if (ui.isHome() && CornerPhone.TURN.matches(key, scanCode)) {
            ui.turn();
            return true;
        }
        if (ui.isHome() && Flashlights.TOGGLE.matches(key, scanCode)) {
            Flashlights.toggle(HandPhone.INSTANCE.stack());
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    /** Escape leaves the app open then, to go on watching it. The arrow at the bottom still goes back. */
    private static boolean isGoingToCorner() {
        return HandPhone.INSTANCE.isInOffhand() && ClientConfig.CORNER.get() != ClientConfig.Corner.OFF;
    }

    @Override
    public boolean keyReleased(int key, int scanCode, int modifiers) {
        ui.keyReleased(key, scanCode, modifiers);
        return super.keyReleased(key, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        return ui.charTyped(character, modifiers);
    }
}
