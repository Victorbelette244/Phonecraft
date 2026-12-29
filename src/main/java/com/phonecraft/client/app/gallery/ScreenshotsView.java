package com.phonecraft.client.app.gallery;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhotoEncoder;
import com.phonecraft.client.PhotoTextures;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.client.app.AppView;
import com.phonecraft.data.Photo;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;

/** The newest screenshots of the game, taken with F2. Tapping one hands it over. */
public final class ScreenshotsView implements AppView {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int SHOWN = 24;
    private static final int TOP = 19;
    private static final int GAP = 3;

    /** A screenshot turned into a photo, with the id that it has once it is added, and when it was taken. */
    public record Shot(UUID id, byte[] photo, long takenAt) {}

    private final Consumer<Shot> onPick;
    private final Predicate<Shot> isAdded;
    private final List<Shot> shots = new ArrayList<>();
    private boolean loading = true;
    private int scroll;

    /** Screenshots that are already added get a check mark. */
    public ScreenshotsView(Consumer<Shot> onPick, Predicate<Shot> isAdded) {
        this.onPick = onPick;
        this.isAdded = isAdded;
        UUID player = Minecraft.getInstance().player.getUUID();
        Util.ioPool().execute(() -> load(player));
    }

    private void load(UUID player) {
        List<Path> files;
        try (Stream<Path> all = Files.list(Minecraft.getInstance().gameDirectory.toPath().resolve("screenshots"))) {
            files = all.filter(file -> file.toString().endsWith(".png"))
                    .sorted(Comparator.comparingLong((Path file) -> file.toFile().lastModified()).reversed()).limit(SHOWN).toList();
        } catch (IOException e) {
            files = List.of(); // Nobody has taken a screenshot yet.
        }
        for (Path file : files) {
            try (InputStream in = Files.newInputStream(file); NativeImage image = NativeImage.read(in)) {
                byte[] photo = PhotoEncoder.encode(image);
                Shot shot = new Shot(Photo.screenshotId(player, photo), photo, file.toFile().lastModified());
                Minecraft.getInstance().execute(() -> {
                    PhotoTextures.receive(shot.id, shot.photo);
                    shots.add(shot);
                });
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("Could not read the screenshot {}", file, e);
            }
        }
        Minecraft.getInstance().execute(() -> loading = false);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        for (int i = 0; i < shots.size(); i++) {
            Area area = thumb(i);
            PhotoTextures.drawThumbnail(graphics, shots.get(i).id, area.x(), area.y());
            if (area.contains(mouseX, mouseY)) {
                graphics.fill(area.x(), area.y(), area.x() + area.width(), area.y() + area.height(), 0x40FFFFFF);
            }
            if (isAdded.test(shots.get(i))) {
                PhoneDraw.check(graphics, area.x() + area.width() - 12, area.y() + 2);
            }
        }
        if (shots.isEmpty()) {
            PhoneDraw.centered(graphics, Component.translatable(loading ? "phonecraft.lua.loading" : "phonecraft.gallery.no_screenshots"),
                    AppArea.width() / 2, AppArea.height() / 2 - 10, AppArea.width() - 8, Theme.muted(), false);
        }
        PhoneDraw.header(graphics, Component.translatable("phonecraft.gallery.screenshots"));
    }

    private Area thumb(int index) {
        int left = (AppArea.width() - GalleryApp.columns() * PhotoTextures.THUMB_WIDTH - (GalleryApp.columns() - 1) * GAP) / 2;
        return new Area(left + index % GalleryApp.columns() * (PhotoTextures.THUMB_WIDTH + GAP),
                TOP + index / GalleryApp.columns() * (PhotoTextures.THUMB_HEIGHT + GAP) - scroll, PhotoTextures.THUMB_WIDTH, PhotoTextures.THUMB_HEIGHT);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        for (int i = 0; i < shots.size() && y >= TOP - GAP; i++) {
            if (thumb(i).contains(x, y)) {
                RingtonePlayer.tap();
                onPick.accept(shots.get(i));
                break;
            }
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        int rows = (shots.size() + GalleryApp.columns() - 1) / GalleryApp.columns();
        scroll = Math.clamp(scroll - (int) (amount * 17), 0,
                Math.max(0, TOP + rows * (PhotoTextures.THUMB_HEIGHT + GAP) - AppArea.height()));
        return true;
    }
}
