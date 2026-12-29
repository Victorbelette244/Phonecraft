package com.phonecraft.client.app.market;

import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.Device;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhoneTextField;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.client.app.AppView;
import com.phonecraft.data.Offer;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Minemazon, where players sell items to each other for the diamonds in their bank accounts. */
public final class MarketApp implements AppView {
    private static final int LIST_TOP = 38;
    private static final int ROW = 27;
    private static final int WIDEST_ROW = 170;
    private static final int TABS = 20;
    private static final int REFRESH_TICKS = 30;
    private static final int MAX_SEARCH = 30;

    private enum Tab { SHOP, SELL, MINE }

    private final PhoneTextField search = new PhoneTextField(MAX_SEARCH, false, Component.translatable("phonecraft.market.search"));
    private final SellPage sellPage = new SellPage(() -> tab(Tab.MINE));
    private Tab tab = Tab.SHOP;
    /** The offer that is open, or null for the list. */
    private OfferPage open;
    private int scroll;
    private int age;

    public MarketApp() {
        ClientPhone.openMarket();
    }

    private void tab(Tab next) {
        tab = next;
        scroll = 0;
    }

    @Override
    public void tick() {
        if (++age % REFRESH_TICKS == 0) {
            ClientPhone.openMarket();
        }
        if (open != null && open.isGone()) {
            open = null;
        }
    }

    private static Area tabArea(Tab tab) {
        int width = (AppArea.width() - 8) / Tab.values().length;
        return new Area(4 + tab.ordinal() * width, AppArea.height() - TABS + 1, width - 1, TABS - 3);
    }

    private int listTop() {
        return tab == Tab.SHOP ? LIST_TOP : 19;
    }

    private static Area searchArea() {
        return new Area(4, 18, AppArea.width() - 8, 17);
    }

    private static int columns() {
        return Math.ceilDiv(AppArea.width() - 8, WIDEST_ROW);
    }

    private Area row(int index) {
        int width = (AppArea.width() - 8) / columns();
        return new Area(4 + index % columns() * width, listTop() + index / columns() * ROW - scroll, width - (columns() > 1 ? 2 : 0), ROW - 2);
    }

    private static UUID player() {
        return Minecraft.getInstance().player.getUUID();
    }

    private List<Offer> found() {
        if (ClientPhone.offers() == null) {
            return List.of();
        }
        if (tab == Tab.MINE) {
            return ClientPhone.offers().stream().filter(offer -> offer.seller().equals(player())).toList();
        }
        String wanted = search.text().strip().toLowerCase(Locale.ROOT);
        return ClientPhone.offers().stream().filter(offer -> offer.item().getHoverName().getString().toLowerCase(Locale.ROOT).contains(wanted)
                || offer.sellerName().toLowerCase(Locale.ROOT).contains(wanted)).toList();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (open != null && !open.isGone()) {
            open.render(graphics, mouseX, mouseY);
            return;
        }
        int bottom = AppArea.height() - TABS;
        if (tab == Tab.SELL) {
            sellPage.render(graphics, mouseX, mouseY, bottom);
        } else {
            renderList(graphics, mouseX, mouseY, bottom);
        }
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, Wares.IN_FRONT);
        graphics.fill(0, 0, AppArea.width(), tab == Tab.SHOP ? LIST_TOP - 1 : 17, Theme.background());
        PhoneDraw.header(graphics, Component.literal("Minemazon"));
        if (tab == Tab.SHOP) {
            search.render(graphics, searchArea());
        }
        graphics.fill(0, bottom, AppArea.width(), AppArea.height(), Theme.background());
        for (Tab each : Tab.values()) {
            Wares.tab(graphics, tabArea(each), Component.translatable("phonecraft.market." + each.name().toLowerCase(Locale.ROOT)), each == tab, mouseX, mouseY);
        }
        graphics.pose().popPose();
    }

    private void renderList(GuiGraphics graphics, int mouseX, int mouseY, int bottom) {
        List<Offer> offers = found();
        scroll = Math.clamp(scroll, 0, Math.max(0, listTop() + Math.ceilDiv(offers.size(), columns()) * ROW - bottom));
        for (int i = 0; i < offers.size(); i++) {
            Area area = row(i);
            if (area.y() + area.height() > listTop() && area.y() < bottom) {
                renderRow(graphics, offers.get(i), area, mouseY >= listTop() && mouseY < bottom && area.contains(mouseX, mouseY));
            }
        }
        if (offers.isEmpty()) {
            String key = ClientPhone.offers() == null ? "phonecraft.lua.loading" : tab == Tab.MINE ? "phonecraft.market.none_yours"
                    : search.text().isBlank() ? "phonecraft.market.empty" : "phonecraft.market.not_found";
            int y = listTop() + 20;
            for (var line : PhoneDraw.wrap(Component.translatable(key).getString(), AppArea.width() - 20)) {
                PhoneDraw.line(graphics, line, (AppArea.width() - PhoneDraw.width(line)) / 2, y, Theme.muted());
                y += 10;
            }
        }
    }

    private void renderRow(GuiGraphics graphics, Offer offer, Area area, boolean hovered) {
        PhoneDraw.row(graphics, area, hovered);
        Wares.item(graphics, offer.item(), area.x() + 4, area.y() + 4, 1);
        int right = area.x() + area.width() - 5;
        PhoneDraw.text(graphics, offer.item().getHoverName(), area.x() + 24, area.y() + 3, right - area.x() - 24, Theme.text());
        int end = Wares.price(graphics, Wares.amount(offer), offer.price(), area.x() + 24, area.y() + 13, Theme.highlight());
        Component about = tab == Tab.MINE ? Component.translatable("phonecraft.market.left", offer.sales()) : Component.literal(offer.sellerName());
        int width = PhoneDraw.width(about);
        if (width <= right - end - 5) {
            PhoneDraw.text(graphics, about, right - width, area.y() + 13, width, Theme.muted());
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (open != null) {
            open.mouseClicked(x, y);
            return true;
        }
        for (Tab each : Tab.values()) {
            if (tabArea(each).contains(x, y)) {
                RingtonePlayer.tap();
                sellPage.reset();
                tab(each);
                return true;
            }
        }
        if (tab == Tab.SELL) {
            sellPage.mouseClicked(x, y, AppArea.height() - TABS);
        } else if (y >= listTop() && y < AppArea.height() - TABS) {
            List<Offer> offers = found();
            for (int i = 0; i < offers.size(); i++) {
                if (row(i).contains(x, y)) {
                    RingtonePlayer.tap();
                    open = new OfferPage(offers.get(i));
                    return true;
                }
            }
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        if (open != null) {
            open.mouseScrolled(amount);
        } else if (tab == Tab.SELL) {
            sellPage.mouseScrolled(amount);
        } else {
            scroll -= (int) (amount * ROW);
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (open != null) {
            return false;
        }
        if (tab == Tab.SELL) {
            return sellPage.keyPressed(key);
        }
        return tab == Tab.SHOP && search.keyPressed(key);
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        if (open != null) {
            return false;
        }
        if (tab == Tab.SELL) {
            return sellPage.charTyped(character);
        }
        return tab == Tab.SHOP && search.charTyped(character);
    }

    @Override
    public boolean back() {
        if (open != null) {
            open = null;
            return true;
        }
        return tab == Tab.SELL && sellPage.back();
    }

    /** Whether the player holds the device. A television stands where anyone could tap it, so there it only shows what is for sale. */
    static boolean canTrade() {
        return !Device.current().isTv();
    }
}
