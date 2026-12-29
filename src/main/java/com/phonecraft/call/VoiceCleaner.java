package com.phonecraft.call;

/**
 * Prepares what one microphone hears: takes away rumble, leaves out moments in which nobody speaks, and brings a quiet
 * voice to about the same volume as a loud one.
 */
public final class VoiceCleaner {
    private static final float RUMBLE = 0.98F;
    /** Quieter than this is never a voice, and louder than the other always counts as one. Out of 32767. */
    private static final float QUIETEST_VOICE = 40;
    private static final float SURE_VOICE = 400;
    private static final float ABOVE_NOISE = 2.5F;
    private static final float NOISE_RISE = 1.005F;
    /** How many frames to go on after a voice stops, so that the ends of words are kept. */
    private static final int HOLD_FRAMES = 12;
    private static final float WANTED_PEAK = 14_000;
    private static final float MAX_GAIN = 10;
    private static final float PEAK_FALL = 0.985F;

    private float lastIn;
    private float lastOut;
    private float noise = QUIETEST_VOICE;
    private float peak = WANTED_PEAK / 2;
    private float gain = 1;
    private int hold;
    private float level;

    /** Changes a frame in place. Returns whether it is worth sending. */
    public boolean clean(short[] frame) {
        float[] smooth = new float[frame.length];
        double sum = 0;
        float highest = 0;
        for (int i = 0; i < frame.length; i++) {
            lastOut = RUMBLE * (lastOut + frame[i] - lastIn);
            lastIn = frame[i];
            smooth[i] = lastOut;
            sum += lastOut * lastOut;
            highest = Math.max(highest, Math.abs(lastOut));
        }
        float loudness = (float) Math.sqrt(sum / frame.length);
        noise = Math.max(1, Math.min(loudness, noise * NOISE_RISE));
        boolean voice = loudness > Math.clamp(noise * ABOVE_NOISE, QUIETEST_VOICE, SURE_VOICE);
        hold = voice ? HOLD_FRAMES : Math.max(0, hold - 1);
        if (voice) {
            peak = Math.max(highest, peak * PEAK_FALL);
        }
        float wantedGain = Math.clamp(WANTED_PEAK / peak, 1, MAX_GAIN);
        float before = gain;
        // Down at once, so that nothing is too loud, and up slowly.
        gain = wantedGain < gain ? wantedGain : gain + (wantedGain - gain) * 0.1F;
        for (int i = 0; i < frame.length; i++) {
            float share = Math.min(1, i / 120F);
            frame[i] = (short) Math.clamp((int) (smooth[i] * (before + (gain - before) * share)), Short.MIN_VALUE, Short.MAX_VALUE);
        }
        level = hold > 0 ? Math.clamp(loudness * gain / 6000, 0, 1) : 0;
        return hold > 0;
    }

    /** How loud the last frame was, from 0 to 1. */
    public float level() {
        return level;
    }
}
