package com.phonecraft.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** What a player wrote under a post. */
public record Comment(String author, String text) {
    public static final int MAX_LENGTH = 100;

    public static final Codec<Comment> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("author").forGetter(Comment::author),
            Codec.STRING.fieldOf("text").forGetter(Comment::text)
    ).apply(instance, Comment::new));

    public static final StreamCodec<ByteBuf, Comment> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(64), Comment::author,
            ByteBufCodecs.stringUtf8(MAX_LENGTH), Comment::text,
            Comment::new);
}
