package com.phonecraft.client.camera;

import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhotoTextures;
import com.phonecraft.client.PixelIcon;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.data.MotionAlerts.Alert;
import com.phonecraft.network.Packets;
import com.phonecraft.network.Packets.UseCameras.Action;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** The last times that cameras saw someone walk by, with the photos. */
final class AlertsPage {
    private static final int TOP = 18;
    private static final int ROW = PhotoTextures.THUMB_HEIGHT + 8;

    private int scroll;
    /** The photo that is open, or null. */
    private UUID open;
    private boolean confirmClear;

    AlertsPage() {
        ClientPhone.openAlerts();
    }

    private static Area clearArea() {
        return new Area(3, AppArea.height() - 20, AppArea.width() - 6, 18);
    }

    private Area row(int index) {
        return new Area(4, TOP + index * ROW - scroll, AppArea.width() - 8, ROW - 2);
    }

    private Area saveArea() {
        return PhotoTextures.largeButton(open, 0, 1);
    }

    void render(GuiGraphics graphics, int mouseX, int mouseY) {
        if (open != null) {
            PhotoTextures.drawLarge(graphics, open);
            PhoneDraw.button(graphics, saveArea(), Component.translatable("phonecraft.photos.save"), mouseX, mouseY);
            return;
        }
        List<Alert> alerts = ClientPhone.alerts();
        if (alerts == null || alerts.isEmpty()) {
            int y = 40;
            for (var line : PhoneDraw.wrap(Component.translatable(alerts == null ? "phonecraft.lua.loading" : "phonecraft.cameras.alerts.empty").getString(), AppArea.width() - 16)) {
                PhoneDraw.line(graphics, line, (AppArea.width() - PhoneDraw.width(line)) / 2, y, Theme.muted());
                y += 10;
            }
        } else {
            int bottom = clearArea().y() - 2;
            scroll = Math.clamp(scroll, 0, Math.max(0, TOP + alerts.size() * ROW - bottom));
            for (int i = 0; i < alerts.size(); i++) {
                Area area = row(i);
                if (area.y() + area.height() > 0 && area.y() < bottom) {
                    renderRow(graphics, alerts.get(i), area, mouseY >= TOP && mouseY < bottom && area.contains(mouseX, mouseY));
                }
            }
            graphics.fill(0, bottom, AppArea.width(), AppArea.height(), Theme.background());
            PhoneDraw.button(graphics, clearArea(), Component.translatable(confirmClear ? "phonecraft.gallery.confirm" : "phonecraft.cameras.alerts.clear"), mouseX, mouseY);
        }
        PhoneDraw.header(graphics, Component.translatable("phonecraft.cameras.alerts"));
    }

    private static void renderRow(GuiGraphics graphics, Alert alert, Area area, boolean hovered) {
        PhoneDraw.row(graphics, area, hovered && alert.photo());
        int x = area.x() + 3;
        if (alert.photo()) {
            PhotoTextures.drawThumbnail(graphics, alert.id(), x, area.y() + 2);
        } else {
            graphics.fill(x, area.y() + 2, x + PhotoTextures.THUMB_WIDTH, area.y() + 2 + PhotoTextures.THUMB_HEIGHT, Theme.field());
            PixelIcon.PERSON.draw(graphics, x + PhotoTextures.THUMB_WIDTH / 2 - 4, area.y() + PhotoTextures.THUMB_HEIGHT / 2 - 3, Theme.muted());
        }
        x += PhotoTextures.THUMB_WIDTH + 5;
        int width = area.x() + area.width() - x - 3;
        PhoneDraw.text(graphics, Component.literal(alert.who()), x, area.y() + 6, width, Theme.text());
        PhoneDraw.text(graphics, Component.literal(alert.camera()), x, area.y() + 18, width, Theme.muted());
        PhoneDraw.text(graphics, Component.literal(time(alert.at())), x, area.y() + 30, width, Theme.muted());
    }

    /** The time of an alert from today, or else its date. */
    private static String time(long at) {
        ZonedDateTime when = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault());
        Locale locale = Locale.forLanguageTag(Minecraft.getInstance().getLanguageManager().getSelected().replace('_', '-'));
        String time = when.format(DateTimeFormatter.ofPattern("HH:mm"));
        return when.toLocalDate().equals(LocalDate.now()) ? time
                : when.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(locale)) + " " + time;
    }

    void mouseClicked(double x, double y) {
        if (open != null) {
            if (saveArea().contains(x, y)) {
                RingtonePlayer.tap();
                UUID photo = open;
                ClientPhone.send(number -> new Packets.KeepPhoto(number, photo));
            }
            return;
        }
        List<Alert> alerts = ClientPhone.alerts();
        if (alerts == null || alerts.isEmpty() || y < TOP) {
            return;
        }
        if (y >= clearArea().y() - 2) {
            if (clearArea().contains(x, y)) {
                RingtonePlayer.tap();
                if (confirmClear) {
                    ClientPhone.useCameras(Action.CLEAR_ALERTS, null, "", null);
                }
                confirmClear = !confirmClear;
            }
            return;
        }
        confirmClear = false;
        for (int i = 0; i < alerts.size(); i++) {
            if (row(i).contains(x, y) && alerts.get(i).photo()) {
                RingtonePlayer.tap();
                open = alerts.get(i).id();
                return;
            }
        }
    }

    void mouseScrolled(double amount) {
        scroll -= (int) (amount * 17);
    }

    /** Returns false if there is nothing left to close. */
    boolean back() {
        boolean wasOpen = open != null;
        open = null;
        return wasOpen;
    }
}
