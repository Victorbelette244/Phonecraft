package com.phonecraft.network;

import com.phonecraft.data.BankLedger;
import com.phonecraft.data.Goods;
import com.phonecraft.data.Market;
import com.phonecraft.data.Offer;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * Minemazon on the server: players offer items, and others pay for them from their bank account. As with the bank, every move is
 * written to disk at once, first the side that something leaves. A crash in between must not leave more items than before.
 */
public final class MarketService {
    private static final int TICKS_BETWEEN_MOVES = 5;
    /** Items with more written in them than this, such as long books, would be too much to send to everyone who looks. */
    private static final int MAX_ITEM_BYTES = 4000;
    private static final int OFFERS_PER_PACKET = 25;

    private MarketService() {}

    /** The client asks again and again while the app is open, and only gets the offers when they have changed. */
    static void open(ServerPlayer player, Packets.OpenMarket packet) {
        Market market = Market.get(player.server);
        if (packet.revision() == market.revision()) {
            return;
        }
        List<Offer> offers = market.offers();
        for (int from = 0; from == 0 || from < offers.size(); from += OFFERS_PER_PACKET) {
            int to = Math.min(offers.size(), from + OFFERS_PER_PACKET);
            PhoneService.send(player, new Packets.Offers(market.revision(), from == 0, to == offers.size(), offers.subList(from, to)));
        }
        if (canTrade(player, packet.number())) {
            BankService.sendAccount(player);
        }
    }

    /** Anyone could tap a television, and that would be with the money of the player whose game runs it. */
    private static boolean canTrade(ServerPlayer player, String number) {
        return !PhoneService.heldPhone(player, number).isEmpty();
    }

    private static boolean start(ServerPlayer player, String number) {
        if (!canTrade(player, number)) {
            PhoneService.notice(player, "phonecraft.notice.market_in_hand");
            return false;
        }
        if (PhoneService.tooSoon(player, TICKS_BETWEEN_MOVES)) {
            PhoneService.notice(player, "phonecraft.notice.too_fast");
            return false;
        }
        return true;
    }

    static void sell(ServerPlayer player, Packets.SellItem packet) {
        if (!start(player, packet.number())) {
            return;
        }
        Inventory inventory = player.getInventory();
        ItemStack kind = packet.slot() >= 0 && packet.slot() < inventory.items.size() ? inventory.items.get(packet.slot()) : ItemStack.EMPTY;
        Market market = Market.get(player.server);
        if (kind.isEmpty() || !BuiltInRegistries.ITEM.getKey(kind.getItem()).equals(packet.item())) {
            PhoneService.notice(player, "phonecraft.notice.market_moved");
        } else if (PhoneService.isPhone(kind, packet.number())) {
            PhoneService.notice(player, "phonecraft.notice.market_this_phone");
        } else if (size(player, kind) > MAX_ITEM_BYTES) {
            PhoneService.notice(player, "phonecraft.notice.market_too_big");
        } else if (market.isFull(player.getUUID(), kind, packet.each(), packet.price())) {
            PhoneService.notice(player, "phonecraft.notice.market_full");
        } else if (!market.sell(player.getUUID(), player.getGameProfile().getName(), inventory, kind, packet.each(), packet.price(), packet.sales())) {
            PhoneService.notice(player, "phonecraft.notice.market_moved");
        } else {
            player.server.getPlayerList().saveAll();
            BankService.save(player);
            PhoneService.notice(player, "phonecraft.notice.market_offered");
        }
    }

    private static int size(ServerPlayer player, ItemStack kind) {
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), player.registryAccess());
        try {
            ItemStack.STREAM_CODEC.encode(buffer, kind);
            return buffer.readableBytes();
        } finally {
            buffer.release();
        }
    }

    static void buy(ServerPlayer player, Packets.BuyOffer packet) {
        if (!start(player, packet.number())) {
            return;
        }
        Market market = Market.get(player.server);
        Offer offer = market.find(packet.offer()).orElse(null);
        Market.Sale result = offer == null ? Market.Sale.GONE : market.buy(player.getUUID(), offer, packet.sales(),
                Goods.room(player.getInventory(), offer.item()), BankLedger.get(player.server));
        if (result == Market.Sale.DONE) {
            BankService.save(player);
            Goods.give(player.getInventory(), offer.item(), offer.each() * packet.sales());
            player.server.getPlayerList().saveAll();
            BankService.announce(player, offer.seller(), offer.price() * packet.sales(), offer.describe(packet.sales()));
        }
        PhoneService.notice(player, switch (result) {
            case DONE -> "phonecraft.notice.market_bought";
            case GONE -> "phonecraft.notice.market_gone";
            case NO_ROOM -> "phonecraft.notice.bank_no_room";
            case TOO_LITTLE -> "phonecraft.notice.market_too_little";
            case SELLER_FULL -> "phonecraft.notice.bank_full";
        });
        BankService.sendAccount(player);
    }

    static void takeBack(ServerPlayer player, Packets.TakeBackOffer packet) {
        if (!start(player, packet.number())) {
            return;
        }
        Market market = Market.get(player.server);
        Offer offer = market.find(packet.offer()).orElse(null);
        if (offer == null) {
            PhoneService.notice(player, "phonecraft.notice.market_sold_out");
            return;
        }
        UUID id = player.getUUID();
        int items = market.takeBack(id, offer, Goods.room(player.getInventory(), offer.item()));
        if (items == 0) {
            PhoneService.notice(player, "phonecraft.notice.bank_no_room");
            return;
        }
        BankService.save(player);
        Goods.give(player.getInventory(), offer.item(), items);
        player.server.getPlayerList().saveAll();
        PhoneService.notice(player, items < offer.each() * offer.sales() ? "phonecraft.notice.bank_partly" : "phonecraft.notice.market_returned");
    }
}
