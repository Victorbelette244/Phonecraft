package com.phonecraft.data;

import com.mojang.logging.LogUtils;
import com.phonecraft.data.BankLedger.Result;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import org.slf4j.Logger;

/**
 * Everything for sale in Minemazon. What a player offers leaves their inventory at once and is kept here, so it can be bought
 * while they are away and can not be sold twice.
 */
public final class Market extends SavedData {
    public static final int MAX_OFFERS = 1000;
    public static final int MAX_PER_PLAYER = 20;
    /** How many items one offer can hold. */
    public static final int MAX_ITEMS = 100_000;

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String FILE = "phonecraft_market";

    public enum Sale { DONE, GONE, NO_ROOM, TOO_LITTLE, SELLER_FULL }

    /** The newest first. */
    private final List<Offer> offers = new ArrayList<>();
    /** Goes up with every change, so a client knows whether it is up to date. */
    private int revision = 1;

    public static Market get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(Market::new, Market::load), FILE);
    }

    public List<Offer> offers() {
        return List.copyOf(offers);
    }

    public int revision() {
        return revision;
    }

    public Optional<Offer> find(UUID id) {
        return offers.stream().filter(offer -> offer.id().equals(id)).findFirst();
    }

    private void changed() {
        revision++;
        setDirty();
    }

    private void replace(Offer offer, int sales) {
        if (sales == 0) {
            offers.remove(offer);
        } else {
            offers.set(offers.indexOf(offer), offer.withSales(sales));
        }
        changed();
    }

    /** The offer that more of the same would be added to. */
    private Optional<Offer> same(UUID seller, ItemStack item, int each, int price) {
        return offers.stream().filter(offer -> offer.seller().equals(seller) && offer.each() == each && offer.price() == price
                && ItemStack.isSameItemSameComponents(offer.item(), item)).findFirst();
    }

    public boolean isFull(UUID seller, ItemStack item, int each, int price) {
        return same(seller, item, each, price).isEmpty() && (offers.size() >= MAX_OFFERS
                || offers.stream().filter(offer -> offer.seller().equals(seller)).count() >= MAX_PER_PLAYER);
    }

    /** Takes the items out of the inventory and offers them. Returns false and changes nothing if that is not possible. */
    public boolean sell(UUID seller, String name, Inventory inventory, ItemStack kind, int each, int price, int sales) {
        ItemStack item = kind.copyWithCount(1);
        Optional<Offer> same = same(seller, item, each, price);
        long all = (long) each * ((long) sales + same.map(Offer::sales).orElse(0));
        if (item.isEmpty() || each <= 0 || sales <= 0 || price <= 0 || price > BankLedger.MAX_BALANCE || all > MAX_ITEMS
                || isFull(seller, item, each, price) || !Goods.take(inventory, item, each * sales)) {
            return false;
        }
        if (same.isPresent()) {
            replace(same.get(), same.get().sales() + sales);
        } else {
            offers.addFirst(new Offer(UUID.randomUUID(), seller, name, item, each, price, sales));
            changed();
        }
        return true;
    }

    /** Moves the money and takes the items out of the market. The caller gives them to the buyer, who has room for them. */
    public Sale buy(UUID buyer, Offer offer, int sales, int room, BankLedger ledger) {
        if (!offers.contains(offer) || sales <= 0 || sales > offer.sales() || offer.seller().equals(buyer)) {
            return Sale.GONE;
        }
        if (offer.each() * sales > room) {
            return Sale.NO_ROOM;
        }
        long price = (long) offer.price() * sales;
        if (price > ledger.balance(buyer)) {
            return Sale.TOO_LITTLE;
        }
        Result paid = ledger.send(buyer, offer.seller(), (int) price, offer.describe(sales));
        if (paid != Result.DONE) {
            return paid == Result.TOO_LITTLE ? Sale.TOO_LITTLE : Sale.SELLER_FULL;
        }
        replace(offer, offer.sales() - sales);
        return Sale.DONE;
    }

    /** Takes as many sales as fit out of the market for the seller, and returns how many items the caller has to give back. */
    public int takeBack(UUID seller, Offer offer, int room) {
        if (!offers.contains(offer) || !offer.seller().equals(seller)) {
            return 0;
        }
        int sales = Math.min(offer.sales(), room / offer.each());
        if (sales > 0) {
            replace(offer, offer.sales() - sales);
        }
        return sales * offer.each();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        ListTag list = new ListTag();
        offers.forEach(offer -> list.add(Offer.CODEC.encodeStart(ops, offer).getOrThrow()));
        tag.put("offers", list);
        return tag;
    }

    public static Market load(CompoundTag tag, HolderLookup.Provider registries) {
        RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        Market market = new Market();
        // One at a time: an item of a mod that is gone must not take the rest with it.
        for (Tag offer : tag.getList("offers", Tag.TAG_COMPOUND)) {
            Offer.CODEC.parse(ops, offer).resultOrPartial(error -> LOGGER.error("Could not load an offer of the market: {}", error))
                    .ifPresent(market.offers::add);
        }
        return market;
    }
}
