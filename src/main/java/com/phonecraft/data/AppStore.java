package com.phonecraft.data;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.Util;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** The apps that players of this server published for everyone, and those that come with the mod. */
public final class AppStore extends SavedData {
    public static final int MAX_LISTINGS = 300;
    public static final int MAX_PER_PLAYER = 10;

    private static final String FILE = "phonecraft_app_store";
    private static final Codec<List<Listing>> LISTINGS_CODEC = Listing.CODEC.listOf();
    private static final Codec<Map<UUID, Integer>> INSTALLS_CODEC = Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.INT);

    public enum Result { PUBLISHED, UPDATED, FULL }

    private final Map<UUID, Listing> listings = new HashMap<>();
    /** How many times each listing was put on a phone that did not have it. */
    private final Map<UUID, Integer> installs = new HashMap<>();

    public static AppStore get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(AppStore::new, AppStore::load), FILE);
    }

    /** The most installed first. */
    public List<Listing> listings() {
        List<Listing> list = new ArrayList<>(listings.values());
        list.sort(Comparator.comparingInt((Listing listing) -> -installs(listing.id())).thenComparing(Listing::name));
        return list;
    }

    public Optional<Listing> listing(UUID id) {
        return Optional.ofNullable(listings.get(id));
    }

    /** A player's own app with this name. */
    public Optional<Listing> find(UUID owner, String name) {
        return listings.values().stream()
                .filter(listing -> listing.owner().equals(owner) && listing.name().equals(name)).findFirst();
    }

    /** Adds a listing, or replaces the one with the same id. The apps of the mod itself always fit. */
    public Result publish(Listing listing) {
        boolean update = listings.containsKey(listing.id());
        boolean included = listing.owner().equals(Util.NIL_UUID);
        if (!update && !included && (listings.size() >= MAX_LISTINGS || listings.values().stream()
                .filter(other -> other.owner().equals(listing.owner())).count() >= MAX_PER_PLAYER)) {
            return Result.FULL;
        }
        if (!listing.equals(listings.put(listing.id(), listing))) {
            setDirty();
        }
        return update ? Result.UPDATED : Result.PUBLISHED;
    }

    public void remove(UUID id) {
        listings.remove(id);
        installs.remove(id);
        setDirty();
    }

    public int installs(UUID id) {
        return installs.getOrDefault(id, 0);
    }

    public void countInstall(UUID id) {
        installs.merge(id, 1, Integer::sum);
        setDirty();
    }

    /** Whether this very app is in the store under the name of someone else. */
    public boolean isOfOther(String hash, UUID player) {
        return listings.values().stream().anyMatch(listing -> listing.hash().equals(hash) && !listing.owner().equals(player));
    }

    public boolean isAppUsed(String hash) {
        return listings.values().stream().anyMatch(listing -> listing.hash().equals(hash));
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("listings", LISTINGS_CODEC.encodeStart(NbtOps.INSTANCE, List.copyOf(listings.values())).getOrThrow());
        tag.put("installs", INSTALLS_CODEC.encodeStart(NbtOps.INSTANCE, installs).getOrThrow());
        return tag;
    }

    public static AppStore load(CompoundTag tag, HolderLookup.Provider registries) {
        AppStore store = new AppStore();
        LISTINGS_CODEC.parse(NbtOps.INSTANCE, tag.get("listings")).getOrThrow()
                .forEach(listing -> store.listings.put(listing.id(), listing));
        store.installs.putAll(INSTALLS_CODEC.parse(NbtOps.INSTANCE, tag.get("installs")).getOrThrow());
        return store;
    }
}
