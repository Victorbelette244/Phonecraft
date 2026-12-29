package com.phonecraft.data;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** A line of the Messages list: the other number, what this phone calls it (empty if unnamed), and the last text. */
public record Conversation(String peer, String name, int unread, PhoneMessage last) {
    public static final StreamCodec<ByteBuf, Conversation> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(16), Conversation::peer,
            ByteBufCodecs.stringUtf8(PhoneStorage.MAX_NAME), Conversation::name,
            ByteBufCodecs.VAR_INT, Conversation::unread,
            PhoneMessage.STREAM_CODEC, Conversation::last,
            Conversation::new);
}
