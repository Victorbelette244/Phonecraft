package com.phonecraft.client.app.lua;

import com.phonecraft.client.AppArea;
import com.phonecraft.client.AppImporter;
import com.phonecraft.client.Area;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhoneUi;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.client.app.AppView;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** The .lua files in the apps folder. Tapping one installs it, or updates it if it is already on the phone. */
final class ImportView implements AppView {
    private static final int TICKS_BETWEEN_LISTINGS = 20;
    private static final int TOP = 42;
    private static final int ROW = 20;
    private static Area folderArea() {
        return new Area(4, AppArea.height() - 20, AppArea.width() - 8, 18);
    }

    private final PhoneUi phone;
    private List<Path> files = AppImporter.files();
    private int scroll;
    private int ticks;

    ImportView(PhoneUi phone) {
        this.phone = phone;
    }

    @Override
    public void tick() {
        if (++ticks % TICKS_BETWEEN_LISTINGS == 0) {
            files = AppImporter.files();
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        for (int i = 0; i < files.size(); i++) {
            Area area = row(i);
            if (area.y() + area.height() > 0 && area.y() < folderArea().y()) {
                PhoneDraw.row(graphics, area, area.contains(mouseX, mouseY) && mouseY >= TOP - 1 && mouseY < folderArea().y() - 2);
                PhoneDraw.text(graphics, Component.literal(files.get(i).getFileName().toString()), area.x() + 6, area.y() + 5,
                        area.width() - 12, Theme.text());
            }
        }
        graphics.fill(0, 0, AppArea.width(), TOP - 1, Theme.background());
        PhoneDraw.header(graphics, Component.translatable("phonecraft.apps.import"));
        int y = 19;
        for (FormattedCharSequence line : PhoneDraw.wrap(Component.translatable("phonecraft.apps.drop").getString(), AppArea.width() - 10)) {
            PhoneDraw.line(graphics, line, 5, y, Theme.muted());
            y += 9;
        }
        graphics.fill(0, folderArea().y() - 2, AppArea.width(), AppArea.height(), Theme.background());
        PhoneDraw.button(graphics, folderArea(), Component.translatable("phonecraft.apps.folder"), mouseX, mouseY);
    }

    private Area row(int index) {
        return new Area(4, TOP + index * ROW - scroll, AppArea.width() - 8, ROW - 1);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (folderArea().contains(x, y)) {
            RingtonePlayer.tap();
            Util.getPlatform().openPath(AppImporter.folder());
        } else if (y >= TOP - 1 && y < folderArea().y() - 2) {
            for (int i = 0; i < files.size(); i++) {
                if (row(i).contains(x, y)) {
                    RingtonePlayer.tap();
                    AppImporter.install(files.get(i));
                }
            }
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        scroll = Math.clamp(scroll - (int) (amount * ROW), 0, Math.max(0, TOP + files.size() * ROW - folderArea().y() + 4));
        return true;
    }

    @Override
    public boolean back() {
        phone.show(new AppsApp(phone));
        return true;
    }
}
