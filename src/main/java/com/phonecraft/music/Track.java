package com.phonecraft.music;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Something to play. The id of a music disc is that of its jukebox song, such as minecraft:cat. The id of a song that a player
 * added is the SHA-256 hash of its file, so the same file is only kept once, and nobody can pass off another file as it.
 */
public record Track(String id, String title, String artist, int millis) {
    public static final int MAX_ID = 256;
    public static final int MAX_NAME = 80;
    public static final int MIN_MILLIS = 500;
    public static final int MAX_MILLIS = 3 * 60 * 60 * 1000;

    public static final Codec<Track> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("id").forGetter(Track::id),
            Codec.STRING.fieldOf("title").forGetter(Track::title),
            Codec.STRING.fieldOf("artist").forGetter(Track::artist),
            Codec.INT.fieldOf("millis").forGetter(Track::millis)
    ).apply(instance, Track::new));

    public static final StreamCodec<ByteBuf, Track> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(MAX_ID), Track::id,
            ByteBufCodecs.stringUtf8(MAX_NAME), Track::title,
            ByteBufCodecs.stringUtf8(MAX_NAME), Track::artist,
            ByteBufCodecs.VAR_INT, Track::millis,
            Track::new);

    public boolean isDisc() {
        return isDisc(id);
    }

    public static boolean isDisc(String id) {
        return id.indexOf(':') >= 0;
    }

    /** Whether an id can be that of a file. It then has nothing in it that means something in a path. */
    public static boolean isHash(String id) {
        return id.length() == 64 && id.chars().allMatch(c -> c >= '0' && c <= '9' || c >= 'a' && c <= 'f');
    }
}
