package com.phonecraft.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** The photos that players keep for themselves, whichever phone they use. The gallery of a phone is separate from it. */
public final class PhotoLibrary extends SavedData {
    public static final int MAX_PHOTOS = 500;

    private static final String FILE = "phonecraft_library";

    /** A photo, when it was taken in milliseconds of real time, and whether it is a screenshot of the game. */
    public record Entry(UUID photo, long takenAt, boolean screenshot) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("photo").forGetter(Entry::photo),
                Codec.LONG.fieldOf("taken_at").forGetter(Entry::takenAt),
                Codec.BOOL.fieldOf("screenshot").forGetter(Entry::screenshot)
        ).apply(instance, Entry::new));
        public static final StreamCodec<ByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Entry::photo,
                ByteBufCodecs.VAR_LONG, Entry::takenAt,
                ByteBufCodecs.BOOL, Entry::screenshot,
                Entry::new);
    }

    /** Dismissed are the photos that the player removed here while a phone still has them, so they are not offered again. */
    private static final class Shelf {
        static final Codec<Shelf> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Entry.CODEC.listOf().fieldOf("photos").forGetter(shelf -> shelf.entries),
                UUIDUtil.CODEC.listOf().fieldOf("dismissed").forGetter(shelf -> List.copyOf(shelf.dismissed)),
                Codec.BOOL.fieldOf("backup").forGetter(shelf -> shelf.backup)
        ).apply(instance, Shelf::new));

        final List<Entry> entries;
        final Set<UUID> dismissed;
        boolean backup;

        Shelf(List<Entry> entries, List<UUID> dismissed, boolean backup) {
            this.entries = new ArrayList<>(entries);
            this.dismissed = new HashSet<>(dismissed);
            this.backup = backup;
        }

        boolean contains(UUID photo) {
            return entries.stream().anyMatch(entry -> entry.photo.equals(photo));
        }
    }

    private static final Codec<Map<UUID, Shelf>> SHELVES_CODEC = Codec.unboundedMap(UUIDUtil.STRING_CODEC, Shelf.CODEC);

    private final Map<UUID, Shelf> shelves = new HashMap<>();

    public static PhotoLibrary get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(PhotoLibrary::new, PhotoLibrary::load), FILE);
    }

    private Shelf shelf(UUID player) {
        return shelves.computeIfAbsent(player, key -> new Shelf(List.of(), List.of(), true));
    }

    /** The most recently taken first. */
    public List<Entry> photos(UUID player) {
        return shelf(player).entries.stream().sorted(Comparator.comparingLong(Entry::takenAt).reversed()).toList();
    }

    public boolean contains(UUID player, UUID photo) {
        return shelf(player).contains(photo);
    }

    /** Returns false when the library is full. Adding a photo that is already there does nothing. */
    public boolean add(UUID player, Entry entry) {
        Shelf shelf = shelf(player);
        if (shelf.contains(entry.photo)) {
            return true;
        }
        if (shelf.entries.size() >= MAX_PHOTOS) {
            return false;
        }
        shelf.entries.add(entry);
        shelf.dismissed.remove(entry.photo);
        setDirty();
        return true;
    }

    public void remove(UUID player, UUID photo) {
        Shelf shelf = shelf(player);
        if (shelf.entries.removeIf(entry -> entry.photo.equals(photo))) {
            shelf.dismissed.add(photo);
            setDirty();
        }
    }

    /** Those photos of a phone that the player neither has nor removed. */
    public List<UUID> missing(UUID player, Collection<UUID> photos) {
        Shelf shelf = shelf(player);
        return photos.stream().filter(photo -> !shelf.contains(photo) && !shelf.dismissed.contains(photo)).toList();
    }

    /** Whether new photos are added by themselves. */
    public boolean backsUp(UUID player) {
        return shelf(player).backup;
    }

    public void setBackup(UUID player, boolean backup) {
        shelf(player).backup = backup;
        setDirty();
    }

    public boolean isPhotoUsed(UUID photo) {
        return shelves.values().stream().anyMatch(shelf -> shelf.contains(photo));
    }

    /** Called when a photo is gone for good. */
    public void forget(UUID photo) {
        for (Shelf shelf : shelves.values()) {
            if (shelf.dismissed.remove(photo)) {
                setDirty();
            }
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("players", SHELVES_CODEC.encodeStart(NbtOps.INSTANCE, shelves).getOrThrow());
        return tag;
    }

    public static PhotoLibrary load(CompoundTag tag, HolderLookup.Provider registries) {
        PhotoLibrary library = new PhotoLibrary();
        library.shelves.putAll(SHELVES_CODEC.parse(NbtOps.INSTANCE, tag.get("players")).getOrThrow());
        return library;
    }
}
