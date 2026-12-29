package com.phonecraft.client.app.market;

import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.data.Offer;
import com.phonecraft.network.Packets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** One offer: what the item is, and the buttons to buy it or, for its seller, to take it back. */
final class OfferPage {
    private static final int LINE = 10;
    private static final int TEXT_TOP = 60;

    private final UUID id;
    private int sales = 1;
    private int scroll;

    OfferPage(Offer offer) {
        id = offer.id();
    }

    /** The offer as it is now, or null once it is sold out or was taken back. */
    private Offer offer() {
        return ClientPhone.offers() == null ? null : ClientPhone.offers().stream().filter(offer -> offer.id().equals(id)).findFirst().orElse(null);
    }

    boolean isGone() {
        return offer() == null;
    }

    private static boolean isOwn(Offer offer) {
        return offer.seller().equals(Minecraft.getInstance().player.getUUID());
    }

    /** The big button at the bottom. */
    private static Area mainArea() {
        return new Area(5, AppArea.height() - 22, AppArea.width() - 10, 18);
    }

    private static int countTop() {
        return AppArea.height() - 42;
    }

    private static Area lessArea() {
        return new Area(5, countTop(), 18, 18);
    }

    private static Area moreArea() {
        return new Area(55, countTop(), 18, 18);
    }

    private static int textBottom(Offer offer) {
        return MarketApp.canTrade() && !isOwn(offer) ? countTop() - 2 : MarketApp.canTrade() ? mainArea().y() - 2 : AppArea.height() - 24;
    }

    private static List<FormattedCharSequence> lines(Offer offer) {
        List<FormattedCharSequence> lines = new ArrayList<>();
        Wares.about(offer.item()).forEach(line -> lines.addAll(PhoneDraw.wrap(line.getString(), AppArea.width() - 12)));
        return lines;
    }

    void render(GuiGraphics graphics, int mouseX, int mouseY) {
        Offer offer = offer();
        sales = Math.clamp(sales, 1, offer.sales());
        PhoneDraw.header(graphics, offer.item().getHoverName());
        PhoneDraw.panel(graphics, 5, 20, 38, 38, Theme.surface(), Theme.shade());
        Wares.item(graphics, offer.item(), 8, 22, 2);
        Wares.price(graphics, Wares.amount(offer), offer.price(), 48, 22, Theme.highlight());
        PhoneDraw.text(graphics, Component.translatable("phonecraft.market.by", offer.sellerName()), 48, 33, AppArea.width() - 52, Theme.text());
        PhoneDraw.text(graphics, Component.translatable("phonecraft.market.left", offer.sales()), 48, 44, AppArea.width() - 52, Theme.muted());

        List<FormattedCharSequence> lines = lines(offer);
        int visible = (textBottom(offer) - TEXT_TOP) / LINE;
        scroll = Math.clamp(scroll, 0, Math.max(0, lines.size() - visible));
        for (int i = 0; i < Math.min(visible, lines.size() - scroll); i++) {
            PhoneDraw.line(graphics, lines.get(scroll + i), 6, TEXT_TOP + 2 + i * LINE, Theme.body());
        }

        if (!MarketApp.canTrade()) {
            int y = AppArea.height() - 22;
            for (FormattedCharSequence line : PhoneDraw.wrap(Component.translatable("phonecraft.notice.market_in_hand").getString(), AppArea.width() - 12)) {
                PhoneDraw.line(graphics, line, 6, y, Theme.muted());
                y += LINE;
            }
        } else if (isOwn(offer)) {
            PhoneDraw.button(graphics, mainArea(), Component.translatable("phonecraft.market.take_back"), mouseX, mouseY);
        } else {
            renderBuying(graphics, offer, mouseX, mouseY);
        }
    }

    private void renderBuying(GuiGraphics graphics, Offer offer, int mouseX, int mouseY) {
        PhoneDraw.button(graphics, lessArea(), Component.literal("-"), mouseX, mouseY);
        PhoneDraw.centered(graphics, Component.literal(String.valueOf(sales * offer.each())), 39, countTop() + 5, 30, Theme.text(), false);
        PhoneDraw.button(graphics, moreArea(), Component.literal("+"), mouseX, mouseY);
        Packets.BankAccount account = ClientPhone.bankAccount();
        long price = (long) sales * offer.price();
        if (account != null) {
            PhoneDraw.text(graphics, Component.translatable("phonecraft.market.in_bank"), 78, countTop(), AppArea.width() - 82, Theme.muted());
            Wares.price(graphics, Component.empty(), account.balance(), 78, countTop() + 9, account.balance() < price ? 0xFFE0485A : Theme.text());
        }
        PhoneDraw.button(graphics, mainArea(), Component.translatable("phonecraft.market.buy", String.valueOf(price)), mouseX, mouseY);
    }

    void mouseClicked(double x, double y) {
        Offer offer = offer();
        if (offer == null || !MarketApp.canTrade()) {
            return;
        }
        if (mainArea().contains(x, y)) {
            RingtonePlayer.tap();
            if (isOwn(offer)) {
                ClientPhone.send(number -> new Packets.TakeBackOffer(number, id));
            } else {
                int wanted = sales;
                sales = 1; // Another tap must not buy as many again.
                ClientPhone.send(number -> new Packets.BuyOffer(number, id, wanted));
            }
            ClientPhone.openMarket();
        } else if (!isOwn(offer) && lessArea().contains(x, y)) {
            RingtonePlayer.tap();
            sales = Math.max(1, sales - 1);
        } else if (!isOwn(offer) && moreArea().contains(x, y)) {
            RingtonePlayer.tap();
            sales = Math.min(offer.sales(), sales + 1);
        }
    }

    void mouseScrolled(double amount) {
        scroll -= (int) Math.signum(amount);
    }
}
