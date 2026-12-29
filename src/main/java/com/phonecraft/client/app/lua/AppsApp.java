package com.phonecraft.client.app.lua;

import com.phonecraft.client.AppArea;
import com.phonecraft.client.AppExporter;
import com.phonecraft.client.Area;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.LuaIcons;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhoneUi;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.client.app.AppView;
import com.phonecraft.client.app.ai.AiApp;
import com.phonecraft.data.AppInfo;
import com.phonecraft.network.Packets;
import com.phonecraft.network.StoreService;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** The Lua apps on this phone, with a page for each to open, change or remove it. */
public final class AppsApp implements AppView {
    private static final int TOP = 18;
    private static final int ROW = 23;
    private static Area importArea() {
        return new Area(3, AppArea.height() - 20, AppArea.width() / 2 - 4, 18);
    }
    private static Area writeArea() {
        return new Area(AppArea.width() / 2 + 1, AppArea.height() - 20, AppArea.width() / 2 - 4, 18);
    }
    private static Area openArea() {
        return choice(0);
    }
    private static Area changeArea() {
        return choice(1);
    }
    private static Area publishArea() {
        Area both = choice(2);
        return new Area(both.x(), both.y(), both.width() / 2 - 1, both.height());
    }
    private static Area exportArea() {
        Area both = choice(2);
        return new Area(both.x() + both.width() / 2 + 1, both.y(), both.width() - both.width() / 2 - 1, both.height());
    }
    private static Area removeArea() {
        return choice(3);
    }

    /** A button on the page of an app, below its icon or, where there is little height, beside it. */
    private static Area choice(int index) {
        return AppArea.isShort() ? new Area(74, 21 + index * 22, AppArea.width() - 80, 18)
                : new Area(12, 78 + index * 22, AppArea.width() - 24, 18);
    }

    private final PhoneUi phone;
    private AppInfo selected;
    private boolean confirmRemove;
    private int scroll;

    public AppsApp(PhoneUi phone) {
        this.phone = phone;
        ClientPhone.send(Packets.OpenStore::new); // The publish page shows what the store says now.
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (selected != null) {
            renderSelected(graphics, mouseX, mouseY);
            return;
        }
        List<AppInfo> apps = ClientPhone.apps();
        for (int i = 0; i < apps.size(); i++) {
            Area area = row(i);
            if (area.y() + area.height() > 0 && area.y() < importArea().y()) {
                PhoneDraw.row(graphics, area, area.contains(mouseX, mouseY) && mouseY < importArea().y() - 2);
                graphics.blit(LuaIcons.of(apps.get(i)), area.x() + 3, area.y() + 2, 0, 0, 16, 16, 16, 16);
                PhoneDraw.text(graphics, Component.literal(apps.get(i).name()), area.x() + 23, area.y() + 6, area.width() - 28, Theme.text());
            }
        }
        if (apps.isEmpty()) {
            PhoneDraw.centered(graphics, Component.translatable("phonecraft.apps.empty"), AppArea.width() / 2, AppArea.height() / 2 - 14, AppArea.width() - 8, Theme.muted(), false);
        }
        graphics.fill(0, importArea().y() - 2, AppArea.width(), AppArea.height(), Theme.background());
        PhoneDraw.button(graphics, importArea(), Component.translatable("phonecraft.apps.import"), mouseX, mouseY);
        PhoneDraw.button(graphics, writeArea(), Component.translatable("phonecraft.apps.ai"), mouseX, mouseY);
        PhoneDraw.header(graphics, Component.translatable("phonecraft.app.apps"));
    }

    private void renderSelected(GuiGraphics graphics, int mouseX, int mouseY) {
        PhoneDraw.header(graphics, Component.literal(selected.name()));
        graphics.blit(LuaIcons.of(selected), (AppArea.isShort() ? 37 : AppArea.width() / 2) - 16, 24, 32, 32, 0, 0, 16, 16, 16, 16);
        if (!selected.author().isEmpty()) {
            PhoneDraw.centered(graphics, Component.translatable("phonecraft.apps.author", selected.author()),
                    AppArea.isShort() ? 37 : AppArea.width() / 2, 62, AppArea.isShort() ? 70 : AppArea.width() - 8, Theme.muted(), false);
        }
        PhoneDraw.button(graphics, openArea(), Component.translatable("phonecraft.apps.open"), mouseX, mouseY);
        PhoneDraw.button(graphics, changeArea(), Component.translatable("phonecraft.apps.change"), mouseX, mouseY);
        PhoneDraw.button(graphics, publishArea(), Component.translatable("phonecraft.store.publish"), mouseX, mouseY);
        PhoneDraw.button(graphics, exportArea(), Component.translatable("phonecraft.apps.export"), mouseX, mouseY);
        PhoneDraw.button(graphics, removeArea(), Component.translatable(
                confirmRemove ? "phonecraft.gallery.confirm" : "phonecraft.apps.remove"), mouseX, mouseY);
    }

    private Area row(int index) {
        return new Area(4, TOP + index * ROW - scroll, AppArea.width() - 8, ROW - 1);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (selected != null) {
            clickSelected(x, y);
        } else if (importArea().contains(x, y)) {
            RingtonePlayer.tap();
            phone.show(new ImportView(phone));
        } else if (writeArea().contains(x, y)) {
            RingtonePlayer.tap();
            phone.show(AiApp.forApp(phone, ""));
        } else if (y >= TOP && y < importArea().y() - 2) {
            List<AppInfo> apps = ClientPhone.apps();
            for (int i = 0; i < apps.size(); i++) {
                if (row(i).contains(x, y)) {
                    RingtonePlayer.tap();
                    selected = apps.get(i);
                    confirmRemove = false;
                }
            }
        }
        return true;
    }

    private void clickSelected(double x, double y) {
        if (openArea().contains(x, y)) {
            RingtonePlayer.tap();
            phone.show(LuaAppView.open(selected));
        } else if (changeArea().contains(x, y)) {
            RingtonePlayer.tap();
            if (StoreService.isPartOfMod(selected.hash())) {
                ClientPhone.showNotice(Component.translatable("phonecraft.notice.part_of_mod"));
            } else {
                phone.show(AiApp.forApp(phone, selected.name()));
            }
        } else if (publishArea().contains(x, y)) {
            RingtonePlayer.tap();
            phone.show(new PublishView(phone, selected));
        } else if (exportArea().contains(x, y)) {
            RingtonePlayer.tap();
            AppExporter.export(selected);
        } else if (removeArea().contains(x, y)) {
            RingtonePlayer.tap();
            if (confirmRemove) {
                String name = selected.name();
                selected = null;
                ClientPhone.send(number -> new Packets.RemoveApp(number, name));
            }
            confirmRemove = !confirmRemove;
        } else {
            confirmRemove = false;
        }
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        int bottom = TOP + ClientPhone.apps().size() * ROW;
        scroll = Math.clamp(scroll - (int) (amount * ROW), 0, Math.max(0, bottom - importArea().y() + 4));
        return true;
    }

    @Override
    public boolean back() {
        boolean wasSelected = selected != null;
        selected = null;
        return wasSelected;
    }
}
