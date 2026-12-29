package com.phonecraft.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.phonecraft.call.VoiceCodec;
import io.netty.buffer.ByteBuf;
import java.util.Arrays;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * What a text knows about the voice message in it: how long it is, and how loud each part is, as one hexadecimal digit for
 * every bar to draw. The sound is packets of the {@link VoiceCodec} in a row, in a file of its own.
 */
public record VoiceNote(UUID id, int frames, String bars) {
    /** One minute. */
    public static final int MAX_FRAMES = 60 * VoiceCodec.SAMPLE_RATE / VoiceCodec.FRAME;
    public static final int MIN_FRAMES = 10;
    public static final int MAX_BYTES = MAX_FRAMES * VoiceCodec.PACKET;
    public static final int BARS = 24;

    public static final Codec<VoiceNote> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(VoiceNote::id),
            Codec.INT.fieldOf("frames").forGetter(VoiceNote::frames),
            Codec.STRING.fieldOf("bars").forGetter(VoiceNote::bars)
    ).apply(instance, VoiceNote::new));

    public static final StreamCodec<ByteBuf, VoiceNote> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, VoiceNote::id,
            ByteBufCodecs.VAR_INT, VoiceNote::frames,
            ByteBufCodecs.stringUtf8(BARS), VoiceNote::bars,
            VoiceNote::new);

    /** Measures a sound. Returns null if it is not one, or too short or too long. */
    public static VoiceNote of(UUID id, byte[] sound) {
        int frames = sound.length / VoiceCodec.PACKET;
        if (sound.length % VoiceCodec.PACKET != 0 || frames < MIN_FRAMES || frames > MAX_FRAMES) {
            return null;
        }
        double[] loudness = new double[BARS];
        for (int i = 0; i < frames; i++) {
            short[] samples = VoiceCodec.decode(frame(sound, i));
            if (samples == null) {
                return null;
            }
            double sum = 0;
            for (short sample : samples) {
                sum += sample * (double) sample;
            }
            // A short message has fewer frames than bars.
            for (int bar = i * BARS / frames; bar <= Math.max(i * BARS / frames, ((i + 1) * BARS - 1) / frames); bar++) {
                loudness[bar] = Math.max(loudness[bar], Math.sqrt(sum / samples.length));
            }
        }
        double loudest = Math.max(1, Arrays.stream(loudness).max().orElse(1));
        StringBuilder bars = new StringBuilder();
        for (double value : loudness) {
            bars.append(Character.forDigit((int) Math.round(value / loudest * 15), 16));
        }
        return new VoiceNote(id, frames, bars.toString());
    }

    /** One packet of a sound. */
    public static byte[] frame(byte[] sound, int index) {
        return Arrays.copyOfRange(sound, index * VoiceCodec.PACKET, (index + 1) * VoiceCodec.PACKET);
    }

    /** How high to draw a bar, from 0 to 1. */
    public float bar(int index) {
        return index < bars.length() ? Math.max(0, Character.digit(bars.charAt(index), 16)) / 15F : 0;
    }

    public int seconds() {
        return seconds(frames);
    }

    public static int seconds(int frames) {
        return frames * VoiceCodec.FRAME / VoiceCodec.SAMPLE_RATE;
    }
}
