package com.phonecraft.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** A photo that a player shared with everyone. The time is the day time of the world. */
public record Post(UUID id, UUID owner, String ownerName, UUID photo, String caption, long time) {
    public static final int MAX_CAPTION = 150;

    public static final Codec<Post> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(Post::id),
            UUIDUtil.CODEC.fieldOf("owner").forGetter(Post::owner),
            Codec.STRING.fieldOf("owner_name").forGetter(Post::ownerName),
            UUIDUtil.CODEC.fieldOf("photo").forGetter(Post::photo),
            Codec.STRING.fieldOf("caption").forGetter(Post::caption),
            Codec.LONG.fieldOf("time").forGetter(Post::time)
    ).apply(instance, Post::new));

    public static final StreamCodec<ByteBuf, Post> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, Post::id,
            UUIDUtil.STREAM_CODEC, Post::owner,
            ByteBufCodecs.stringUtf8(64), Post::ownerName,
            UUIDUtil.STREAM_CODEC, Post::photo,
            ByteBufCodecs.stringUtf8(MAX_CAPTION), Post::caption,
            ByteBufCodecs.VAR_LONG, Post::time,
            Post::new);
}
