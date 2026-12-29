package com.phonecraft.network;

import com.mojang.logging.LogUtils;
import com.phonecraft.PhoneCraft;
import com.phonecraft.data.AppFiles;
import com.phonecraft.data.AppInfo;
import com.phonecraft.data.AppStore;
import com.phonecraft.data.Listing;
import com.phonecraft.data.PhoneStorage;
import com.phonecraft.lua.AppManifest;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.Util;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringUtil;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import org.slf4j.Logger;

/** The app store on the server: players publish apps from their phone, and others install them. */
public final class StoreService {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int OPERATOR = 2;
    private static final Map<String, String> INCLUDED = Map.ofEntries(
            Map.entry("minesweeper.lua", "Clear the field without waking the creepers. Space or the flag button marks one."),
            Map.entry("treasure.lua", "A treasure is buried somewhere in your real world. Walk around, listen to the radar and dig it up."),
            Map.entry("redstone.lua", "Turn the wires until every lamp is lit. It grows as you get better."),
            Map.entry("stare.lua", "Sneak up on an Enderman and steal its pearl. Do not move while it looks at you."),
            Map.entry("digger.lua", "Dig for ores and get home before the lava gets you. Better tools go deeper."),
            Map.entry("slime.lua", "Your own pet slime. Feed it, play with it and watch it grow, also while you are away."),
            Map.entry("beats.lua", "Make music with note blocks, one tap at a time."),
            Map.entry("maps.lua", "Your world as a model on a table. Add pins, and get the shortest way to any place without a wall to climb."),
            Map.entry("bank.lua", "Keep your diamonds safe, even when you die, and send them to anyone on the server."),
            Map.entry("cameras.lua", "Link security cameras by their ID to watch and turn them from anywhere, share them, change how they look, and get a photo when someone walks by."),
            Map.entry("market.lua", "Buy and sell items with everyone on the server. Pay with the diamonds in your bank, also while the seller is away."),
            Map.entry("versus.lua", "Chess, draughts and Gem Drop against another phone. Play at once, or a move now and then."),
            Map.entry("skylots.lua", "Dig, build and glide on islands in the sky, in 3D. Bring starite to the star lamp before the glooms get you."),
            Map.entry("voltbay.lua", "An open city by the sea, in 3D. Drive any car, take jobs, race, and shake off the patrol."),
            Map.entry("snake.lua", "The classic. Eat, grow, and do not bite yourself."),
            Map.entry("calculator.lua", "A calculator. You can also type on your keyboard."),
            Map.entry("waypoints.lua", "Saves places, and shows how far away they are and in which direction."));

    /** The one app that may use a player's bank account. */
    public static final String BANK_SOURCE = source("bank.lua");
    /** The app that stands for the Cameras app, which the mod opens in its place. */
    public static final String CAMERAS_HASH = AppFiles.hash(source("cameras.lua"));

    /** The games in 3D, which the mod opens in place of these apps in the same way. */
    public static final String SKYLOTS_HASH = AppFiles.hash(source("skylots.lua"));
    public static final String VOLT_BAY_HASH = AppFiles.hash(source("voltbay.lua"));

    /** The app that stands for Minemazon in the same way. */
    public static final String MARKET_HASH = AppFiles.hash(source("market.lua"));

    /** The app that stands for Versus in the same way. */
    public static final String VERSUS_HASH = AppFiles.hash(source("versus.lua"));

    /** Its icon is the slime of the game. */
    public static final String SLIME_HASH = AppFiles.hash(source("slime.lua"));

    private StoreService() {}

    /** Whether the mod opens an app of its own in place of this one, which can then not be changed or exported. */
    public static boolean isPartOfMod(String hash) {
        return hash.equals(CAMERAS_HASH) || hash.equals(SKYLOTS_HASH) || hash.equals(VOLT_BAY_HASH) || hash.equals(MARKET_HASH) || hash.equals(VERSUS_HASH);
    }

    private static String source(String file) {
        try (InputStream in = StoreService.class.getResourceAsStream("/assets/phonecraft/lua/" + file)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Puts the apps that come with the mod in the store, or updates them there and on phones after the mod
     * was updated. */
    public static void addIncludedApps(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        AppStore store = AppStore.get(server);
        Set<UUID> included = new HashSet<>();
        INCLUDED.forEach((file, description) -> {
            try {
                String source = source(file);
                UUID id = UUID.nameUUIDFromBytes((PhoneCraft.MOD_ID + ":" + file).getBytes(StandardCharsets.UTF_8));
                included.add(id);
                AppManifest manifest = AppManifest.parse(source, file);
                String old = store.listing(id).map(Listing::hash).orElse("");
                AppFiles.write(server, source);
                Listing listing = new Listing(id, Util.NIL_UUID, manifest.author(), manifest.name(), description, AppFiles.hash(source));
                store.publish(listing);
                PhoneStorage.get(server).updateApps(id, listing.app());
                AppService.deleteIfUnused(server, old);
            } catch (UncheckedIOException e) {
                LOGGER.error("Could not add {} to the app store", file, e);
                included.addAll(store.listings().stream().map(Listing::id).toList()); // Do not take it for a retired app.
            }
        });
        for (Listing listing : store.listings()) {
            if (listing.owner().equals(Util.NIL_UUID) && !included.contains(listing.id())) {
                store.remove(listing.id()); // An older version of the mod had it.
                AppService.deleteIfUnused(server, listing.hash());
            }
        }
    }

    static void openStore(ServerPlayer player, Packets.OpenStore packet) {
        sendStore(player);
    }

    private static void sendStore(ServerPlayer player) {
        AppStore store = AppStore.get(player.server);
        List<Listing> listings = store.listings();
        PhoneService.send(player, new Packets.StoreContents(listings,
                listings.stream().collect(Collectors.toMap(Listing::id, listing -> store.installs(listing.id())))));
    }

    static void installListing(ServerPlayer player, Packets.InstallListing packet) {
        AppStore store = AppStore.get(player.server);
        PhoneStorage storage = PhoneStorage.get(player.server);
        Listing listing = store.listing(packet.listing()).orElse(null);
        if (listing == null) {
            sendStore(player); // It was removed while this player was looking at it.
            return;
        }
        Optional<AppInfo> installed = storage.app(packet.number(), listing.name());
        if (installed.isPresent() && !installed.get().listing().equals(Optional.of(listing.id()))) {
            PhoneService.notice(player, "phonecraft.notice.name_taken");
            return;
        }
        if (!storage.installApp(packet.number(), listing.app())) {
            PhoneService.notice(player, "phonecraft.notice.phone_full");
            return;
        }
        installed.ifPresentOrElse(old -> AppService.deleteIfUnused(player.server, old.hash()),
                () -> store.countInstall(listing.id()));
        PhoneService.notice(player, installed.isPresent() ? "phonecraft.notice.app_updated" : "phonecraft.notice.app_installed");
        PhoneService.sendContents(player, packet.number());
        sendStore(player);
    }

    static void publish(ServerPlayer player, Packets.Publish packet) {
        AppStore store = AppStore.get(player.server);
        PhoneStorage storage = PhoneStorage.get(player.server);
        AppInfo app = storage.app(packet.number(), packet.name()).orElse(null);
        String description = StringUtil.filterText(packet.description()).strip();
        if (app == null || description.isEmpty()) {
            return;
        }
        Optional<Listing> source = app.listing().flatMap(store::listing);
        // An app that was exported and imported again no longer tells where it came from.
        if (source.isPresent() && !source.get().owner().equals(player.getUUID()) || store.isOfOther(app.hash(), player.getUUID())) {
            PhoneService.notice(player, "phonecraft.notice.not_your_app");
            return;
        }
        Optional<Listing> before = store.find(player.getUUID(), app.name());
        Listing listing = new Listing(before.map(Listing::id).orElseGet(UUID::randomUUID), player.getUUID(),
                player.getGameProfile().getName(), app.name(), description, app.hash());
        AppStore.Result result = store.publish(listing);
        if (result != AppStore.Result.FULL) {
            storage.installApp(packet.number(), new AppInfo(app.name(), app.author(), app.hash(), Optional.of(listing.id())));
            before.ifPresent(old -> AppService.deleteIfUnused(player.server, old.hash()));
        }
        PhoneService.notice(player, switch (result) {
            case PUBLISHED -> "phonecraft.notice.published";
            case UPDATED -> "phonecraft.notice.publish_updated";
            case FULL -> "phonecraft.notice.store_full";
        });
        PhoneService.sendContents(player, packet.number());
        sendStore(player);
    }

    /** Takes an app out of the store. Phones that have it keep it. */
    static void unpublish(ServerPlayer player, Packets.Unpublish packet) {
        AppStore store = AppStore.get(player.server);
        store.listing(packet.listing()).filter(listing -> canRemove(player.getUUID(), player.hasPermissions(OPERATOR), listing))
                .ifPresent(listing -> {
                    store.remove(listing.id());
                    AppService.deleteIfUnused(player.server, listing.hash());
                });
        sendStore(player);
    }

    /** Players remove their own apps, and operators any. Those that come with the mod would return at the next start. */
    public static boolean canRemove(UUID player, boolean operator, Listing listing) {
        return !listing.owner().equals(Util.NIL_UUID) && (operator || listing.owner().equals(player));
    }
}
