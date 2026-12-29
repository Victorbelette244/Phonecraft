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

/**
 * An app installed on a phone. The hash names its source text, so phones with the same app share one file.
 * The listing is where in the store it came from, or empty for an app that was imported or written by the AI.
 */
public record AppInfo(String name, String author, String hash, Optional<UUID> listing) {
    public static final Codec<AppInfo> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("name").forGetter(AppInfo::name),
            Codec.STRING.fieldOf("author").forGetter(AppInfo::author),
            Codec.STRING.fieldOf("hash").forGetter(AppInfo::hash),
            UUIDUtil.CODEC.optionalFieldOf("listing").forGetter(AppInfo::listing)
    ).apply(instance, AppInfo::new));

    public static final StreamCodec<ByteBuf, AppInfo> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(AppManifest.MAX_NAME), AppInfo::name,
            ByteBufCodecs.stringUtf8(AppManifest.MAX_AUTHOR), AppInfo::author,
            ByteBufCodecs.stringUtf8(64), AppInfo::hash,
            ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), AppInfo::listing,
            AppInfo::new);
}
