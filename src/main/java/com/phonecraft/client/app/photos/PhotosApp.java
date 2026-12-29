package com.phonecraft.client.app.photos;

import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.Device;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhotoTextures;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.client.app.AppView;
import com.phonecraft.client.app.gallery.GalleryApp;
import com.phonecraft.client.app.gallery.ScreenshotsView;
import com.phonecraft.data.PhotoLibrary;
import com.phonecraft.network.Packets;
import com.phonecraft.network.Packets.UseLibrary.Action;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** The player's own photos, by day. They are the same on every phone, tablet and television. */
public final class PhotosApp implements AppView {
    private static final int TOP = 18;
    private static final int GAP = 3;
    private static final int DAY = 12;
    private static final int BUTTON = 18;
    private static final int ARROW = 14;

    /** A thumbnail or the title of a day, placed as if the list were not scrolled. */
    private record Item(Area area, UUID photo, Component day) {}

    private final Consumer<UUID> onSend;
    private final boolean picking;
    private boolean onlyScreenshots;
    private int scroll;
    private UUID open;
    private boolean confirmDelete;
    private ScreenshotsView screenshots;

    /** The library as an app. Sending a photo hands it to onSend. */
    public PhotosApp(Consumer<UUID> onSend) {
        this(onSend, false);
    }

    private PhotosApp(Consumer<UUID> onSend, boolean picking) {
        this.onSend = onSend;
        this.picking = picking;
        ClientPhone.openLibrary();
    }

    /** A library in which tapping a photo picks it. */
    public static PhotosApp picker(Consumer<UUID> onPick) {
        return new PhotosApp(onPick, true);
    }

    // Where everything goes

    private static Area allArea(int top) {
        return new Area(3, top, AppArea.width() / 2 - 4, 14);
    }

    private static Area onlyScreenshotsArea(int top) {
        return new Area(AppArea.width() / 2 + 1, top, AppArea.width() / 2 - 4, 14);
    }

    private static Area addArea(int top) {
        return new Area(3, top + 17, AppArea.width() - 6, BUTTON);
    }

    private static Area screenshotsArea() {
        return new Area(3, AppArea.height() - 20, AppArea.width() / 2 - 4, BUTTON);
    }

    private static Area backupArea() {
        return new Area(AppArea.width() / 2 + 1, AppArea.height() - 20, AppArea.width() / 2 - 4, BUTTON);
    }

    private static Area showMineArea() {
        return new Area(AppArea.width() / 2 - 45, AppArea.height() / 2 - 9, 90, BUTTON);
    }

    private int bottom() {
        return picking ? AppArea.height() : screenshotsArea().y() - 2;
    }

    private boolean offersPhotosOfDevice(Packets.Library library) {
        return !picking && library.missing() > 0;
    }

    private List<UUID> shown(Packets.Library library) {
        return library.photos().stream().filter(entry -> !onlyScreenshots || entry.screenshot()).map(PhotoLibrary.Entry::photo).toList();
    }

    private List<Item> items(Packets.Library library) {
        List<Item> items = new ArrayList<>();
        int columns = GalleryApp.columns();
        int left = (AppArea.width() - columns * PhotoTextures.THUMB_WIDTH - (columns - 1) * GAP) / 2;
        int y = TOP + 17 + (offersPhotosOfDevice(library) ? BUTTON + 2 : 0);
        LocalDate day = null;
        int column = 0;
        for (PhotoLibrary.Entry entry : library.photos()) {
            if (onlyScreenshots && !entry.screenshot()) {
                continue;
            }
            LocalDate taken = LocalDate.ofInstant(Instant.ofEpochMilli(entry.takenAt()), ZoneId.systemDefault());
            if (!taken.equals(day)) {
                y += day == null ? 0 : PhotoTextures.THUMB_HEIGHT + GAP;
                items.add(new Item(new Area(left, y, AppArea.width() - left * 2, DAY), null, name(taken)));
                y += DAY;
                day = taken;
                column = 0;
            } else if (column == columns) {
                y += PhotoTextures.THUMB_HEIGHT + GAP;
                column = 0;
            }
            items.add(new Item(new Area(left + column * (PhotoTextures.THUMB_WIDTH + GAP), y, PhotoTextures.THUMB_WIDTH,
                    PhotoTextures.THUMB_HEIGHT), entry.photo(), null));
            column++;
        }
        return items;
    }

    private static Component name(LocalDate day) {
        LocalDate today = LocalDate.now();
        if (day.equals(today)) {
            return Component.translatable("phonecraft.photos.today");
        }
        if (day.equals(today.minusDays(1))) {
            return Component.translatable("phonecraft.photos.yesterday");
        }
        Locale locale = Locale.forLanguageTag(Minecraft.getInstance().getLanguageManager().getSelected().replace('_', '-'));
        return Component.literal(day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)));
    }

    // Drawing

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        Packets.Library library = ClientPhone.library();
        if (library == null || library.owner().isEmpty()) {
            if (library == null) {
                PhoneDraw.centered(graphics, Component.translatable("phonecraft.lua.loading"),
                        AppArea.width() / 2, AppArea.height() / 2 - 4, AppArea.width() - 8, Theme.muted(), false);
            } else {
                PhoneDraw.button(graphics, showMineArea(), Component.translatable("phonecraft.photos.show_mine"), mouseX, mouseY);
            }
            PhoneDraw.header(graphics, Component.translatable("phonecraft.app.photos"));
            return;
        }
        if (screenshots != null) {
            screenshots.render(graphics, mouseX, mouseY, partialTick);
            return;
        }
        if (open != null && shown(library).contains(open)) {
            renderOpen(graphics, shown(library), mouseX, mouseY);
            return;
        }
        renderList(graphics, library, mouseX, mouseY);
        if (!picking) {
            graphics.fill(0, bottom(), AppArea.width(), AppArea.height(), Theme.background());
            if (library.yours()) {
                PhoneDraw.button(graphics, screenshotsArea(), Component.translatable("phonecraft.photos.add_screenshots"), mouseX, mouseY);
            }
            PhoneDraw.button(graphics, backupArea(), Component.translatable(
                    library.backup() ? "phonecraft.photos.backup_on" : "phonecraft.photos.backup_off"), mouseX, mouseY);
        }
        PhoneDraw.header(graphics, Device.current().isTv() ? Component.translatable("phonecraft.photos.of", library.owner())
                : Component.translatable(picking ? "phonecraft.gallery.pick" : "phonecraft.app.photos"));
    }

    private void renderList(GuiGraphics graphics, Packets.Library library, int mouseX, int mouseY) {
        int listMouseY = mouseY >= TOP && mouseY < bottom() ? mouseY : -1;
        renderTab(graphics, allArea(TOP - scroll), "phonecraft.photos.all", !onlyScreenshots, mouseX, listMouseY);
        renderTab(graphics, onlyScreenshotsArea(TOP - scroll), "phonecraft.photos.screenshots", onlyScreenshots, mouseX, listMouseY);
        if (offersPhotosOfDevice(library)) {
            PhoneDraw.button(graphics, addArea(TOP - scroll), Component.translatable("phonecraft.photos.add_phone", library.missing()),
                    mouseX, listMouseY);
        }
        List<Item> items = items(library);
        for (Item item : items) {
            Area area = scrolled(item.area);
            if (area.y() >= AppArea.height() || area.y() + area.height() <= 0) {
                continue;
            }
            if (item.photo == null) {
                PhoneDraw.text(graphics, item.day, area.x(), area.y() + 2, area.width(), Theme.text());
                continue;
            }
            PhotoTextures.drawThumbnail(graphics, item.photo, area.x(), area.y());
            if (area.contains(mouseX, listMouseY)) {
                graphics.fill(area.x(), area.y(), area.x() + area.width(), area.y() + area.height(), 0x40FFFFFF);
            }
        }
        if (items.isEmpty()) {
            int y = addArea(TOP).y() + BUTTON + 6;
            for (var line : PhoneDraw.wrap(Component.translatable(
                    onlyScreenshots ? "phonecraft.photos.no_screenshots" : "phonecraft.photos.empty").getString(), AppArea.width() - 12)) {
                PhoneDraw.line(graphics, line, (AppArea.width() - PhoneDraw.width(line)) / 2, y, Theme.muted());
                y += 10;
            }
        }
    }

    private static void renderTab(GuiGraphics graphics, Area area, String title, boolean chosen, int mouseX, int mouseY) {
        PhoneDraw.panel(graphics, area.x(), area.y(), area.width(), area.height(),
                chosen ? Theme.accent() : area.contains(mouseX, mouseY) ? Theme.hover() : Theme.surface(), chosen ? Theme.accentShade() : Theme.shade());
        PhoneDraw.centered(graphics, Component.translatable(title), area.x() + area.width() / 2, area.y() + 2, area.width() - 4,
                chosen ? Theme.onAccent() : Theme.text(), false);
    }

    private void renderOpen(GuiGraphics graphics, List<UUID> photos, int mouseX, int mouseY) {
        PhotoTextures.drawLarge(graphics, open);
        for (int step = -1; step <= 1; step += 2) {
            if (next(photos, step) != null) {
                Area area = arrow(step);
                graphics.fill(area.x(), area.y(), area.x() + area.width(), area.y() + area.height(),
                        half(step).contains(mouseX, mouseY) ? 0xA0000000 : 0x60000000);
                PhoneDraw.centered(graphics, Component.literal(step < 0 ? "<" : ">"), area.x() + ARROW / 2 + 1, area.y() + 6, ARROW, 0xFFFFFFFF, false);
            }
        }
        PhoneDraw.button(graphics, PhotoTextures.largeButton(open, 0, 3), Component.translatable("phonecraft.gallery.send"), mouseX, mouseY);
        PhoneDraw.button(graphics, PhotoTextures.largeButton(open, 1, 3), Component.translatable("phonecraft.photos.save"), mouseX, mouseY);
        PhoneDraw.button(graphics, PhotoTextures.largeButton(open, 2, 3), Component.translatable(
                confirmDelete ? "phonecraft.gallery.confirm" : "phonecraft.gallery.delete"), mouseX, mouseY);
    }

    /** The left or the right half of the open photo, which goes to the photo on that side. */
    private Area half(int step) {
        Area photo = PhotoTextures.large(open);
        return new Area(step < 0 ? photo.x() : photo.x() + photo.width() / 2, photo.y(), photo.width() / 2, photo.height());
    }

    private Area arrow(int step) {
        Area photo = PhotoTextures.large(open);
        return new Area(step < 0 ? photo.x() : photo.x() + photo.width() - ARROW, photo.y() + photo.height() / 2 - 10, ARROW, 20);
    }

    private UUID next(List<UUID> photos, int step) {
        int index = photos.indexOf(open) + step;
        return index >= 0 && index < photos.size() ? photos.get(index) : null;
    }

    private Area scrolled(Area area) {
        return new Area(area.x(), area.y() - scroll, area.width(), area.height());
    }

    // Input

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        Packets.Library library = ClientPhone.library();
        if (library == null) {
            return true;
        }
        if (library.owner().isEmpty()) {
            if (showMineArea().contains(x, y)) {
                RingtonePlayer.tap();
                screenshots = null;
                open = null;
                ClientPhone.openLibrary();
            }
            return true;
        }
        if (screenshots != null) {
            return screenshots.mouseClicked(x, y, button);
        }
        if (open != null && shown(library).contains(open)) {
            clickOpen(shown(library), x, y);
        } else if (y >= bottom()) {
            clickBottom(library, x, y);
        } else if (y >= TOP) {
            clickList(library, x, y);
        }
        return true;
    }

    private void clickOpen(List<UUID> photos, double x, double y) {
        if (PhotoTextures.largeButton(open, 2, 3).contains(x, y)) {
            RingtonePlayer.tap();
            if (confirmDelete) {
                UUID photo = open;
                UUID older = next(photos, 1);
                show(older != null ? older : next(photos, -1));
                ClientPhone.useLibrary(Action.DELETE, Optional.of(photo));
            } else {
                confirmDelete = true;
            }
            return;
        }
        confirmDelete = false;
        if (PhotoTextures.largeButton(open, 0, 3).contains(x, y)) {
            RingtonePlayer.tap();
            onSend.accept(open);
        } else if (PhotoTextures.largeButton(open, 1, 3).contains(x, y)) {
            RingtonePlayer.tap();
            UUID photo = open;
            ClientPhone.send(number -> new Packets.KeepPhoto(number, photo));
        } else {
            for (int step = -1; step <= 1; step += 2) {
                if (half(step).contains(x, y) && next(photos, step) != null) {
                    RingtonePlayer.tap();
                    show(next(photos, step));
                    return;
                }
            }
        }
    }

    private void show(UUID photo) {
        open = photo;
        confirmDelete = false;
    }

    private void clickBottom(Packets.Library library, double x, double y) {
        if (backupArea().contains(x, y)) {
            RingtonePlayer.tap();
            ClientPhone.useLibrary(library.backup() ? Action.BACKUP_OFF : Action.BACKUP_ON, Optional.empty());
        } else if (library.yours() && screenshotsArea().contains(x, y)) {
            RingtonePlayer.tap();
            screenshots = new ScreenshotsView(PhotosApp::addScreenshot, PhotosApp::isAdded);
        }
    }

    private static void addScreenshot(ScreenshotsView.Shot shot) {
        if (!isAdded(shot)) {
            boolean byOther = Device.current().isUsedByOther();
            ClientPhone.send(number -> new Packets.AddScreenshot(number, byOther, shot.takenAt(), shot.photo()));
        }
    }

    private static boolean isAdded(ScreenshotsView.Shot shot) {
        Packets.Library library = ClientPhone.library();
        return library != null && library.photos().stream().anyMatch(entry -> entry.photo().equals(shot.id()));
    }

    private void clickList(Packets.Library library, double x, double y) {
        if (allArea(TOP - scroll).contains(x, y) || onlyScreenshotsArea(TOP - scroll).contains(x, y)) {
            RingtonePlayer.tap();
            onlyScreenshots = onlyScreenshotsArea(TOP - scroll).contains(x, y);
        } else if (offersPhotosOfDevice(library) && addArea(TOP - scroll).contains(x, y)) {
            RingtonePlayer.tap();
            ClientPhone.useLibrary(Action.ADD_FROM_DEVICE, Optional.empty());
        } else {
            items(library).stream().filter(item -> item.photo != null && scrolled(item.area).contains(x, y)).findFirst().ifPresent(item -> {
                RingtonePlayer.tap();
                if (picking) {
                    onSend.accept(item.photo);
                } else {
                    show(item.photo);
                }
            });
        }
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        Packets.Library library = ClientPhone.library();
        if (library == null) {
            return true;
        }
        if (screenshots != null) {
            return screenshots.mouseScrolled(x, y, amount);
        }
        if (open != null && shown(library).contains(open)) {
            UUID photo = next(shown(library), amount > 0 ? -1 : 1);
            if (photo != null) {
                show(photo);
            }
            return true;
        }
        List<Item> items = items(library);
        int end = items.isEmpty() ? 0 : items.getLast().area.y() + PhotoTextures.THUMB_HEIGHT + GAP;
        scroll = Math.clamp(scroll - (int) (amount * 17), 0, Math.max(0, end - bottom()));
        return true;
    }

    @Override
    public boolean back() {
        if (screenshots != null) {
            screenshots = null;
            return true;
        }
        if (open != null) {
            open = null;
            return true;
        }
        return false;
    }
}
