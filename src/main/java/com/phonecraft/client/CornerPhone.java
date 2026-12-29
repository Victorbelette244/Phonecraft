package com.phonecraft.client;

import com.mojang.blaze3d.platform.Window;
import com.phonecraft.PhoneItem;
import com.phonecraft.client.app.browser.BrowserScreen;
import java.util.Optional;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import org.lwjgl.glfw.GLFW;

/**
 * Shows the phone in the offhand in a corner of the game, with its app still running. It only shows: no click or key
 * reaches it, until the player presses the key that brings it to the front.
 */
public final class CornerPhone {
    private static final KeyMapping OPEN = new KeyMapping("key.phonecraft.open", GLFW.GLFW_KEY_O, "key.categories.phonecraft");
    /** Turns the phone on its side. */
    static final KeyMapping TURN = new KeyMapping("key.phonecraft.turn", GLFW.GLFW_KEY_R, "key.categories.phonecraft");
    /** How much of the window's height the phone takes, before rounding to whole pixels. */
    private static final double SIZE = 0.42;
    private static final int MARGIN = 8;
    private static final int HINT_TICKS = 160;
    private static final LookSway SWAY = new LookSway();

    private static PhoneUi phone;
    /** The phone as a model, or null with the legacy view and before the first picture. */
    private static ModelView model;
    private static Optional<String> number = Optional.empty();
    private static int hintTicks;

    private CornerPhone() {}

    static void register(IEventBus modBus, IEventBus bus) {
        modBus.addListener((RegisterKeyMappingsEvent event) -> {
            event.register(OPEN);
            event.register(TURN);
        });
        bus.addListener((RenderGuiEvent.Post event) -> render(event.getGuiGraphics(), event.getPartialTick().getGameTimeDeltaPartialTick(false)));
        bus.addListener((RenderHandEvent event) -> {
            if (event.getHand() == InteractionHand.OFF_HAND && isShown()) {
                event.setCanceled(true); // It is in the corner instead.
            }
        });
    }

    /** The phone to open for the hand in use: the one in the corner with its app, or a fresh one. */
    static PhoneUi toOpen() {
        return phone != null && HandPhone.INSTANCE.isInOffhand() ? phone : new PhoneUi();
    }

    /** Called when a phone is put away. Returns whether it goes on in the corner. */
    static boolean keep(PhoneUi closed) {
        if (!HandPhone.INSTANCE.isInOffhand() || !HandPhone.INSTANCE.isHeld() || ClientConfig.CORNER.get() == ClientConfig.Corner.OFF) {
            return false;
        }
        if (phone != closed) {
            close();
            phone = closed;
        }
        number = HandPhone.INSTANCE.number();
        return true;
    }

    /** Stops the app in the corner. */
    static void close() {
        closeModel();
        if (phone != null) {
            PhoneUi closing = phone;
            phone = null;
            closing.closeApp();
        }
    }

    private static void closeModel() {
        if (model != null) {
            model.close();
            model = null;
        }
    }

    static boolean isShown() {
        Minecraft minecraft = Minecraft.getInstance();
        return phone != null && !CameraMode.isActive()
                && !(minecraft.screen instanceof PhoneScreen) && !(minecraft.screen instanceof BrowserScreen);
    }

    /** Whether this phone is visible in the corner. */
    static boolean shows(String phoneNumber) {
        return isShown() && number.filter(phoneNumber::equals).isPresent();
    }

    static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            close();
            return;
        }
        while (OPEN.consumeClick()) {
            if (CameraMode.isActive()) {
                continue;
            }
            if (isPhone(minecraft.player.getOffhandItem())) {
                PhoneClient.openPhone(InteractionHand.OFF_HAND);
            } else if (isPhone(minecraft.player.getMainHandItem())) {
                PhoneClient.openPhone(InteractionHand.MAIN_HAND);
            }
        }
        if (CameraMode.isActive() || minecraft.screen instanceof PhoneScreen || minecraft.screen instanceof BrowserScreen) {
            return;
        }
        ItemStack held = minecraft.player.getOffhandItem();
        boolean wanted = isPhone(held) && ClientConfig.CORNER.get() != ClientConfig.Corner.OFF;
        Optional<String> heldNumber = PhoneItem.number(held);
        if (phone != null && (!wanted || number.isPresent() && !number.equals(heldNumber))) {
            close();
        }
        if (!wanted || minecraft.isPaused()) {
            return;
        }
        HandPhone.INSTANCE.hold(InteractionHand.OFF_HAND);
        if (phone == null) {
            phone = new PhoneUi();
            hintTicks = HINT_TICKS;
        }
        number = heldNumber;
        hintTicks = Math.max(0, hintTicks - 1);
        while (TURN.consumeClick()) {
            phone.turn();
        }
        phone.tick();
    }

    private static boolean isPhone(ItemStack stack) {
        return PhoneItem.is(stack);
    }

    /**
     * How many pixels of the window a unit takes, whatever the GUI scale is. That is a whole number at the normal size.
     * It never gets larger than the window. The size is that of the whole device, in units.
     */
    private static double scale(Window window, float width, float height) {
        double normal = Math.max(1, Math.round(window.getHeight() * SIZE / phone.body().height));
        double room = Math.min((window.getWidth() - 2.0 * MARGIN) / width, (window.getHeight() - 2.0 * MARGIN) / height);
        return Math.min(room, normal * ClientConfig.CORNER_SIZE.get() / 100);
    }

    private static void render(GuiGraphics graphics, float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!isShown() || minecraft.options.hideGui || minecraft.getDebugOverlay().showDebugScreen()) {
            return;
        }
        Window window = minecraft.getWindow();
        boolean flat = ClientConfig.LEGACY_PHONE.get();
        PhoneModel shape = new PhoneModel(HandPhone.INSTANCE.stack(), phone.body(), phone.isSideways(), phone.width(), phone.height());
        int edge = phone.body().edge(HandPhone.INSTANCE.settings().phoneCase());
        // On its side, the phone is as wide as it was high.
        float width = flat ? phone.width() + 2 * edge : shape.width();
        float height = flat ? phone.height() + 2 * edge : shape.height();
        double scale = scale(window, width, height);
        ClientConfig.Corner corner = ClientConfig.CORNER.get();
        int x = corner.right ? (int) (window.getWidth() - width * scale - MARGIN) : MARGIN;
        int y = corner.bottom ? (int) (window.getHeight() - height * scale - MARGIN) : MARGIN;
        float unit = (float) window.getGuiScale();
        if (flat) {
            closeModel();
        } else {
            renderModel(graphics, shape, (float) (x + width * scale / 2) / unit, (float) (y + height * scale / 2) / unit, (float) scale / unit, partialTick);
        }
        graphics.pose().pushPose();
        graphics.pose().translate(x / unit, y / unit, 0);
        graphics.pose().scale((float) scale / unit, (float) scale / unit, 1);
        if (flat) {
            graphics.pose().translate(edge, edge, 0);
            phone.body().drawFront(graphics, HandPhone.INSTANCE.settings().phoneCase(), phone.isSideways());
            phone.render(graphics, PhoneUi.NOWHERE, PhoneUi.NOWHERE, partialTick, new PhoneUi.Clip((int) Math.round(x + edge * scale),
                    (int) Math.round(y + (edge + PhoneUi.STATUS_BAR) * scale), scale, window.getHeight()));
            graphics.pose().translate(-edge, -edge, 0);
        }
        if (hintTicks > 0) {
            Component hint = Component.translatable("phonecraft.corner.hint", OPEN.getTranslatedKeyMessage());
            int hintWidth = PhoneDraw.width(hint) + 6;
            int left = (int) (width - hintWidth) / 2;
            int top = corner.bottom ? -14 : (int) height + 2;
            graphics.fill(left, top, left + hintWidth, top + 12, 0xC01B2030);
            PhoneDraw.scaled(graphics, hint, left + 3, top + 2, 1, 0xFFFFFFFF);
        }
        graphics.pose().popPose();
    }

    /** Draws the phone with its middle at a place of the screen. It sways a little when the player looks around. */
    private static void renderModel(GuiGraphics graphics, PhoneModel shape, float middleX, float middleY, float scale, float partialTick) {
        if (model == null) {
            model = new ModelView();
        }
        SWAY.follow();
        ModelView.Offset offset = new ModelView.Offset(middleX - graphics.guiWidth() / 2F, middleY - graphics.guiHeight() / 2F, 0, 0, 0, 1);
        model.render(graphics, shape, offset, scale, 0, SWAY.mouseX(graphics.guiWidth()), SWAY.mouseY(graphics.guiHeight()),
                (flat, mouseX, mouseY, clip) -> phone.render(flat, PhoneUi.NOWHERE, PhoneUi.NOWHERE, partialTick, clip));
    }
}
