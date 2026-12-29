package com.phonecraft.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.Window;
import com.phonecraft.data.Photo;
import com.phonecraft.network.Packets;
import com.phonecraft.tv.TvSize;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.joml.Vector2d;

/**
 * The Camera app. The player keeps walking and looking around while the phone hangs in front of them with the world
 * showing through its screen, and what is inside the screen is what ends up in the photo.
 */
public final class CameraMode {
    private static final int TOP_BAR = 12;
    private static final int BOTTOM_BAR = PhoneUi.UPRIGHT_HEIGHT - TOP_BAR - Photo.HEIGHT;
    private static final float MAX_ZOOM = 6;
    private static final int COOLDOWN = 12;
    private static final int FLASH = 4;
    private static final int SHUTTER = 0xFF14161B;
    private static final LookSway SWAY = new LookSway();

    private static boolean active;
    private static boolean captureNext;
    private static float zoom;
    private static int cooldown;
    private static CameraType viewBefore;
    /** The phone as a model, or null with the legacy view and before the first picture. */
    private static ModelView model;
    /** Where the middle of the photo is from that of the window, and how large a unit of it is there. In units of the GUI. */
    private static double photoX;
    private static double photoY;
    private static double photoScale = 1;

    private CameraMode() {}

    static void start() {
        Minecraft minecraft = Minecraft.getInstance();
        active = true;
        captureNext = false;
        zoom = 1;
        cooldown = 0;
        viewBefore = minecraft.options.getCameraType();
        minecraft.setScreen(null);
    }

    static void stop() {
        if (active) {
            active = false;
            Minecraft.getInstance().options.setCameraType(viewBefore);
            closeModel();
        }
    }

    private static void closeModel() {
        if (model != null) {
            model.close();
            model = null;
        }
    }

    static boolean isActive() {
        return active;
    }

    static void register(IEventBus bus) {
        bus.addListener((ClientTickEvent.Post event) -> tick());
        bus.addListener(CameraMode::onClick);
        bus.addListener(CameraMode::onScroll);
        bus.addListener(CameraMode::onScreen);
        bus.addListener((ViewportEvent.ComputeFov event) -> {
            if (active) {
                event.setFOV(event.getFOV() / zoom);
                if (captureNext && !Minecraft.getInstance().options.hideGui) {
                    event.setFOV(Math.toDegrees(2 * Math.atan(Math.tan(Math.toRadians(event.getFOV()) / 2) / enlargement())));
                }
            }
        });
        // The phone has left the hand while it is held up, for the camera or as a screen.
        bus.addListener((RenderHandEvent event) -> event.setCanceled(
                active || GameHud.isHidden()));
        bus.addListener((RenderHighlightEvent.Block event) -> event.setCanceled(active));
        bus.addListener((RenderGuiLayerEvent.Pre event) ->
                event.setCanceled(active && !event.getName().equals(VanillaGuiLayers.CHAT)));
        bus.addListener((RenderGuiEvent.Pre event) -> {
            if (active && captureNext) {
                captureNext = false;
                capture(event.getGuiGraphics());
            }
        });
        bus.addListener((RenderGuiEvent.Post event) -> {
            if (active) {
                render(event.getGuiGraphics());
            }
        });
    }

    private static void tick() {
        if (!active) {
            return;
        }
        if (!HandPhone.INSTANCE.isHeld()) {
            stop();
        }
        if (cooldown > 0) {
            cooldown--;
        }
    }

    private static void onClick(InputEvent.InteractionKeyMappingTriggered event) {
        if (!active) {
            return;
        }
        event.setCanceled(true);
        event.setSwingHand(false);
        if (event.isAttack() && cooldown == 0) {
            cooldown = COOLDOWN;
            captureNext = true;
            RingtonePlayer.shutter();
        } else if (event.isUseItem()) {
            stop();
            Minecraft.getInstance().setScreen(new PhoneScreen(CornerPhone.toOpen()));
        }
    }

    private static void onScroll(InputEvent.MouseScrollingEvent event) {
        if (active && Minecraft.getInstance().screen == null) {
            event.setCanceled(true);
            zoom = Math.clamp(zoom + (float) Math.signum(event.getScrollDeltaY()) * 0.25F * zoom, 1, MAX_ZOOM);
        }
    }

    /** Escape goes back to the phone instead of opening the game menu. */
    private static void onScreen(ScreenEvent.Opening event) {
        if (!active) {
            return;
        }
        if (event.getNewScreen() instanceof PauseScreen) {
            stop();
            event.setNewScreen(new PhoneScreen(CornerPhone.toOpen()));
        } else if (event.getNewScreen() != null && !(event.getNewScreen() instanceof ChatScreen)) {
            stop();
        }
    }

    private static void capture(GuiGraphics graphics) {
        Minecraft minecraft = Minecraft.getInstance();
        Window window = minecraft.getWindow();
        double scale = window.getGuiScale() * enlargement();
        double width = Photo.WIDTH * photoScale * scale;
        double height = Photo.HEIGHT * photoScale * scale;
        int pixelsHigh = PhotoEncoder.pixelsHigh(height);
        int pixelsWide = Photo.pixelWidth((double) Photo.WIDTH * pixelsHigh / Photo.HEIGHT, pixelsHigh);
        int[] pixels;
        try (NativeImage image = Screenshot.takeScreenshot(minecraft.getMainRenderTarget())) {
            pixels = PhotoEncoder.shrink(image, (image.getWidth() - width) / 2 + photoX * scale, (image.getHeight() - height) / 2 + photoY * scale,
                    width, height, pixelsWide, pixelsHigh);
        }
        graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), SHUTTER); // Hides that the world is enlarged.
        CompletableFuture.supplyAsync(() -> PhotoEncoder.encode(pixels, pixelsWide, pixelsHigh), Util.backgroundExecutor())
                .thenAcceptAsync(photo -> ClientPhone.send(number -> new Packets.TakePhoto(number, photo, Optional.empty())), minecraft);
    }

    /**
     * The phone covers only a part of the window. For the one frame that becomes the photo, the world is drawn this much
     * larger, so that the photo gets as many pixels as the window has room for.
     */
    private static double enlargement() {
        Window window = Minecraft.getInstance().getWindow();
        double besides = Photo.WIDTH * photoScale / 2 + Math.abs(photoX);
        double above = Photo.HEIGHT * photoScale / 2 + Math.abs(photoY);
        return Math.max(1, Math.min(window.getHeight() / 2.0 / above, window.getWidth() / 2.0 / besides) / window.getGuiScale());
    }

    private static int displayX(GuiGraphics graphics) {
        return (graphics.guiWidth() - PhoneUi.UPRIGHT_WIDTH) / 2;
    }

    private static int displayY(int guiHeight) {
        return (guiHeight - PhoneUi.UPRIGHT_HEIGHT) / 2;
    }

    private static void render(GuiGraphics graphics) {
        if (ClientConfig.LEGACY_PHONE.get()) {
            closeModel();
            renderFlat(graphics);
        } else {
            renderModel(graphics);
        }
    }

    /** The world shows through the display of the model, which sways a little when the player looks around. */
    private static void renderModel(GuiGraphics graphics) {
        if (model == null) {
            model = new ModelView();
        }
        boolean tablet = HandPhone.INSTANCE.isTablet();
        int width = tablet ? TvSize.TABLET.width() : PhoneUi.UPRIGHT_WIDTH;
        PhoneModel phone = new PhoneModel(HandPhone.INSTANCE.stack(), tablet ? PhoneBody.TABLET : PhoneBody.PHONE, tablet, width, PhoneUi.UPRIGHT_HEIGHT);
        int x = (width - PhoneUi.UPRIGHT_WIDTH) / 2;
        int photoBottom = TOP_BAR + Photo.HEIGHT;

        SWAY.follow();
        model.render(graphics, phone, new ModelView.Offset(0, 0, 0, 0, 0, 1), 1, 0, SWAY.mouseX(graphics.guiWidth()), SWAY.mouseY(graphics.guiHeight()),
                true, (flat, mouseX, mouseY, clip) -> {
                    flat.fill(0, 0, x, PhoneUi.UPRIGHT_HEIGHT, SHUTTER);
                    flat.fill(x + PhoneUi.UPRIGHT_WIDTH, 0, width, PhoneUi.UPRIGHT_HEIGHT, SHUTTER);
                    renderDisplay(flat, x, 0);
                    if (tablet) {
                        renderHelpInside(flat, x + PhoneUi.UPRIGHT_WIDTH + 6, TOP_BAR + 6, x - 8);
                    }
                });
        Vector2d corner = model.onScreen(x, TOP_BAR);
        Vector2d opposite = model.onScreen(x + PhoneUi.UPRIGHT_WIDTH, photoBottom);
        photoX = (corner.x + opposite.x - graphics.guiWidth()) / 2;
        photoY = (corner.y + opposite.y - graphics.guiHeight()) / 2;
        photoScale = (opposite.y - corner.y) / Photo.HEIGHT;
        if (!tablet) {
            // It stays where it is while the phone sways.
            double scale = Math.min(1, photoScale);
            renderHelp(graphics, (int) (graphics.guiWidth() / 2 + (phone.width() / 2 + 10) * scale),
                    (int) (graphics.guiHeight() / 2 + (photoBottom - PhoneUi.UPRIGHT_HEIGHT / 2) * scale));
        }
    }

    private static void renderFlat(GuiGraphics graphics) {
        int x = displayX(graphics);
        int y = displayY(graphics.guiHeight());
        photoX = 0;
        photoY = y + TOP_BAR + Photo.HEIGHT / 2.0 - graphics.guiHeight() / 2.0;
        photoScale = 1;
        // The photo is in the middle of a tablet, which is held on its side for this.
        PhoneBody body = HandPhone.INSTANCE.isTablet() ? PhoneBody.TABLET : PhoneBody.PHONE;
        int side = (body.width - Photo.WIDTH) / 2;
        body.drawFrontAround(graphics, x - side, y - body.bezel, new Area(side, body.bezel + TOP_BAR, Photo.WIDTH, Photo.HEIGHT));
        body.drawCase(graphics, HandPhone.INSTANCE.settings().phoneCase(), x - side, y - body.bezel, 1);
        renderDisplay(graphics, x, y);
        if (body == PhoneBody.TABLET) {
            renderHelpInside(graphics, x + PhoneUi.UPRIGHT_WIDTH + 6, y + TOP_BAR + 6, side - body.bezel - 8);
        } else {
            renderHelp(graphics, x + PhoneUi.UPRIGHT_WIDTH + body.bezel + 8, y + TOP_BAR + Photo.HEIGHT);
        }
    }

    /** What is above, below and over the photo, for a display with its corner at this place. */
    private static void renderDisplay(GuiGraphics graphics, int x, int y) {
        int photoTop = y + TOP_BAR;
        int photoBottom = photoTop + Photo.HEIGHT;
        graphics.fill(x, y, x + PhoneUi.UPRIGHT_WIDTH, photoTop, SHUTTER);
        graphics.fill(x, photoBottom, x + PhoneUi.UPRIGHT_WIDTH, photoBottom + BOTTOM_BAR, SHUTTER);

        PhoneDraw.centered(graphics, Component.literal(String.format(Locale.ROOT, "%.1fx", zoom)),
                x + 20, photoBottom + 11, 36, 0xFFFFE26B, false);
        int center = x + PhoneUi.UPRIGHT_WIDTH / 2;
        PhoneDraw.panel(graphics, center - 12, photoBottom + 4, 24, 24, 0xFFFFFFFF, 0xFFB7BFD4);
        PhoneDraw.panel(graphics, center - 8, photoBottom + 8, 16, 16, cooldown > 0 ? 0xFF8C2F3C : 0xFFE0485A, 0xFF8C2F3C);
        PhoneDraw.centered(graphics, Component.literal(ClientPhone.photos().size() + ""),
                x + PhoneUi.UPRIGHT_WIDTH - 20, photoBottom + 11, 36, 0xFFFFFFFF, false);

        if (cooldown > COOLDOWN - FLASH) {
            int alpha = (cooldown - COOLDOWN + FLASH) * 200 / FLASH;
            graphics.fill(x, photoTop, x + PhoneUi.UPRIGHT_WIDTH, photoBottom, alpha << 24 | 0xFFFFFF);
        }
        Component notice = ClientPhone.notice();
        if (!notice.getString().isEmpty()) {
            PhoneDraw.centered(graphics, notice, center, photoTop + 6, PhoneUi.UPRIGHT_WIDTH - 8, 0xFFFFFFFF, true);
        }
    }

    private static List<Component> help() {
        Options options = Minecraft.getInstance().options;
        return List.of(
                Component.translatable("phonecraft.camera.shoot", options.keyAttack.getTranslatedKeyMessage()),
                Component.translatable("phonecraft.camera.back", options.keyUse.getTranslatedKeyMessage()),
                Component.translatable("phonecraft.camera.zoom"),
                Component.translatable("phonecraft.camera.selfie", options.keyTogglePerspective.getTranslatedKeyMessage()));
    }

    /** Beside the photo on a tablet. */
    private static void renderHelpInside(GuiGraphics graphics, int x, int y, int width) {
        int line = y;
        for (Component text : help()) {
            for (FormattedCharSequence part : PhoneDraw.wrap(text.getString(), width)) {
                PhoneDraw.line(graphics, part, x, line, 0xFFD5DAE6);
                line += 10;
            }
            line += 5;
        }
    }

    /** Beside a phone, above this height. Lines that are too long for the window go on in the next one. */
    private static void renderHelp(GuiGraphics graphics, int x, int bottom) {
        Font font = Minecraft.getInstance().font;
        List<FormattedCharSequence> lines = help().stream().flatMap(text -> font.split(text, Math.max(40, graphics.guiWidth() - x - 4)).stream()).toList();
        for (int i = 0; i < lines.size(); i++) {
            graphics.drawString(font, lines.get(i), x, bottom - (lines.size() - i) * 11, 0xFFFFFFFF, true);
        }
    }
}
