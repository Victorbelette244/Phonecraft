package com.phonecraft.client;

import com.phonecraft.data.PhoneSettings;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/** Short tunes built from note block sounds. Notes are note block pitches from 0 to 24, and -1 is a rest. */
public enum Ringtone {
    BELL("bell", SoundEvents.NOTE_BLOCK_BELL, 3, 12, 16, 19, 24, -1, 19, 24),
    CHIME("chime", SoundEvents.NOTE_BLOCK_CHIME, 4, 19, 14, 10, 7, 12),
    ARCADE("arcade", SoundEvents.NOTE_BLOCK_BIT, 2, 7, 12, 14, 19, 7, 12, 14, 19, 24),
    MARIMBA("marimba", SoundEvents.NOTE_BLOCK_XYLOPHONE, 3, 12, 12, 19, 16, -1, 12, 12, 19, 16),
    CLASSIC("classic", SoundEvents.NOTE_BLOCK_PLING, 1, 14, 18, 14, 18, 14, 18, 14, 18, -1, -1, -1, 14, 18, 14, 18, 14, 18, 14, 18);

    private final String key;
    final Holder<SoundEvent> sound;
    final int ticksPerNote;
    final int[] notes;

    Ringtone(String key, Holder<SoundEvent> sound, int ticksPerNote, int... notes) {
        this.key = key;
        this.sound = sound;
        this.ticksPerNote = ticksPerNote;
        this.notes = notes;
    }

    public Component title() {
        return Component.translatable("phonecraft.ringtone." + key);
    }

    public static Ringtone of(PhoneSettings settings) {
        return values()[settings.ringtone()];
    }
}
