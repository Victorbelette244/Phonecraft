package com.phonecraft.client.camera;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.Device;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhotoEncoder;
import com.phonecraft.client.PixelIcon;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.app.AppView;
import com.phonecraft.network.Packets;
import com.phonecraft.network.Packets.UseCameras.Action;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** What one camera sees now, with buttons to turn it. Dragging the picture and scrolling work as well. */
final class LiveView implements AppView {
    private static final int BAR = 14;
    private static final int BUTTON = 16;
    private static final int GAP = 1;
    private static final int MARGIN = 4;
    private static final float TURN_AT_ONCE = 5;
    private static final float TURN_PER_TICK = 2.5F;
    private static final float ZOOM_AT_ONCE = 1.25F;
    private static final float ZOOM_PER_TICK = 1.04F;
    private static final int HOLD_TICKS = 6;

    private enum Control {
        UP(PixelIcon.UP, 0, -1, 1), DOWN(PixelIcon.DOWN, 0, 1, 1), LEFT(PixelIcon.LEFT, -1, 0, 1), RIGHT(PixelIcon.RIGHT, 1, 0, 1),
        CLOSER(PixelIcon.PLUS, 0, 0, 1), WIDER(PixelIcon.MINUS, 0, 0, -1), PHOTO(PixelIcon.PHOTO, 0, 0, 0), SHARE(PixelIcon.SHARE, 0, 0, 0),
        LOOK(PixelIcon.DRAW, 0, 0, 0), ALERTS(PixelIcon.BELL, 0, 0, 0);

        final PixelIcon icon;
        final int turn;
        final int tilt;
        final int zoom;

        Control(PixelIcon icon, int turn, int tilt, int zoom) {
            this.icon = icon;
            this.turn = turn;
            this.tilt = tilt;
            this.zoom = zoom;
        }

        boolean moves() {
            return this != PHOTO && this != SHARE && this != LOOK && this != ALERTS;
        }

        /** The arrows are in the left corner, the others in the right one. */
        Area area() {
            int step = BUTTON + GAP;
            int bottom = AppArea.height() - MARGIN - BUTTON;
            int right = AppArea.width() - MARGIN - BUTTON;
            return switch (this) {
                case UP -> new Area(MARGIN + step, bottom - 2 * step, BUTTON, BUTTON);
                case DOWN -> new Area(MARGIN + step, bottom, BUTTON, BUTTON);
                case LEFT -> new Area(MARGIN, bottom - step, BUTTON, BUTTON);
                case RIGHT -> new Area(MARGIN + 2 * step, bottom - step, BUTTON, BUTTON);
                case CLOSER -> new Area(right, bottom - step, BUTTON, BUTTON);
                case WIDER -> new Area(right, bottom, BUTTON, BUTTON);
                case PHOTO -> new Area(right - step, bottom, BUTTON, BUTTON);
                case SHARE -> new Area(right - step, bottom - step, BUTTON, BUTTON);
                case LOOK -> new Area(right, bottom - 2 * step, BUTTON, BUTTON);
                case ALERTS -> new Area(right - step, bottom - 2 * step, BUTTON, BUTTON);
            };
        }

        static Control ofKey(int key) {
            return switch (key) {
                case GLFW.GLFW_KEY_UP -> UP;
                case GLFW.GLFW_KEY_DOWN -> DOWN;
                case GLFW.GLFW_KEY_LEFT -> LEFT;
                case GLFW.GLFW_KEY_RIGHT -> RIGHT;
                case GLFW.GLFW_KEY_EQUAL, GLFW.GLFW_KEY_KP_ADD -> CLOSER;
                case GLFW.GLFW_KEY_MINUS, GLFW.GLFW_KEY_KP_SUBTRACT -> WIDER;
                default -> null;
            };
        }
    }

    private final UUID camera;
    private Scene scene;
    private SharePage sharing;
    private LookPage looks;
    private Control held;
    private int heldTicks;
    private boolean dragging;
    private boolean photoWanted;

    LiveView(UUID camera) {
        this.camera = camera;
        scene = Scenes.watch(camera);
    }

    /** What the server says about it, or null if the player may no longer watch it. */
    Packets.CameraInfo info() {
        return ClientPhone.cameras().cameras().stream().filter(info -> info.id().equals(camera)).findFirst().orElse(null);
    }

    /** Whether its block cannot be found. */
    boolean isLost() {
        return scene.state() == Scene.State.LOST;
    }

    private boolean isShown(Control control) {
        return switch (control) {
            case SHARE -> info() != null && info().linked();
            case ALERTS -> info() != null;
            case LOOK -> info() != null && info().own();
            default -> true;
        };
    }

    private static Area removeArea() {
        return new Area(AppArea.width() / 2 - 40, AppArea.height() / 2 + 20, 80, 18);
    }

    /** Whether a page about the camera hides the picture. */
    private boolean isPageOpen() {
        return sharing != null || looks != null;
    }

    @Override
    public void tick() {
        if (isPageOpen()) {
            return;
        }
        scene = Scenes.watch(camera);
        scene.tick();
        if (held != null && ++heldTicks > HOLD_TICKS) {
            move(held, TURN_PER_TICK, ZOOM_PER_TICK);
        }
    }

    /** Turns less when it is zoomed in, so that the picture moves by the same amount. */
    private void move(Control control, float turn, float zoom) {
        if (control.turn != 0 || control.tilt != 0) {
            scene.turn(control.turn * turn / scene.zoom(), control.tilt * turn / scene.zoom());
        } else {
            scene.zoomBy(control.zoom > 0 ? zoom : 1 / zoom);
        }
    }

    // Drawing

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (sharing != null && info() != null) {
            sharing.render(graphics, info(), mouseX, mouseY);
            return;
        }
        if (looks != null && info() != null) {
            looks.render(graphics, info(), mouseX, mouseY);
            return;
        }
        scene = Scenes.watch(camera);
        TextureTarget picture = ScenePicture.of(graphics, scene);
        graphics.fill(0, 0, AppArea.width(), AppArea.height(), 0xFF0B0D12);
        if (picture == null) {
            renderWaiting(graphics, mouseX, mouseY);
        } else {
            ScenePicture.draw(graphics, picture);
            if (photoWanted) {
                photoWanted = false;
                takePhoto(picture);
            }
        }
        renderBar(graphics, picture != null);
        if (picture == null) {
            return;
        }
        for (Control control : Control.values()) {
            if (isShown(control)) {
                Area area = control.area();
                boolean hovered = area.contains(mouseX, mouseY) || control == held;
                graphics.fill(area.x(), area.y(), area.x() + area.width(), area.y() + area.height(), hovered ? 0xB0000000 : 0x70000000);
                control.icon.draw(graphics, area.x() + (BUTTON - 9) / 2 + 1, area.y() + (BUTTON - 9) / 2 + 1,
                        control == Control.ALERTS && info().alerts() ? 0xFFFFE26B : 0xFFFFFFFF);
                if (hovered && control == Control.ALERTS) {
                    PixelIcon.label(graphics, area, Component.translatable(info().alerts() ? "phonecraft.cameras.alerts.are_on" : "phonecraft.cameras.alerts.are_off"));
                }
            }
        }
    }

    private void renderBar(GuiGraphics graphics, boolean live) {
        graphics.fill(0, 0, AppArea.width(), BAR, 0x90000000);
        int right = AppArea.width() - 4;
        if (live) {
            Component word = Component.translatable("phonecraft.cameras.live");
            right -= PhoneDraw.width(word);
            PhoneDraw.text(graphics, word, right, 3, 60, 0xFFFFFFFF);
            right -= 7;
            graphics.fill(right, 5, right + 4, 9, System.currentTimeMillis() / 700 % 2 == 0 ? 0xFFFF3B3B : 0xFF8C2F3C);
            if (scene.zoom() > 1.05F) {
                Component zoom = Component.literal(String.format(Locale.ROOT, "%.1fx", scene.zoom()));
                right -= PhoneDraw.width(zoom) + 5;
                PhoneDraw.text(graphics, zoom, right, 3, 40, 0xFFFFE26B);
            }
        }
        PhoneDraw.text(graphics, info() == null ? Component.empty() : Component.literal(info().name()), 4, 3, right - 8, 0xFFFFFFFF);
    }

    private void renderWaiting(GuiGraphics graphics, int mouseX, int mouseY) {
        int y = AppArea.height() / 2 - 20;
        for (var line : PhoneDraw.wrap(Component.translatable(isLost() ? "phonecraft.cameras.lost" : "phonecraft.cameras.connecting").getString(), AppArea.width() - 16)) {
            PhoneDraw.line(graphics, line, (AppArea.width() - PhoneDraw.width(line)) / 2, y, 0xFF9AA1B0);
            y += 10;
        }
        if (isLost() && info() != null && info().own()) {
            PhoneDraw.button(graphics, removeArea(), Component.translatable("phonecraft.cameras.remove"), mouseX, mouseY);
        }
    }

    private static void takePhoto(TextureTarget picture) {
        NativeImage image = StillCamera.image(picture);
        Device device = Device.current();
        CompletableFuture.supplyAsync(() -> {
            try (image) {
                return PhotoEncoder.encode(image);
            }
        }, Util.backgroundExecutor()).thenAcceptAsync(photo -> device.run(() -> {
            ClientPhone.send(number -> new Packets.TakePhoto(number, photo, Optional.empty()));
            ClientPhone.showNotice(Component.translatable("phonecraft.notice.photo_saved"));
        }), Minecraft.getInstance());
    }

    // Input

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (sharing != null && info() != null) {
            sharing.mouseClicked(info(), x, y);
            return true;
        }
        if (looks != null && info() != null) {
            looks.mouseClicked(x, y);
            return true;
        }
        if (isLost()) {
            if (info() != null && info().own() && removeArea().contains(x, y)) {
                RingtonePlayer.tap();
                ClientPhone.useCameras(Action.FORGET, camera, "", null);
            }
            return true;
        }
        for (Control control : Control.values()) {
            if (isShown(control) && control.area().contains(x, y)) {
                press(control);
                return true;
            }
        }
        dragging = true;
        return true;
    }

    private void press(Control control) {
        if (control.moves()) {
            held = control;
            heldTicks = 0;
            move(control, TURN_AT_ONCE, ZOOM_AT_ONCE);
        } else if (control == Control.PHOTO) {
            RingtonePlayer.shutter();
            photoWanted = true;
        } else if (control == Control.ALERTS) {
            RingtonePlayer.tap();
            boolean on = !info().alerts();
            ClientPhone.useCameras(on ? Action.ALERTS_ON : Action.ALERTS_OFF, camera, "", null);
        } else {
            RingtonePlayer.tap();
            if (control == Control.SHARE) {
                sharing = new SharePage(info().name());
            } else {
                looks = new LookPage(info());
            }
        }
    }

    @Override
    public void mouseReleased(double x, double y, int button) {
        held = null;
        dragging = false;
        if (looks != null) {
            looks.mouseReleased();
        }
    }

    /** The picture follows the mouse. */
    @Override
    public boolean mouseDragged(double moveX, double moveY) {
        if (looks != null) {
            return looks.mouseDragged(moveX, moveY);
        }
        if (dragging && sharing == null) {
            float perUnit = SceneRenderer.FIELD_OF_VIEW / scene.zoom() / AppArea.height();
            scene.turn((float) -moveX * perUnit, (float) -moveY * perUnit);
        }
        return dragging;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        if (sharing != null) {
            sharing.mouseScrolled(amount);
        } else if (looks != null) {
            looks.mouseScrolled(amount);
        } else {
            scene.zoomBy(amount > 0 ? ZOOM_AT_ONCE : 1 / ZOOM_AT_ONCE);
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (sharing != null) {
            return info() != null && sharing.keyPressed(info(), key);
        }
        if (looks != null) {
            return false;
        }
        Control control = Control.ofKey(key);
        if (control != null && control != held) {
            press(control);
        }
        return control != null;
    }

    @Override
    public void keyReleased(int key, int scanCode, int modifiers) {
        if (held != null && held == Control.ofKey(key)) {
            held = null;
        }
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        return sharing != null && sharing.charTyped(character);
    }

    @Override
    public boolean back() {
        held = null;
        dragging = false;
        if (looks != null && looks.back()) {
            return true;
        }
        boolean wasOpen = isPageOpen();
        sharing = null;
        looks = null;
        return wasOpen;
    }
}
