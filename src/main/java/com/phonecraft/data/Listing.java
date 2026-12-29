package com.phonecraft.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.phonecraft.lua.AppManifest;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** An app in the store. The owner is the player who published it, whose name is there to show. */
public record Listing(UUID id, UUID owner, String ownerName, String name, String description, String hash) {
    public static final int MAX_DESCRIPTION = 200;

    public static final Codec<Listing> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(Listing::id),
            UUIDUtil.CODEC.fieldOf("owner").forGetter(Listing::owner),
            Codec.STRING.fieldOf("owner_name").forGetter(Listing::ownerName),
            Codec.STRING.fieldOf("name").forGetter(Listing::name),
            Codec.STRING.fieldOf("description").forGetter(Listing::description),
            Codec.STRING.fieldOf("hash").forGetter(Listing::hash)
    ).apply(instance, Listing::new));

    public static final StreamCodec<ByteBuf, Listing> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, Listing::id,
            UUIDUtil.STREAM_CODEC, Listing::owner,
            ByteBufCodecs.stringUtf8(64), Listing::ownerName,
            ByteBufCodecs.stringUtf8(AppManifest.MAX_NAME), Listing::name,
            ByteBufCodecs.stringUtf8(MAX_DESCRIPTION), Listing::description,
            ByteBufCodecs.stringUtf8(64), Listing::hash,
            Listing::new);

    /** The app as it goes on a phone that installs it. */
    public AppInfo app() {
        return new AppInfo(name, ownerName, hash, Optional.of(id));
    }
}
