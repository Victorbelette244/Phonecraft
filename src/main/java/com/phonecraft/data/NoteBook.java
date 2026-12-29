package com.phonecraft.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.StringUtil;
import net.minecraft.world.level.saveddata.SavedData;

/** The notes that players write for themselves, whichever phone they use. */
public final class NoteBook extends SavedData {
    public static final int MAX_NOTES = 100;
    public static final int MAX_LENGTH = 2000;

    private static final String FILE = "phonecraft_notes";

    /** A note, and when it was last changed in milliseconds of real time. Its first line serves as its title. */
    public record Note(UUID id, String text, long changedAt) {
        static final Codec<Note> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("id").forGetter(Note::id),
                Codec.STRING.fieldOf("text").forGetter(Note::text),
                Codec.LONG.fieldOf("changed_at").forGetter(Note::changedAt)
        ).apply(instance, Note::new));
        public static final StreamCodec<ByteBuf, Note> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Note::id,
                ByteBufCodecs.stringUtf8(MAX_LENGTH), Note::text,
                ByteBufCodecs.VAR_LONG, Note::changedAt,
                Note::new);

        public String title() {
            return text.strip().lines().findFirst().orElse("").strip();
        }

        /** What comes after the title, in one line. */
        public String preview() {
            return String.join(" ", text.strip().lines().skip(1).map(String::strip).filter(line -> !line.isEmpty()).toList());
        }
    }

    private static final Codec<Map<UUID, List<Note>>> CODEC = Codec.unboundedMap(UUIDUtil.STRING_CODEC, Note.CODEC.listOf());

    private final Map<UUID, List<Note>> notes = new HashMap<>();

    public static NoteBook get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(NoteBook::new, NoteBook::load), FILE);
    }

    /** The most recently changed first. */
    public List<Note> notes(UUID player) {
        return sorted(notes.getOrDefault(player, List.of()));
    }

    public static List<Note> sorted(List<Note> notes) {
        return notes.stream().sorted(Comparator.comparingLong(Note::changedAt).reversed()).toList();
    }

    /** Adds the note or changes the one with its id. A note without any text is removed. Returns false when there is no room. */
    public boolean save(UUID player, Note note) {
        List<Note> own = notes.computeIfAbsent(player, key -> new ArrayList<>());
        boolean known = own.stream().anyMatch(other -> other.id.equals(note.id));
        String text = StringUtil.filterText(note.text, true);
        if (!known && !text.isBlank() && own.size() >= MAX_NOTES) {
            return false;
        }
        own.removeIf(other -> other.id.equals(note.id));
        if (!text.isBlank()) {
            own.add(new Note(note.id, text, note.changedAt));
        }
        setDirty();
        return true;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("notes", CODEC.encodeStart(NbtOps.INSTANCE, notes).getOrThrow());
        return tag;
    }

    public static NoteBook load(CompoundTag tag, HolderLookup.Provider registries) {
        NoteBook book = new NoteBook();
        CODEC.parse(NbtOps.INSTANCE, tag.get("notes")).getOrThrow()
                .forEach((player, notes) -> book.notes.put(player, new ArrayList<>(notes)));
        return book;
    }
}
