package com.phonecraft.client.app.music;

import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhoneUi;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.client.app.AppView;
import com.phonecraft.client.music.MusicImporter;
import com.phonecraft.client.music.MusicPlayer;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** Adds songs from the player's computer: picked in a window, dropped on the game, or from the music folder. */
final class AddMusicView implements AppView {
    private static final int TICKS_BETWEEN_LISTINGS = 20;
    private static final int ROW = 20;
    private static final int BUTTON = 18;

    private final PhoneUi phone;
    private List<Path> files = MusicImporter.files();
    private int scroll;
    private int ticks;

    AddMusicView(PhoneUi phone) {
        this.phone = phone;
    }

    private static Area chooseArea() {
        return new Area(4, 19, AppArea.width() - 8, BUTTON);
    }

    private static List<FormattedCharSequence> explanation() {
        int max = MusicPlayer.songs() == null ? 0 : MusicPlayer.songs().maxMegabytes();
        return PhoneDraw.wrap(Component.translatable("phonecraft.music.drop", max).getString(), AppArea.width() - 10);
    }

    private static int listTop() {
        return chooseArea().y() + BUTTON + 6 + explanation().size() * 9;
    }

    private static Area folderArea() {
        return new Area(4, AppArea.height() - 20, (AppArea.width() - 10) / 2, BUTTON);
    }

    private static Area allArea() {
        return new Area(folderArea().x() + folderArea().width() + 2, AppArea.height() - 20, folderArea().width(), BUTTON);
    }

    private Area row(int index) {
        return new Area(4, listTop() + index * ROW - scroll, AppArea.width() - 8, ROW - 1);
    }

    private static int listBottom() {
        return folderArea().y() - (MusicImporter.status() == null ? 2 : 13);
    }

    @Override
    public void tick() {
        if (++ticks % TICKS_BETWEEN_LISTINGS == 0) {
            files = MusicImporter.files();
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int top = listTop();
        int bottom = listBottom();
        for (int i = 0; i < files.size(); i++) {
            Area area = row(i);
            if (area.y() + area.height() > top && area.y() < bottom) {
                PhoneDraw.row(graphics, area, area.contains(mouseX, mouseY) && mouseY >= top && mouseY < bottom);
                PhoneDraw.text(graphics, Component.literal(files.get(i).getFileName().toString()), area.x() + 6, area.y() + 5, area.width() - 12, Theme.text());
            }
        }
        graphics.fill(0, 0, AppArea.width(), top - 1, Theme.background());
        PhoneDraw.header(graphics, Component.translatable("phonecraft.music.add"));
        PhoneDraw.button(graphics, chooseArea(), Component.translatable("phonecraft.music.choose"), mouseX, mouseY);
        int y = chooseArea().y() + BUTTON + 3;
        for (FormattedCharSequence line : explanation()) {
            PhoneDraw.line(graphics, line, 5, y, Theme.muted());
            y += 9;
        }
        graphics.fill(0, bottom, AppArea.width(), AppArea.height(), Theme.background());
        Component status = MusicImporter.status();
        if (status != null) {
            PhoneDraw.centered(graphics, status, AppArea.width() / 2, bottom + 2, AppArea.width() - 8, Theme.text(), false);
        }
        PhoneDraw.button(graphics, folderArea(), Component.translatable("phonecraft.music.folder"), mouseX, mouseY);
        if (!files.isEmpty()) {
            PhoneDraw.button(graphics, allArea(), Component.translatable("phonecraft.music.add_all"), mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        boolean inList = y >= listTop() && y < listBottom();
        if (!chooseArea().contains(x, y) && !folderArea().contains(x, y) && !allArea().contains(x, y) && !inList || MusicImporter.refuse()) {
            return true;
        }
        RingtonePlayer.tap();
        if (chooseArea().contains(x, y)) {
            MusicImporter.choose();
        } else if (folderArea().contains(x, y)) {
            Util.getPlatform().openPath(MusicImporter.folder());
        } else if (allArea().contains(x, y)) {
            MusicImporter.add(files);
        } else {
            for (int i = 0; i < files.size(); i++) {
                if (row(i).contains(x, y)) {
                    MusicImporter.add(List.of(files.get(i)));
                }
            }
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        scroll = Math.clamp(scroll - (int) (amount * ROW), 0, Math.max(0, listTop() + files.size() * ROW - listBottom()));
        return true;
    }

    @Override
    public boolean back() {
        phone.show(MusicApp.ownSongs(phone));
        return true;
    }
}
