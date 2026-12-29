package com.phonecraft.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * One text, sent from a phone number, with an optional photo or voice message. In a group, one from nobody tells what happened to it: its
 * text is then the name of a {@link GroupEvent}, a colon and the number that it is about. Time is the world's day time in ticks, for showing.
 * SentAt is real time, for sorting.
 */
public record PhoneMessage(String from, String text, Optional<UUID> photo, Optional<VoiceNote> voice, long time, long sentAt) {
    public static final int MAX_LENGTH = 256;

    /** What can happen to a group. */
    public enum GroupEvent { CREATED, ADDED, LEFT, REMOVED, RENAMED }

    public static PhoneMessage event(GroupEvent event, String about, long time, long sentAt) {
        return new PhoneMessage("", event + ":" + about, Optional.empty(), Optional.empty(), time, sentAt);
    }

    public Optional<GroupEvent> event() {
        return from.isEmpty() ? Optional.of(GroupEvent.valueOf(text.substring(0, text.indexOf(':')))) : Optional.empty();
    }

    /** The files that go with it: its photo, or its voice message. */
    public Stream<UUID> files() {
        return Stream.concat(photo.stream(), voice.map(VoiceNote::id).stream());
    }

    /** The number that an event is about. */
    public String eventAbout() {
        return text.substring(text.indexOf(':') + 1);
    }

    public static final Codec<PhoneMessage> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("from").forGetter(PhoneMessage::from),
            Codec.STRING.fieldOf("text").forGetter(PhoneMessage::text),
            UUIDUtil.CODEC.optionalFieldOf("photo").forGetter(PhoneMessage::photo),
            VoiceNote.CODEC.optionalFieldOf("voice").forGetter(PhoneMessage::voice),
            Codec.LONG.fieldOf("time").forGetter(PhoneMessage::time),
            Codec.LONG.fieldOf("sent_at").forGetter(PhoneMessage::sentAt)
    ).apply(instance, PhoneMessage::new));

    public static final StreamCodec<ByteBuf, PhoneMessage> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(16), PhoneMessage::from,
            ByteBufCodecs.stringUtf8(MAX_LENGTH), PhoneMessage::text,
            ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), PhoneMessage::photo,
            ByteBufCodecs.optional(VoiceNote.STREAM_CODEC), PhoneMessage::voice,
            ByteBufCodecs.VAR_LONG, PhoneMessage::time,
            ByteBufCodecs.VAR_LONG, PhoneMessage::sentAt,
            PhoneMessage::new);
}
