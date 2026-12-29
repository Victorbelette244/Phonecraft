package com.phonecraft.call;

/**
 * Makes a voice small enough to send: 4 bits for each of 24000 samples per second, in the way known as IMA ADPCM. Every
 * packet stands on its own, so one that never arrives does no harm to the next.
 */
public final class VoiceCodec {
    public static final int SAMPLE_RATE = 24_000;
    /** 40 milliseconds. */
    public static final int FRAME = 960;
    /** The first sample, the step to begin with, and then two samples in each byte. */
    public static final int PACKET = 3 + FRAME / 2;

    private static final int[] INDEX_CHANGES = {-1, -1, -1, -1, 2, 4, 6, 8};
    private static final int[] STEPS = {
        7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31, 34, 37, 41, 45, 50, 55, 60, 66, 73, 80, 88, 97, 107, 118, 130, 143, 157, 173, 190,
        209, 230, 253, 279, 307, 337, 371, 408, 449, 494, 544, 598, 658, 724, 796, 876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066, 2272, 2499,
        2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358, 5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899, 15289, 16818, 18500, 20350,
        22385, 24623, 27086, 29794, 32767};

    /** Follows the sound in both directions, so that the encoder knows what the decoder will make of it. */
    private int value;
    private int index;

    /** Remembers how loud the last packet ended, so use one encoder for one voice. */
    public byte[] encode(short[] samples) {
        if (samples.length != FRAME) {
            throw new IllegalArgumentException("not a frame: " + samples.length);
        }
        byte[] packet = new byte[PACKET];
        value = samples[0];
        packet[0] = (byte) (value >> 8);
        packet[1] = (byte) value;
        packet[2] = (byte) index;
        for (int i = 0; i < FRAME; i++) {
            int difference = samples[i] - value;
            int code = Math.min(7, Math.abs(difference) * 4 / STEPS[index]) | (difference < 0 ? 8 : 0);
            packet[3 + i / 2] |= (byte) (i % 2 == 0 ? code : code << 4);
            follow(code);
        }
        return packet;
    }

    /** Returns null for something that is no packet. */
    public static short[] decode(byte[] packet) {
        if (packet.length != PACKET || packet[2] < 0 || packet[2] >= STEPS.length) {
            return null;
        }
        VoiceCodec codec = new VoiceCodec();
        codec.value = (short) (packet[0] << 8 | packet[1] & 0xFF);
        codec.index = packet[2];
        short[] samples = new short[FRAME];
        for (int i = 0; i < FRAME; i++) {
            codec.follow(i % 2 == 0 ? packet[3 + i / 2] & 15 : packet[3 + i / 2] >> 4 & 15);
            samples[i] = (short) codec.value;
        }
        return samples;
    }

    private void follow(int code) {
        int step = STEPS[index];
        int change = step * (2 * (code & 7) + 1) / 8;
        value = Math.clamp((code & 8) == 0 ? value + change : value - change, Short.MIN_VALUE, Short.MAX_VALUE);
        index = Math.clamp(index + INDEX_CHANGES[code & 7], 0, STEPS.length - 1);
    }
}
