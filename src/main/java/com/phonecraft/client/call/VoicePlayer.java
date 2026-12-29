package com.phonecraft.client.call;

import com.phonecraft.call.VoiceCodec;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.Device;
import com.phonecraft.data.VoiceNote;
import com.phonecraft.network.Packets;
import java.util.LinkedHashMap;
import java.util.UUID;
import net.minecraft.network.chat.Component;

/** Plays voice messages, one at a time. */
public final class VoicePlayer {
    /** How much to give the speaker in advance, so that a slow moment of the game is not heard. In frames. */
    private static final int AHEAD = 8;
    private static final int KEPT_BYTES = 8_000_000;

    /** The sounds that were loaded last. */
    private static final LinkedHashMap<UUID, byte[]> LOADED = new LinkedHashMap<>(16, 0.75F, true);
    /** The message that was played last, or null. */
    private static VoiceNote note;
    private static Device device;
    private static boolean playing;
    private static int next;

    private VoicePlayer() {}

    /** Plays a message on the device in use, or pauses it. */
    public static void toggle(VoiceNote pressed) {
        if (isPlaying(pressed)) {
            pause();
            return;
        }
        play(pressed, isCurrent(pressed) && next < note.frames() ? next : 0);
    }

    /** Goes on from another place, given from 0 to 1. */
    public static void seek(VoiceNote pressed, double place) {
        play(pressed, (int) (Math.clamp(place, 0, 1) * (pressed.frames() - 1)));
    }

    private static void play(VoiceNote chosen, int from) {
        stop();
        note = chosen;
        next = from;
        playing = true;
        device = Device.current();
        if (!LOADED.containsKey(chosen.id())) {
            ClientPhone.send(number -> new Packets.LoadVoice(number, chosen.id()));
        }
    }

    private static void pause() {
        next = position(note);
        playing = false;
        Speaker.silence(note.id());
    }

    public static void stop() {
        if (note != null) {
            Speaker.silence(note.id());
        }
        note = null;
        playing = false;
    }

    private static boolean isCurrent(VoiceNote other) {
        return note != null && note.id().equals(other.id());
    }

    public static boolean isPlaying(VoiceNote other) {
        return playing && isCurrent(other);
    }

    /** How many frames of a message have been heard. */
    public static int position(VoiceNote other) {
        return isCurrent(other) ? Math.max(0, next - Speaker.waiting(note.id())) : 0;
    }

    public static void receive(Packets.VoiceData packet) {
        if (packet.sound().length > 0) {
            LOADED.put(packet.voice(), packet.sound());
            while (LOADED.values().stream().mapToInt(sound -> sound.length).sum() > KEPT_BYTES) {
                LOADED.pollFirstEntry();
            }
        } else if (note != null && note.id().equals(packet.voice())) {
            device.run(() -> ClientPhone.showNotice(Component.translatable("phonecraft.messages.voice_gone")));
            stop();
        }
    }

    static void tick(boolean inCall) {
        if (!playing) {
            return;
        }
        if (inCall) {
            pause();
            return;
        }
        byte[] sound = LOADED.get(note.id());
        if (sound == null) {
            return;
        }
        int frames = sound.length / VoiceCodec.PACKET;
        for (; next < frames && Speaker.waiting(note.id()) < AHEAD; next++) {
            byte[] frame = VoiceNote.frame(sound, next);
            Speaker.play(note.id(), device.hearing(), frame);
            device.passVoice(note.id(), frame);
        }
        if (next >= frames && Speaker.waiting(note.id()) == 0) {
            playing = false;
            next = 0;
        }
    }

    static void clear() {
        stop();
        LOADED.clear();
    }
}
