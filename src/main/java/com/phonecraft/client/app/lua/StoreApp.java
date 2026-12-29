package com.phonecraft.client.app.lua;

import com.phonecraft.client.AppArea;
import com.phonecraft.client.AppExporter;
import com.phonecraft.client.Area;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.LuaIcons;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhoneTextField;
import com.phonecraft.client.PhoneUi;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.client.app.AppView;
import com.phonecraft.data.AppInfo;
import com.phonecraft.data.Listing;
import com.phonecraft.lua.AppManifest;
import com.phonecraft.network.Packets;
import com.phonecraft.network.StoreService;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** The app store: everything that players published on this server, with a page for each app to install it. */
public final class StoreApp implements AppView {
    private static final int TOP = 38;
    private static final int ROW = 27;
    private static Area searchArea() {
        return new Area(4, 18, AppArea.width() - 8, 17);
    }
    private static final Area INSTALL = new Area(44, 40, 72, 18);
    /** The place of the buttons to export and to remove. */
    private static Area choices() {
        return AppArea.isShort() ? new Area(120, 40, AppArea.width() - 126, 18) : new Area(6, AppArea.height() - 22, AppArea.width() - 12, 18);
    }
    private static Area exportArea(Listing listing) {
        Area all = choices();
        return new Area(all.x(), all.y(), canRemove(listing) ? all.width() / 2 - 1 : all.width(), all.height());
    }
    private static Area removeArea() {
        Area all = choices();
        return new Area(all.x() + all.width() / 2 + 1, all.y(), all.width() - all.width() / 2 - 1, all.height());
    }

    private final PhoneUi phone;
    private final PhoneTextField search =
            new PhoneTextField(AppManifest.MAX_NAME, false, Component.translatable("phonecraft.store.search"));
    private UUID selected;
    private boolean confirmRemove;
    private int scroll;

    public StoreApp(PhoneUi phone) {
        this.phone = phone;
        ClientPhone.send(Packets.OpenStore::new);
    }

    private List<Listing> found() {
        String wanted = search.text().strip().toLowerCase(Locale.ROOT);
        return ClientPhone.listings().stream().filter(listing -> listing.name().toLowerCase(Locale.ROOT).contains(wanted)
                || listing.ownerName().toLowerCase(Locale.ROOT).contains(wanted)
                || listing.description().toLowerCase(Locale.ROOT).contains(wanted)).toList();
    }

    /** The listing whose page is open, or null for the list. It can vanish when someone takes it out of the store. */
    private Listing open() {
        return ClientPhone.listings().stream().filter(listing -> listing.id().equals(selected)).findFirst().orElse(null);
    }

    private static Optional<AppInfo> installed(Listing listing) {
        return ClientPhone.apps().stream().filter(app -> app.listing().equals(Optional.of(listing.id()))).findFirst();
    }

    private static boolean canRemove(Listing listing) {
        LocalPlayer player = Minecraft.getInstance().player;
        return StoreService.canRemove(player.getUUID(), player.hasPermissions(2), listing);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        Listing open = open();
        if (open != null) {
            renderPage(graphics, open, mouseX, mouseY);
            return;
        }
        List<Listing> listings = found();
        for (int i = 0; i < listings.size(); i++) {
            Area area = row(i);
            if (area.y() + area.height() > TOP && area.y() < AppArea.height()) {
                Listing listing = listings.get(i);
                PhoneDraw.row(graphics, area, area.contains(mouseX, mouseY) && mouseY >= TOP);
                graphics.blit(LuaIcons.of(listing.app()), area.x() + 4, area.y() + 4, 0, 0, 16, 16, 16, 16);
                PhoneDraw.text(graphics, Component.literal(listing.name()), area.x() + 25, area.y() + 3, area.width() - 30, Theme.text());
                PhoneDraw.text(graphics, Component.literal(listing.ownerName()), area.x() + 25, area.y() + 13, area.width() - 30, Theme.muted());
            }
        }
        if (listings.isEmpty()) {
            PhoneDraw.centered(graphics, Component.translatable("phonecraft.store.empty"), AppArea.width() / 2, AppArea.height() / 2, AppArea.width() - 8, Theme.muted(), false);
        }
        graphics.fill(0, 0, AppArea.width(), TOP - 1, Theme.background());
        PhoneDraw.header(graphics, Component.translatable("phonecraft.app.store"));
        search.render(graphics, searchArea());
    }

    private void renderPage(GuiGraphics graphics, Listing listing, int mouseX, int mouseY) {
        PhoneDraw.header(graphics, Component.literal(listing.name()));
        graphics.blit(LuaIcons.of(listing.app()), 6, 22, 32, 32, 0, 0, 16, 16, 16, 16);
        PhoneDraw.text(graphics, Component.translatable("phonecraft.apps.author", listing.ownerName()), 45, 21, AppArea.width() - 48, Theme.text());
        PhoneDraw.text(graphics, Component.translatable("phonecraft.store.installs", ClientPhone.installs(listing.id())), 45, 30, AppArea.width() - 48, Theme.muted());
        Optional<AppInfo> app = installed(listing);
        PhoneDraw.button(graphics, INSTALL, Component.translatable(app.isEmpty() ? "phonecraft.store.install"
                : app.get().hash().equals(listing.hash()) ? "phonecraft.apps.open" : "phonecraft.store.update"), mouseX, mouseY);
        int y = 66;
        for (FormattedCharSequence line : PhoneDraw.wrap(listing.description(), AppArea.width() - 12)) {
            if (y < (AppArea.isShort() ? AppArea.height() : choices().y()) - 10) {
                PhoneDraw.line(graphics, line, 6, y, Theme.body());
            }
            y += 10;
        }
        PhoneDraw.button(graphics, exportArea(listing), Component.translatable("phonecraft.apps.export"), mouseX, mouseY);
        if (canRemove(listing)) {
            PhoneDraw.button(graphics, removeArea(), Component.translatable(
                    confirmRemove ? "phonecraft.gallery.confirm" : "phonecraft.store.remove"), mouseX, mouseY);
        }
    }

    private Area row(int index) {
        return new Area(4, TOP + index * ROW - scroll, AppArea.width() - 8, ROW - 2);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        Listing open = open();
        if (open != null) {
            clickPage(open, x, y);
        } else if (y >= TOP) {
            List<Listing> listings = found();
            for (int i = 0; i < listings.size(); i++) {
                if (row(i).contains(x, y)) {
                    RingtonePlayer.tap();
                    selected = listings.get(i).id();
                    confirmRemove = false;
                }
            }
        }
        return true;
    }

    private void clickPage(Listing listing, double x, double y) {
        if (INSTALL.contains(x, y)) {
            RingtonePlayer.tap();
            Optional<AppInfo> app = installed(listing);
            if (app.isPresent() && app.get().hash().equals(listing.hash())) {
                phone.show(LuaAppView.open(app.get()));
            } else {
                ClientPhone.send(number -> new Packets.InstallListing(number, listing.id()));
            }
        } else if (exportArea(listing).contains(x, y)) {
            RingtonePlayer.tap();
            AppExporter.export(listing.app());
        } else if (removeArea().contains(x, y) && canRemove(listing)) {
            RingtonePlayer.tap();
            if (confirmRemove) {
                ClientPhone.send(number -> new Packets.Unpublish(number, listing.id()));
            }
            confirmRemove = !confirmRemove;
        }
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        scroll = Math.clamp(scroll - (int) (amount * ROW), 0, Math.max(0, TOP + found().size() * ROW - AppArea.height()));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        scroll = 0;
        return open() == null && search.keyPressed(key);
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        return open() == null && search.charTyped(character);
    }

    @Override
    public boolean back() {
        boolean wasOpen = open() != null;
        selected = null;
        return wasOpen;
    }
}
