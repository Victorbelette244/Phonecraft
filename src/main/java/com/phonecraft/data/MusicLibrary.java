package com.phonecraft.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.phonecraft.music.Track;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** The songs that players added, whichever phone they use. The files are in {@link MusicFiles}. */
public final class MusicLibrary extends SavedData {
    public static final int MAX_SONGS = 200;

    private static final String FILE = "phonecraft_music";

    /** A song, and the size of its file in bytes. */
    public record Song(Track track, int size) {
        static final Codec<Song> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Track.CODEC.fieldOf("track").forGetter(Song::track),
                Codec.INT.fieldOf("size").forGetter(Song::size)
        ).apply(instance, Song::new));
    }

    private static final Codec<Map<UUID, List<Song>>> CODEC = Codec.unboundedMap(UUIDUtil.STRING_CODEC, Song.CODEC.listOf());

    private final Map<UUID, List<Song>> songs = new HashMap<>();

    public static MusicLibrary get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(MusicLibrary::new, MusicLibrary::load), FILE);
    }

    /** The last added first. */
    public List<Track> tracks(UUID player) {
        return songs.getOrDefault(player, List.of()).stream().map(Song::track).toList().reversed();
    }

    /** How many bytes the songs of a player take. */
    public long size(UUID player) {
        return songs.getOrDefault(player, List.of()).stream().mapToLong(Song::size).sum();
    }

    public boolean contains(UUID player, String id) {
        return songs.getOrDefault(player, List.of()).stream().anyMatch(song -> song.track.id().equals(id));
    }

    /** Whoever has a song, it is the same file. Returns null if nobody does. */
    public Track find(String id) {
        return songs.values().stream().flatMap(List::stream).map(Song::track).filter(track -> track.id().equals(id)).findFirst().orElse(null);
    }

    /** Returns false when there is no room. Adding a song again only moves it to the front. */
    public boolean add(UUID player, Song song) {
        boolean known = contains(player, song.track.id());
        List<Song> own = songs.computeIfAbsent(player, key -> new ArrayList<>());
        if (!known && own.size() >= MAX_SONGS) {
            return false;
        }
        own.removeIf(other -> other.track.id().equals(song.track.id()));
        own.add(song);
        setDirty();
        return true;
    }

    public void remove(UUID player, String id) {
        if (songs.containsKey(player) && songs.get(player).removeIf(song -> song.track.id().equals(id))) {
            setDirty();
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("songs", CODEC.encodeStart(NbtOps.INSTANCE, songs).getOrThrow());
        return tag;
    }

    public static MusicLibrary load(CompoundTag tag, HolderLookup.Provider registries) {
        MusicLibrary library = new MusicLibrary();
        CODEC.parse(NbtOps.INSTANCE, tag.get("songs")).getOrThrow()
                .forEach((player, songs) -> library.songs.put(player, new ArrayList<>(songs)));
        return library;
    }
}
