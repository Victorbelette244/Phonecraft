package com.phonecraft.client.laptop;

import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.Device;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.client.app.AppView;
import com.phonecraft.data.PhoneSettings;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Chooses how the mouse of the laptop looks. */
final class CursorPage implements AppView {
    private static final int ROW = 28;

    private static Area row(int look) {
        return new Area(4, 20 + look * ROW, AppArea.width() - 8, ROW - 3);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        PhoneDraw.header(graphics, Component.translatable("phonecraft.app.mouse"));
        PhoneSettings settings = Device.current().settings();
        for (int look = 0; look < PhoneSettings.CURSORS; look++) {
            Area area = row(look);
            PhoneDraw.row(graphics, area, area.contains(mouseX, mouseY));
            Cursor.ARROW.draw(graphics, area.x() + 8, area.y() + 5, settings.withCursor(look));
            PhoneDraw.text(graphics, Cursor.title(look), area.x() + 28, area.y() + 7, area.width() - 44, Theme.text());
            if (look == settings.cursor()) {
                PhoneDraw.check(graphics, area.x() + area.width() - 15, area.y() + 6);
            }
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        for (int look = 0; look < PhoneSettings.CURSORS; look++) {
            if (row(look).contains(x, y)) {
                Device.current().save(Device.current().settings().withCursor(look));
                RingtonePlayer.tap();
            }
        }
        return true;
    }
}
