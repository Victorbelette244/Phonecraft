package com.phonecraft.client.app.gallery;

import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.Device;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhotoTextures;
import com.phonecraft.client.PixelIcon;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.client.app.AppView;
import com.phonecraft.client.app.photos.PhotosApp;
import com.phonecraft.network.Packets;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** All photos of the phone. It is also used by Messages to choose a photo to send. */
public final class GalleryApp implements AppView {
    private static final int TOP = 19;
    private static final int GAP = 3;
    private static final int ROW = PhotoTextures.THUMB_HEIGHT + GAP;

    /** Beside it is the button for the photo library when picking. */
    private Area screenshotsArea() {
        return new Area(3, AppArea.height() - 20, picking ? AppArea.width() / 2 - 4 : AppArea.width() - 6, 18);
    }

    private static Area libraryArea() {
        return new Area(AppArea.width() / 2 + 1, AppArea.height() - 20, AppArea.width() / 2 - 4, 18);
    }

    private final Consumer<UUID> onSend;
    private final boolean picking;
    private final Runnable onBack;
    private int scroll;
    private UUID open;
    private boolean confirmDelete;
    /** What covers the gallery, such as the list of screenshots, or null. */
    private AppView onTop;

    /** The gallery as an app. Sending a photo hands it to onSend. */
    public GalleryApp(Consumer<UUID> onSend) {
        this(onSend, false, null);
    }

    private GalleryApp(Consumer<UUID> onSend, boolean picking, Runnable onBack) {
        this.onSend = onSend;
        this.picking = picking;
        this.onBack = onBack;
    }

    /** A gallery in which tapping a photo picks it. */
    public static GalleryApp picker(Consumer<UUID> onPick, Runnable onBack) {
        return new GalleryApp(onPick, true, onBack);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (onTop != null) {
            onTop.render(graphics, mouseX, mouseY, partialTick);
            return;
        }
        if (open != null) {
            PhotoTextures.drawLarge(graphics, open);
            PixelIcon.EDIT.button(graphics, editArea(), Component.translatable("phonecraft.gallery.edit"), mouseX, mouseY);
            PixelIcon.WALLPAPER.button(graphics, wallpaperArea(), Component.translatable("phonecraft.gallery.wallpaper"), mouseX, mouseY);
            Component delete = Component.translatable(confirmDelete ? "phonecraft.gallery.confirm" : "phonecraft.gallery.delete");
            PixelIcon.DELETE.button(graphics, deleteArea(), delete, mouseX, mouseY);
            PixelIcon.SEND.button(graphics, sendArea(), Component.translatable("phonecraft.gallery.send"), mouseX, mouseY);
            if (confirmDelete && !PixelIcon.fits(deleteArea(), delete)) {
                PixelIcon.label(graphics, deleteArea(), delete);
            }
            return;
        }
        List<UUID> photos = ClientPhone.photos();
        for (int i = 0; i < photos.size(); i++) {
            Area area = thumb(i);
            if (area.y() < AppArea.height() && area.y() + area.height() > 0) {
                PhotoTextures.drawThumbnail(graphics, photos.get(i), area.x(), area.y());
                if (area.contains(mouseX, mouseY) && mouseY < screenshotsArea().y() - 2) {
                    graphics.fill(area.x(), area.y(), area.x() + area.width(), area.y() + area.height(), 0x40FFFFFF);
                }
            }
        }
        if (photos.isEmpty()) {
            PhoneDraw.centered(graphics, Component.translatable("phonecraft.gallery.empty"),
                    AppArea.width() / 2, AppArea.height() / 2 - 10, AppArea.width() - 8, Theme.muted(), false);
        }
        graphics.fill(0, screenshotsArea().y() - 2, AppArea.width(), AppArea.height(), Theme.background());
        PhoneDraw.button(graphics, screenshotsArea(), Component.translatable(
                picking ? "phonecraft.gallery.screenshots" : "phonecraft.gallery.add_screenshot"), mouseX, mouseY);
        if (picking) {
            PhoneDraw.button(graphics, libraryArea(), Component.translatable("phonecraft.app.photos"), mouseX, mouseY);
        }
        PhoneDraw.header(graphics, Component.translatable(picking ? "phonecraft.gallery.pick" : "phonecraft.app.gallery"));
    }

    private Area sendArea() {
        return PhotoTextures.largeButton(open, 0, 4);
    }

    private Area editArea() {
        return PhotoTextures.largeButton(open, 1, 4);
    }

    private Area wallpaperArea() {
        return PhotoTextures.largeButton(open, 2, 4);
    }

    private Area deleteArea() {
        return PhotoTextures.largeButton(open, 3, 4);
    }

    /** How many thumbnails fit next to each other. */
    public static int columns() {
        return (AppArea.width() - 5 + GAP) / (PhotoTextures.THUMB_WIDTH + GAP);
    }

    private Area thumb(int index) {
        int left = (AppArea.width() - columns() * PhotoTextures.THUMB_WIDTH - (columns() - 1) * GAP) / 2;
        return new Area(left + index % columns() * (PhotoTextures.THUMB_WIDTH + GAP), TOP + index / columns() * ROW - scroll,
                PhotoTextures.THUMB_WIDTH, PhotoTextures.THUMB_HEIGHT);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (onTop != null) {
            return onTop.mouseClicked(x, y, button);
        }
        if (open != null) {
            if (sendArea().contains(x, y)) {
                RingtonePlayer.tap();
                onSend.accept(open);
            } else if (deleteArea().contains(x, y)) {
                RingtonePlayer.tap();
                delete();
            } else {
                confirmDelete = false;
                if (editArea().contains(x, y)) {
                    RingtonePlayer.tap();
                    edit();
                } else if (wallpaperArea().contains(x, y)) {
                    RingtonePlayer.tap();
                    Device.current().save(Device.current().settings().withPhoto(Optional.of(open)));
                    ClientPhone.showNotice(Component.translatable("phonecraft.gallery.wallpaper_set"));
                }
            }
            return true;
        }
        if (y >= screenshotsArea().y() - 2) {
            if (screenshotsArea().contains(x, y)) {
                RingtonePlayer.tap();
                onTop = new ScreenshotsView(shot -> {
                    ClientPhone.send(number -> new Packets.TakePhoto(number, shot.photo(), Optional.of(shot.takenAt())));
                    closeTop();
                }, shot -> false);
            } else if (picking && libraryArea().contains(x, y)) {
                RingtonePlayer.tap();
                onTop = PhotosApp.picker(onSend);
            }
            return true;
        }
        List<UUID> photos = ClientPhone.photos();
        for (int i = 0; i < photos.size() && y >= TOP - GAP; i++) {
            if (thumb(i).contains(x, y)) {
                RingtonePlayer.tap();
                if (picking) {
                    onSend.accept(photos.get(i));
                } else {
                    open = photos.get(i);
                    confirmDelete = false;
                }
                break;
            }
        }
        return true;
    }

    private void edit() {
        Picture picture = PhotoTextures.picture(open);
        if (picture != null) {
            onTop = new EditorView(picture, () -> {
                closeTop();
                open = null;
                scroll = 0; // The new photo is the first one.
            });
        }
    }

    private void closeTop() {
        if (onTop != null) {
            onTop.closed();
            onTop = null;
        }
    }

    private void delete() {
        if (!confirmDelete) {
            confirmDelete = true;
            return;
        }
        UUID photo = open;
        open = null;
        ClientPhone.send(number -> new Packets.DeletePhoto(number, photo));
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        if (onTop != null) {
            return onTop.mouseScrolled(x, y, amount);
        }
        int rows = (ClientPhone.photos().size() + columns() - 1) / columns();
        scroll = Math.clamp(scroll - (int) (amount * 17), 0, Math.max(0, TOP + rows * ROW - screenshotsArea().y() + 2));
        return true;
    }

    @Override
    public boolean mouseDragged(double moveX, double moveY) {
        return onTop != null && onTop.mouseDragged(moveX, moveY);
    }

    @Override
    public void mouseReleased(double x, double y, int button) {
        if (onTop != null) {
            onTop.mouseReleased(x, y, button);
        }
    }

    @Override
    public void closed() {
        closeTop();
    }

    @Override
    public boolean back() {
        if (onTop != null) {
            if (!onTop.back()) {
                closeTop();
            }
            return true;
        }
        if (open != null) {
            open = null;
            return true;
        }
        if (onBack != null) {
            onBack.run();
            return true;
        }
        return false;
    }
}
