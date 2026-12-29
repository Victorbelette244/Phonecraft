package com.phonecraft.network;

import com.phonecraft.PhoneConfig;
import com.phonecraft.PhoneItem;
import com.phonecraft.data.MusicFiles;
import com.phonecraft.data.MusicLibrary;
import com.phonecraft.music.Playback;
import com.phonecraft.music.Track;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringUtil;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Music on the server. Phones play by themselves, for their player only. What a television plays is kept here, so that everyone
 * near it hears the same moment and it goes on when players come and go. Each game plays the sound by itself.
 */
public final class MusicService {
    private static final int MEGABYTE = 1 << 20;
    /** How many parts of a file can be on their way at once. */
    private static final int PARTS_AT_ONCE = 8;
    private static final int TICKS_BETWEEN_CHECKS = 10;
    /** Time does not go on for longer than this at once, as when a single player game was paused. */
    private static final int MAX_STEP = 2000;
    /** Before a song that players may first have to load. */
    private static final int HEAD_START = 1500;
    private static final int TV_VOLUME = 7;

    /** The music of a television. */
    private static final class Station {
        Playback playback = Playback.NONE.withVolume(TV_VOLUME);
        /** The players who were told what plays. */
        Set<UUID> listeners = Set.of();
        /** The player whose songs it shows, or null. */
        UUID owner;
    }

    /** A file that is coming in. */
    private static final class Upload {
        final Track track;
        final byte[] file;
        int parts;

        Upload(Track track, int size) {
            this.track = track;
            file = new byte[size];
        }
    }

    private static final Map<String, Station> STATIONS = new HashMap<>();
    private static final Map<UUID, Upload> UPLOADS = new HashMap<>();
    private static long lastTick;

    private MusicService() {}

    // The library

    /** The player whose songs a device shows, or null if it shows none. */
    private static UUID owner(ServerPlayer player, String number) {
        if (!PhoneService.heldPhone(player, number).isEmpty()) {
            return player.getUUID();
        }
        return STATIONS.containsKey(number) ? STATIONS.get(number).owner : null;
    }

    private static UUID user(ServerPlayer player, String number, boolean byOther) {
        return byOther && PhoneService.heldPhone(player, number).isEmpty() ? TvService.lastUser(number) : player.getUUID();
    }

    static void open(ServerPlayer player, MusicPackets.OpenMusic packet) {
        if (PhoneService.heldPhone(player, packet.number()).isEmpty()) {
            station(packet.number()).owner = user(player, packet.number(), packet.byOther());
        }
        sendSongs(player, packet.number());
    }

    static void remove(ServerPlayer player, MusicPackets.RemoveSong packet) {
        UUID user = user(player, packet.number(), packet.byOther());
        if (user == null || !user.equals(owner(player, packet.number()))) {
            PhoneService.notice(player, "phonecraft.notice.not_your_music");
            return;
        }
        MusicLibrary library = MusicLibrary.get(player.server);
        if (library.contains(user, packet.id())) {
            library.remove(user, packet.id());
            if (library.find(packet.id()) == null) {
                MusicFiles.delete(player.server, packet.id());
            }
        }
        refresh(player.server, user);
    }

    private static void sendSongs(ServerPlayer player, String number) {
        UUID id = owner(player, number);
        ServerPlayer owner = id == null ? null : player.server.getPlayerList().getPlayer(id);
        int max = PhoneConfig.MUSIC_MAX_SONG.get();
        PhoneService.send(player, owner == null ? new MusicPackets.Songs(number, "", false, max, List.of())
                : new MusicPackets.Songs(number, owner.getGameProfile().getName(), owner == player, max, MusicLibrary.get(player.server).tracks(id)));
    }

    /** Shows a library that changed on every device that has it open. */
    private static void refresh(MinecraftServer server, UUID owner) {
        ServerPlayer player = server.getPlayerList().getPlayer(owner);
        if (player == null) {
            return;
        }
        for (InteractionHand hand : InteractionHand.values()) {
            PhoneItem.number(player.getItemInHand(hand)).ifPresent(number -> sendSongs(player, number));
        }
        STATIONS.forEach((number, station) -> {
            ServerPlayer host = TvService.hostOf(number);
            if (owner.equals(station.owner) && host != null) {
                sendSongs(host, number);
            }
        });
    }

    // Files

    static void add(ServerPlayer player, MusicPackets.AddSong packet) {
        UPLOADS.remove(player.getUUID());
        Track sent = packet.track();
        MusicLibrary library = MusicLibrary.get(player.server);
        if (!Track.isHash(sent.id()) || packet.size() < 1 || sent.millis() < Track.MIN_MILLIS || sent.millis() > Track.MAX_MILLIS) {
            finish(player, sent.id(), "phonecraft.music.problem.broken");
        } else if (packet.size() > (long) PhoneConfig.MUSIC_MAX_SONG.get() * MEGABYTE) {
            finish(player, sent.id(), "phonecraft.music.problem.too_big");
        } else if (!library.contains(player.getUUID(), sent.id())
                && (library.tracks(player.getUUID()).size() >= MusicLibrary.MAX_SONGS
                || library.size(player.getUUID()) + packet.size() > (long) PhoneConfig.MUSIC_MAX_LIBRARY.get() * MEGABYTE)) {
            finish(player, sent.id(), "phonecraft.music.problem.full");
        } else {
            Track track = new Track(sent.id(), StringUtil.filterText(sent.title()), StringUtil.filterText(sent.artist()), sent.millis());
            // Whoever knows the hash of a file has it, so there is no need to send it twice.
            if (library.find(track.id()) != null && MusicFiles.size(player.server, track.id()) == packet.size()) {
                keep(player, library.find(track.id()), packet.size());
                return;
            }
            UPLOADS.put(player.getUUID(), new Upload(track, packet.size()));
            PhoneService.send(player, new MusicPackets.WantSong(track.id(), PARTS_AT_ONCE, ""));
        }
    }

    private static void finish(ServerPlayer player, String id, String problem) {
        PhoneService.send(player, new MusicPackets.WantSong(id, 0, problem));
    }

    private static void keep(ServerPlayer player, Track track, int size) {
        boolean added = MusicLibrary.get(player.server).add(player.getUUID(), new MusicLibrary.Song(track, size));
        refresh(player.server, player.getUUID());
        finish(player, track.id(), added ? "" : "phonecraft.music.problem.full");
    }

    /** Parts come in order. Anything else is not from this mod. */
    static void receive(ServerPlayer player, MusicPackets.SongPart packet) {
        Upload upload = UPLOADS.get(player.getUUID());
        if (upload == null || !upload.track.id().equals(packet.id())) {
            return;
        }
        int start = upload.parts * MusicFiles.PART;
        if (packet.part() != upload.parts || packet.data().length != Math.min(MusicFiles.PART, upload.file.length - start)) {
            UPLOADS.remove(player.getUUID());
            finish(player, packet.id(), "phonecraft.music.problem.broken");
            return;
        }
        System.arraycopy(packet.data(), 0, upload.file, start, packet.data().length);
        if (++upload.parts < MusicFiles.parts(upload.file.length)) {
            PhoneService.send(player, new MusicPackets.WantSong(packet.id(), upload.parts + PARTS_AT_ONCE, ""));
            return;
        }
        UPLOADS.remove(player.getUUID());
        MinecraftServer server = player.server;
        CompletableFuture.supplyAsync(() -> MusicFiles.hash(upload.file).equals(packet.id())
                && MusicFiles.write(MusicFiles.file(server, packet.id()), upload.file), Util.ioPool()).thenAcceptAsync(written -> {
                    if (written) {
                        keep(player, upload.track, upload.file.length);
                    } else {
                        finish(player, packet.id(), "phonecraft.music.problem.broken");
                    }
                }, server);
    }

    /** Whoever asks for a file has its hash, from their own library or because it plays near them. */
    static void load(ServerPlayer player, MusicPackets.LoadSong packet) {
        if (Track.isHash(packet.id())) {
            int size = MusicFiles.size(player.server, packet.id());
            PhoneService.send(player, new MusicPackets.SongPart(packet.id(), packet.part(), size, MusicFiles.read(player.server, packet.id(), packet.part())));
        }
    }

    // Televisions

    private static Station station(String number) {
        return STATIONS.computeIfAbsent(number, key -> new Station());
    }

    static void use(ServerPlayer player, MusicPackets.UseMusic packet) {
        if (!TvService.isHost(player, packet.number())) {
            return;
        }
        Station station = station(packet.number());
        switch (packet.action()) {
            case STOP -> station.playback = station.playback.play(List.of(), 0);
            case PLAY -> {
                List<Track> queue = packet.queue().stream().map(id -> track(player.server, id)).filter(Objects::nonNull).toList();
                String first = packet.value() >= 0 && packet.value() < packet.queue().size() ? packet.queue().get(packet.value()) : "";
                int index = Math.max(0, queue.stream().map(Track::id).toList().indexOf(first));
                station.playback = withHeadStart(station.playback.play(queue, index));
            }
            case NEXT, PREVIOUS -> station.playback = withHeadStart(station.playback.apply(packet.action(), packet.value()));
            default -> station.playback = station.playback.apply(packet.action(), packet.value());
        }
        tell(player.server, packet.number(), station, station.listeners);
    }

    private static Playback withHeadStart(Playback playback) {
        return playback.track() == null || playback.track().isDisc() ? playback : playback.at(-HEAD_START);
    }

    /** What the server knows about a track, whatever a player says, or null if it does not exist. */
    static Track track(MinecraftServer server, String id) {
        if (!Track.isDisc(id)) {
            return MusicLibrary.get(server).find(id);
        }
        ResourceLocation key = ResourceLocation.tryParse(id);
        // The name of a disc is up to the language of each player.
        return key == null ? null : server.registryAccess().registryOrThrow(Registries.JUKEBOX_SONG).getOptional(key)
                .map(song -> new Track(id, "", "", Math.clamp((long) (song.lengthInSeconds() * 1000), Track.MIN_MILLIS, Track.MAX_MILLIS))).orElse(null);
    }

    private static void tell(MinecraftServer server, String number, Station station, Set<UUID> players) {
        BlockPos pos = TvService.pos(number);
        for (UUID id : players) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) {
                PhoneService.send(player, new MusicPackets.TvMusic(number, pos == null ? BlockPos.ZERO : pos, pos == null ? Playback.NONE : station.playback));
            }
        }
    }

    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        long now = Util.getMillis();
        int millis = (int) Math.min(now - lastTick, MAX_STEP);
        lastTick = now;
        boolean check = server.getTickCount() % TICKS_BETWEEN_CHECKS == 0;
        STATIONS.entrySet().removeIf(entry -> {
            String number = entry.getKey();
            Station station = entry.getValue();
            if (TvService.pos(number) == null) {
                tell(server, number, station, station.listeners); // It was switched off or taken down.
                return true;
            }
            Playback before = station.playback;
            station.playback = before.advance(millis);
            if (station.playback.playing() != before.playing() || station.playback.index() != before.index()
                    || station.playback.position() < before.position()) {
                tell(server, number, station, station.listeners);
            }
            if (check) {
                checkPlayers(server, number, station);
            }
            return false;
        });
    }

    private static void checkPlayers(MinecraftServer server, String number, Station station) {
        Set<UUID> near = TvService.listeners(number).keySet();
        Set<UUID> arrived = new HashSet<>(near);
        arrived.removeAll(station.listeners);
        Set<UUID> gone = new HashSet<>(station.listeners);
        gone.removeAll(near);
        station.listeners = Set.copyOf(near);
        tell(server, number, station, arrived);
        for (UUID id : gone) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) {
                PhoneService.send(player, new MusicPackets.TvMusic(number, BlockPos.ZERO, Playback.NONE));
            }
        }
        if (station.owner != null && !near.contains(station.owner)) {
            station.owner = null; // Nobody else should go on looking through it.
            ServerPlayer host = TvService.hostOf(number);
            if (host != null) {
                sendSongs(host, number);
            }
        }
    }

    public static void onLeave(PlayerEvent.PlayerLoggedOutEvent event) {
        UPLOADS.remove(event.getEntity().getUUID());
        // Whoever comes back has to be told anew.
        STATIONS.values().forEach(station -> {
            Set<UUID> others = new HashSet<>(station.listeners);
            others.remove(event.getEntity().getUUID());
            station.listeners = Set.copyOf(others);
        });
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        STATIONS.clear();
        UPLOADS.clear();
    }
}
