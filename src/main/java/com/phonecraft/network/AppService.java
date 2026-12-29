package com.phonecraft.network;

import com.phonecraft.data.AppFiles;
import com.phonecraft.data.AppInfo;
import com.phonecraft.data.AppStore;
import com.phonecraft.data.PhoneStorage;
import com.phonecraft.lua.AppManifest;
import com.phonecraft.lua.LuaApp;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Lua apps on the server. It stores and hands out their text, and never runs them for a player. */
final class AppService {
    /** What a game of the mod may store. A world takes more than what a Lua app has to remember, but it has to fit in one packet. */
    static final int MAX_GAME_SAVE = 30_000;
    private AppService() {}

    static void installApp(ServerPlayer player, Packets.InstallApp packet) {
        AppFiles.unpack(packet.source()).ifPresentOrElse(source -> {
            PhoneService.notice(player, install(player.server, packet.number(), source, packet.fileName()));
            PhoneService.sendContents(player, packet.number());
        }, () -> PhoneService.notice(player, "phonecraft.notice.app_too_big"));
    }

    /** Puts an app on a phone and returns the translation key of the result. */
    static String install(MinecraftServer server, String number, String source, String fallbackName) {
        if (source.getBytes(StandardCharsets.UTF_8).length > AppManifest.MAX_SOURCE) {
            return "phonecraft.notice.app_too_big";
        }
        PhoneStorage storage = PhoneStorage.get(server);
        AppManifest manifest = AppManifest.parse(source, fallbackName);
        String replaced = storage.app(number, manifest.name()).map(AppInfo::hash).orElse("");
        AppInfo app = new AppInfo(manifest.name(), manifest.author(), AppFiles.hash(source), Optional.empty());
        if (!AppFiles.write(server, source)) {
            return "phonecraft.notice.app_failed";
        }
        boolean installed = storage.installApp(number, app);
        deleteIfUnused(server, installed ? replaced : app.hash());
        return !installed ? "phonecraft.notice.phone_full"
                : replaced.isEmpty() ? "phonecraft.notice.app_installed" : "phonecraft.notice.app_updated";
    }

    static void removeApp(ServerPlayer player, Packets.RemoveApp packet) {
        PhoneStorage storage = PhoneStorage.get(player.server);
        String hash = storage.app(packet.number(), packet.name()).map(AppInfo::hash).orElse("");
        storage.removeApp(packet.number(), packet.name());
        deleteIfUnused(player.server, hash);
        PhoneService.sendContents(player, packet.number());
    }

    static void deleteIfUnused(MinecraftServer server, String hash) {
        if (!hash.isEmpty() && !PhoneStorage.get(server).isAppUsed(hash) && !AppStore.get(server).isAppUsed(hash)) {
            AppFiles.delete(server, hash);
        }
    }

    static void loadApp(ServerPlayer player, Packets.LoadApp packet) {
        // Checking that the phone or the store has it also keeps the hash from naming any other file.
        if (AppStore.get(player.server).isAppUsed(packet.hash()) || PhoneStorage.get(player.server).apps(packet.number())
                .stream().anyMatch(app -> app.hash().equals(packet.hash()))) {
            AppFiles.read(player.server, packet.hash())
                    .ifPresent(source -> PhoneService.send(player, new Packets.AppSource(packet.hash(), source)));
        }
    }

    static void loadSave(ServerPlayer player, Packets.LoadSave packet) {
        PhoneService.send(player, new Packets.AppSave(packet.number(), packet.name(),
                PhoneStorage.get(player.server).appSave(packet.number(), packet.name())));
    }

    static void storeSave(ServerPlayer player, Packets.StoreSave packet) {
        boolean isGame = PhoneStorage.get(player.server).app(packet.number(), packet.name()).filter(app -> StoreService.isPartOfMod(app.hash())).isPresent();
        if (LuaApp.isSaveAllowed(packet.values(), isGame ? MAX_GAME_SAVE : LuaApp.MAX_SAVED_LENGTH)) {
            PhoneStorage.get(player.server).setAppSave(packet.number(), packet.name(), packet.values());
        }
    }
}
