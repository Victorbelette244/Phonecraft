package com.phonecraft.client;

import com.phonecraft.data.PhoneSettings;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/** Plays each phone's sounds at the volume chosen in its settings. */
public final class RingtonePlayer {
    private static Ringtone playing;
    private static float playingVolume;
    private static Device playingOn;
    private static int tick;

    private RingtonePlayer() {}

    public static void play(PhoneSettings settings) {
        playing = Ringtone.of(settings);
        playingVolume = volume(settings);
        playingOn = Device.current();
        tick = 0;
    }

    public static void stop() {
        playing = null;
    }

    public static boolean isPlaying() {
        return playing != null;
    }

    public static void tap() {
        if (Device.current().settings().tapSounds()) {
            playSound(SoundEvents.UI_BUTTON_CLICK.value(), 1.6F, 0.25F * volume(Device.current().settings()));
        }
    }

    static void tick() {
        if (playing == null) {
            return;
        }
        int index = tick / playing.ticksPerNote;
        if (index >= playing.notes.length) {
            stop();
            return;
        }
        int note = playing.notes[index];
        if (tick % playing.ticksPerNote == 0 && note >= 0 && playingVolume > 0) {
            playingOn.playSound(playing.sound.value(), pitch(note), playingVolume);
        }
        tick++;
    }

    public static void shutter() {
        playSound(SoundEvents.SPYGLASS_USE, 1.8F, volume(Device.current().settings()));
    }

    /** Plays one note for an app. An unknown instrument sounds like a harp. */
    public static void note(String instrument, int note) {
        SoundEvent sound = switch (instrument) {
            case "bell" -> SoundEvents.NOTE_BLOCK_BELL.value();
            case "bit" -> SoundEvents.NOTE_BLOCK_BIT.value();
            case "pling" -> SoundEvents.NOTE_BLOCK_PLING.value();
            case "bass" -> SoundEvents.NOTE_BLOCK_BASS.value();
            case "drum" -> SoundEvents.NOTE_BLOCK_BASEDRUM.value();
            case "snare" -> SoundEvents.NOTE_BLOCK_SNARE.value();
            case "hat" -> SoundEvents.NOTE_BLOCK_HAT.value();
            case "flute" -> SoundEvents.NOTE_BLOCK_FLUTE.value();
            default -> SoundEvents.NOTE_BLOCK_HARP.value();
        };
        playSound(sound, pitch(note), volume(Device.current().settings()));
    }

    /** Plays a sound of the game for an app. */
    public static void sound(SoundEvent sound, float pitch, float loudness) {
        playSound(sound, pitch, loudness * volume(Device.current().settings()));
    }

    private static float pitch(int note) {
        return (float) Math.pow(2, (note - 12) / 12.0);
    }

    private static float volume(PhoneSettings settings) {
        return (float) settings.volume() / PhoneSettings.MAX_VOLUME;
    }

    private static void playSound(SoundEvent sound, float pitch, float volume) {
        if (volume > 0) {
            Device.current().playSound(sound, pitch, volume);
        }
    }
}
