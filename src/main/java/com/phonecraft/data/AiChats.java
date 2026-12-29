package com.phonecraft.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.phonecraft.ai.ChatPartner;
import com.phonecraft.lua.AppManifest;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ByIdMap;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.saveddata.SavedData;

/** The conversation of each phone, tablet and television with the AI, by number. */
public final class AiChats extends SavedData {
    public static final int MAX_ENTRIES = 60;

    private static final String FILE = "phonecraft_ai_chats";

    /** What an entry is: a message, a request for an app, an answer, a finished app, or what went wrong as a translation key. */
    public enum Kind implements StringRepresentable {
        MESSAGE, WISH, ANSWER, APP, PROBLEM;

        static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** The app is the one that was made, or that a wish wants to change. */
    public record Entry(Kind kind, String text, String app) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Kind.CODEC.fieldOf("kind").forGetter(Entry::kind),
                Codec.STRING.fieldOf("text").forGetter(Entry::text),
                Codec.STRING.optionalFieldOf("app", "").forGetter(Entry::app)
        ).apply(instance, Entry::new));
        public static final StreamCodec<ByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.idMapper(ByIdMap.continuous(Kind::ordinal, Kind.values(), ByIdMap.OutOfBoundsStrategy.ZERO), Kind::ordinal), Entry::kind,
                ByteBufCodecs.stringUtf8(ChatPartner.MAX_ANSWER), Entry::text,
                ByteBufCodecs.stringUtf8(AppManifest.MAX_NAME), Entry::app,
                Entry::new);

        public boolean isFromPlayer() {
            return kind == Kind.MESSAGE || kind == Kind.WISH;
        }
    }

    private static final Codec<Map<String, List<Entry>>> CODEC = Codec.unboundedMap(Codec.STRING, Entry.CODEC.listOf());

    private final Map<String, List<Entry>> chats = new HashMap<>();

    public static AiChats get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(AiChats::new, AiChats::load), FILE);
    }

    /** The oldest first. */
    public List<Entry> chat(String number) {
        return List.copyOf(chats.getOrDefault(number, List.of()));
    }

    /** The oldest entries go when there are too many. */
    public void add(String number, Entry entry) {
        List<Entry> chat = chats.computeIfAbsent(number, key -> new ArrayList<>());
        chat.add(entry);
        if (chat.size() > MAX_ENTRIES) {
            chat.removeFirst();
        }
        setDirty();
    }

    public void clear(String number) {
        chats.remove(number);
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("chats", CODEC.encodeStart(NbtOps.INSTANCE, chats).getOrThrow());
        return tag;
    }

    public static AiChats load(CompoundTag tag, HolderLookup.Provider registries) {
        AiChats chats = new AiChats();
        CODEC.parse(NbtOps.INSTANCE, tag.get("chats")).getOrThrow()
                .forEach((number, chat) -> chats.chats.put(number, new ArrayList<>(chat)));
        return chats;
    }
}
