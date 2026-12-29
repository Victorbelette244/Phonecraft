package com.phonecraft.network;

import com.phonecraft.PhoneCraft;
import com.phonecraft.client.tv.TvClient;
import com.phonecraft.data.PhoneDirectory;
import com.phonecraft.data.PhoneSettings;
import com.phonecraft.tv.ScreenBlock;
import com.phonecraft.tv.ScreenBlockEntity;
import com.phonecraft.tv.ScreenLayout;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Televisions that are on. The game of one player near a television runs its apps, as it would those of a phone. That
 * player is the host. The server passes the picture on to everyone else nearby, and their taps to the host.
 */
public final class TvService {
    /** The largest distance from which any television can be used. */
    public static final double MAX_REACH = 16 + Math.max(ScreenLayout.MAX_COLUMNS, ScreenLayout.MAX_ROWS);
    /** A player who walks away while something is still on its way to the television has this much more room. */
    public static final double REACH_MARGIN = 12;
    private static final int TICKS_BETWEEN_CHECKS = 10;
    /** How long the host may take to act on the tap of someone else. */
    private static final int TICKS_OF_A_TAP = 100;

    private static final class Running {
        final ServerLevel level;
        BlockPos pos;
        UUID host;
        Set<UUID> viewers = Set.of();
        /** The player whose photo library it shows, or null. */
        UUID libraryOwner;
        /** The player whose cameras it shows, or null. */
        UUID cameraUser;
        /** The player whose notes it shows, or null. */
        UUID notesOwner;
        /** The last player other than the host who tapped it, and the server tick at which that was. */
        UUID lastUser;
        int lastUse;

        Running(ServerLevel level, BlockPos pos) {
            this.level = level;
            this.pos = pos;
        }

        ServerPlayer hostPlayer() {
            return host == null ? null : level.getServer().getPlayerList().getPlayer(host);
        }

        /** Its bottom left block, or null if that is not loaded or no longer there. */
        ScreenBlockEntity screen() {
            return level.isLoaded(pos) && level.getBlockEntity(pos) instanceof ScreenBlockEntity screen ? screen : null;
        }

        boolean isNear(ServerPlayer player) {
            ScreenBlockEntity screen = screen();
            return player.serverLevel() == level && screen != null && screen.distance(player) <= screen.range();
        }

        double distance(Player player) {
            ScreenBlockEntity screen = screen();
            return screen == null ? Double.MAX_VALUE : screen.distance(player);
        }
    }

    private static final Map<String, Running> RUNNING = new HashMap<>();

    private TvService() {}

    // Which televisions run, and where

    /** Called every tick for each block of a television that is on. */
    public static void keepRunning(ServerLevel level, ScreenBlockEntity screen) {
        if (!screen.isOrigin() || RUNNING.containsKey(screen.number()) && RUNNING.get(screen.number()).pos.equals(screen.getBlockPos())
                && RUNNING.get(screen.number()).level == level) {
            return;
        }
        Running running = RUNNING.get(screen.number());
        if (screen.number().isEmpty() || running != null && isOn(running, screen.number())) {
            // A copy, such as one made with a structure block. It becomes a television of its own.
            ScreenBlock.change(level, screen, "", PhoneSettings.DEFAULT, false);
            return;
        }
        Running moved = new Running(level, screen.getBlockPos());
        moved.host = running == null ? null : running.host;
        RUNNING.put(screen.number(), moved);
        check(screen.number(), moved, true);
    }

    private static boolean isOn(Running running, String number) {
        ScreenBlockEntity screen = running.screen();
        return screen != null && screen.isOrigin() && screen.isOn() && screen.number().equals(number);
    }

    public static void onServerTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % TICKS_BETWEEN_CHECKS != 0) {
            return;
        }
        RUNNING.entrySet().removeIf(entry -> {
            boolean on = isOn(entry.getValue(), entry.getKey());
            if (!on) {
                sendRole(entry.getKey(), entry.getValue(), false, false);
            }
            return !on;
        });
        RUNNING.forEach((number, running) -> check(number, running, false));
    }

    /** Finds out who is near, and gives the television another host when the last one has gone. */
    private static void check(String number, Running running, boolean changed) {
        ServerPlayer host = running.hostPlayer();
        boolean hostStays = host != null && running.isNear(host);
        if (!hostStays) {
            sendRole(number, running, false, false);
            host = running.level.players().stream().filter(running::isNear)
                    .min(Comparator.comparingDouble(running::distance)).orElse(null);
            running.host = host == null ? null : host.getUUID();
            running.libraryOwner = null; // The apps start anew.
            running.cameraUser = null;
            running.notesOwner = null;
        }
        ServerPlayer owner = running.libraryOwner == null ? null : running.level.getServer().getPlayerList().getPlayer(running.libraryOwner);
        if (running.libraryOwner != null && (owner == null || !running.isNear(owner))) {
            running.libraryOwner = null; // Nobody else should go on looking through it.
            LibraryService.send(host, number);
        }
        ServerPlayer cameraUser = running.cameraUser == null ? null : running.level.getServer().getPlayerList().getPlayer(running.cameraUser);
        if (running.cameraUser != null && (cameraUser == null || !running.isNear(cameraUser))) {
            running.cameraUser = null;
            CameraService.send(host, number);
        }
        ServerPlayer notesOwner = running.notesOwner == null ? null : running.level.getServer().getPlayerList().getPlayer(running.notesOwner);
        if (running.notesOwner != null && (notesOwner == null || !running.isNear(notesOwner))) {
            running.notesOwner = null;
            NotesService.send(host, number);
        }
        Set<UUID> viewers = new HashSet<>();
        for (ServerPlayer player : running.level.players()) {
            if (player != host && running.isNear(player)) {
                viewers.add(player.getUUID());
            }
        }
        boolean someoneNew = !running.viewers.containsAll(viewers);
        boolean fewer = viewers.isEmpty() != running.viewers.isEmpty();
        running.viewers = viewers;
        if (!hostStays || someoneNew || fewer || changed) {
            sendRole(number, running, true, someoneNew);
        }
    }

    /** Tells the host to run a television, or to stop. Someone new needs the whole picture and not only what changes. */
    private static void sendRole(String number, Running running, boolean run, boolean refresh) {
        ServerPlayer host = running.hostPlayer();
        if (host != null) {
            ScreenBlockEntity screen = running.screen();
            PhoneService.send(host, new Packets.TvRole(number, running.pos, screen != null && screen.hasDesktop(), run, !running.viewers.isEmpty(), refresh));
        }
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        RUNNING.clear();
    }

    /** The host is as good as someone who holds the television in their hand. */
    static boolean isHost(ServerPlayer player, String number) {
        Running running = RUNNING.get(number);
        return running != null && player.getUUID().equals(running.host);
    }

    /** The player who runs a television, or null if nobody does or the number is not that of one. */
    static ServerPlayer hostOf(String number) {
        return RUNNING.containsKey(number) ? RUNNING.get(number).hostPlayer() : null;
    }

    /** Whether the player is close enough to a television that is on to see it. */
    static boolean isNear(ServerPlayer player, String number) {
        Running running = RUNNING.get(number);
        return running != null && running.isNear(player);
    }

    /** Where the bottom left block of a television is, or null if it is not on. */
    static BlockPos pos(String number) {
        Running running = RUNNING.get(number);
        return running != null && isOn(running, number) ? running.pos : null;
    }

    /** How well each player around a television hears it, from 0 to 1. */
    static Map<UUID, Float> listeners(String number) {
        Running running = RUNNING.get(number);
        ScreenBlockEntity screen = running == null ? null : running.screen();
        Map<UUID, Float> listeners = new HashMap<>();
        if (screen != null) {
            for (ServerPlayer player : running.level.players()) {
                if (running.isNear(player)) {
                    listeners.put(player.getUUID(), (float) Math.clamp(1 - screen.distance(player) / screen.range(), 0, 1));
                }
            }
        }
        return listeners;
    }

    /** Lets everyone but the host, whose game already plays it, hear a voice message. */
    static void passVoice(ServerPlayer player, Packets.PassVoice packet) {
        listeners(packet.number()).forEach((listener, volume) -> {
            ServerPlayer other = player.server.getPlayerList().getPlayer(listener);
            if (other != null && other != player && isHost(player, packet.number())) {
                PhoneService.send(other, new Packets.Hear(packet.voice(), volume, packet.frame()));
            }
        });
    }

    static UUID libraryOwner(String number) {
        return RUNNING.containsKey(number) ? RUNNING.get(number).libraryOwner : null;
    }

    /** Does nothing for a number that is not a television. */
    static void setLibraryOwner(String number, UUID owner) {
        if (RUNNING.containsKey(number)) {
            RUNNING.get(number).libraryOwner = owner;
        }
    }

    /** The player whose cameras a television shows, or null. */
    static UUID cameraUser(String number) {
        return RUNNING.containsKey(number) ? RUNNING.get(number).cameraUser : null;
    }

    /** Does nothing for a number that is not a television. */
    static void setCameraUser(String number, UUID user) {
        if (RUNNING.containsKey(number)) {
            RUNNING.get(number).cameraUser = user;
        }
    }

    /** The player whose notes a television shows, or null. */
    static UUID notesOwner(String number) {
        return RUNNING.containsKey(number) ? RUNNING.get(number).notesOwner : null;
    }

    /** Does nothing for a number that is not a television. */
    static void setNotesOwner(String number, UUID owner) {
        if (RUNNING.containsKey(number)) {
            RUNNING.get(number).notesOwner = owner;
        }
    }

    /** The player other than the host who clicked or pressed a key on a television just now, or null. */
    static UUID lastUser(String number) {
        Running running = RUNNING.get(number);
        return running != null && running.lastUser != null
                && running.level.getServer().getTickCount() - running.lastUse <= TICKS_OF_A_TAP ? running.lastUser : null;
    }

    /** The hosts of the televisions that show a player's photo library, by the number of the television. */
    static Map<String, UUID> hostsShowing(UUID owner) {
        return hosts(running -> owner.equals(running.libraryOwner));
    }

    /** The same for the televisions that show the notes of a player. */
    static Map<String, UUID> hostsShowingNotes(UUID owner) {
        return hosts(running -> owner.equals(running.notesOwner));
    }

    private static Map<String, UUID> hosts(Predicate<Running> shows) {
        Map<String, UUID> hosts = new HashMap<>();
        RUNNING.forEach((number, running) -> {
            if (running.host != null && shows.test(running)) {
                hosts.put(number, running.host);
            }
        });
        return hosts;
    }

    static void saveSettings(ServerPlayer player, Packets.SaveSettings packet) {
        Running running = RUNNING.get(packet.number());
        if (isHost(player, packet.number()) && running.level.getBlockEntity(running.pos) instanceof ScreenBlockEntity screen) {
            ScreenBlock.change(running.level, screen, packet.number(), PhoneService.checked(player, packet), true);
        }
    }

    // What players do

    static void power(ServerPlayer player, Packets.TvPower packet) {
        ServerLevel level = player.serverLevel();
        if (!level.isLoaded(packet.pos()) || !(level.getBlockEntity(packet.pos()) instanceof ScreenBlockEntity screen) || screen.isOn() == packet.on()) {
            return;
        }
        if (!isHost(player, screen.number()) && screen.distance(player) > screen.reach()) {
            return;
        }
        String number = screen.number().isEmpty() ? PhoneDirectory.get(player.server).issueNumber() : screen.number();
        ScreenBlock.change(level, screen, number, screen.settings(), packet.on());
        if (packet.on() && !(RUNNING.containsKey(number) && isOn(RUNNING.get(number), number))) {
            Running running = new Running(level, screen.origin());
            running.host = player.getUUID();
            RUNNING.put(number, running);
            check(number, running, true);
        }
    }

    static void input(ServerPlayer player, Packets.TvInput packet) {
        Running running = RUNNING.get(packet.number());
        if (isHost(player, packet.number())) {
            // A game that should run it asks for its picture: it has just changed worlds and lost track.
            sendRole(packet.number(), running, true, true);
        } else if (running != null && running.hostPlayer() != null && running.isNear(player)
                && (packet.event().kind() == Packets.TvEvent.Kind.SEND_ALL || running.distance(player) <= running.screen().reach() + REACH_MARGIN)) {
            if (packet.event().kind() == Packets.TvEvent.Kind.PRESS || packet.event().kind() == Packets.TvEvent.Kind.KEY_DOWN) {
                running.lastUser = player.getUUID();
                running.lastUse = player.server.getTickCount();
            }
            PhoneService.send(running.hostPlayer(), packet);
        }
    }

    static void frame(ServerPlayer player, Packets.TvFrame packet) {
        if (isHost(player, packet.number())) {
            Running running = RUNNING.get(packet.number());
            for (UUID viewer : running.viewers) {
                ServerPlayer other = running.level.getServer().getPlayerList().getPlayer(viewer);
                if (other != null) {
                    PhoneService.send(other, packet);
                }
            }
        }
    }

    /** Lets everyone but the host, whose game already did, hear a sound from the television. */
    static void sound(ServerPlayer player, Packets.TvSound packet) {
        Running running = RUNNING.get(packet.number());
        ScreenBlockEntity screen = isHost(player, packet.number()) ? running.screen() : null;
        if (screen != null) {
            Vec3 middle = screen.middle();
            BuiltInRegistries.SOUND_EVENT.getOptional(packet.sound()).ifPresent(sound -> running.level.playSound(player, middle.x, middle.y, middle.z,
                    sound, SoundSource.RECORDS, Math.clamp(packet.volume(), 0, 1) * screen.loudness(), Math.clamp(packet.pitch(), 0.5F, 2)));
        }
    }

    /** Sneaking shows the television up close, whatever is in the hand, unless that is another screen to place. */
    public static void onUse(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getEntity().isSecondaryUseActive() || event.getHand() != InteractionHand.MAIN_HAND
                || !(event.getLevel().getBlockEntity(event.getPos()) instanceof ScreenBlockEntity screen) || screen.isLaptop()
                || event.getFace() != screen.getBlockState().getValue(ScreenBlock.FACING)
                || event.getItemStack().is(PhoneCraft.SCREEN_ITEM.get())) {
            return;
        }
        event.setUseBlock(TriState.FALSE);
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        if (event.getLevel().isClientSide) {
            TvClient.showUpClose(screen); // only ever reached, and so only ever loaded, on a client
        }
    }
}
