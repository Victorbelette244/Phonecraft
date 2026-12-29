package com.phonecraft.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** The last calls of every number. */
public final class CallLog extends SavedData {
    public static final int MAX_ENTRIES = 40;

    private static final String FILE = "phonecraft_calls";

    /** A call with the number of the peer. Its time is the world's time of day, and its seconds are 0 if nobody answered. */
    public record Entry(String peer, boolean incoming, boolean video, int seconds, long time, boolean seen) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.fieldOf("peer").forGetter(Entry::peer),
                Codec.BOOL.fieldOf("incoming").forGetter(Entry::incoming),
                Codec.BOOL.fieldOf("video").forGetter(Entry::video),
                Codec.INT.fieldOf("seconds").forGetter(Entry::seconds),
                Codec.LONG.fieldOf("time").forGetter(Entry::time),
                Codec.BOOL.fieldOf("seen").forGetter(Entry::seen)
        ).apply(instance, Entry::new));
        public static final StreamCodec<ByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(16), Entry::peer,
                ByteBufCodecs.BOOL, Entry::incoming,
                ByteBufCodecs.BOOL, Entry::video,
                ByteBufCodecs.VAR_INT, Entry::seconds,
                ByteBufCodecs.VAR_LONG, Entry::time,
                ByteBufCodecs.BOOL, Entry::seen,
                Entry::new);

        public boolean isMissed() {
            return incoming && seconds == 0;
        }
    }

    private static final Codec<Map<String, List<Entry>>> CODEC = Codec.unboundedMap(Codec.STRING, Entry.CODEC.listOf());

    private final Map<String, List<Entry>> calls = new HashMap<>();

    public static CallLog get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(CallLog::new, CallLog::load), FILE);
    }

    /** The last one first. */
    public List<Entry> calls(String number) {
        return List.copyOf(calls.getOrDefault(number, List.of()));
    }

    public void add(String number, Entry entry) {
        List<Entry> own = calls.computeIfAbsent(number, key -> new ArrayList<>());
        own.addFirst(entry);
        while (own.size() > MAX_ENTRIES) {
            own.removeLast();
        }
        setDirty();
    }

    public void markSeen(String number) {
        if (calls.containsKey(number)) {
            calls.get(number).replaceAll(entry -> new Entry(entry.peer, entry.incoming, entry.video, entry.seconds, entry.time, true));
            setDirty();
        }
    }

    public void clear(String number) {
        calls.remove(number);
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("calls", CODEC.encodeStart(NbtOps.INSTANCE, calls).getOrThrow());
        return tag;
    }

    public static CallLog load(CompoundTag tag, HolderLookup.Provider registries) {
        CallLog log = new CallLog();
        CODEC.parse(NbtOps.INSTANCE, tag.get("calls")).getOrThrow().forEach((number, entries) -> log.calls.put(number, new ArrayList<>(entries)));
        return log;
    }
}
