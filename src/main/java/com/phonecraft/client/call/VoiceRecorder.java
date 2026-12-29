package com.phonecraft.client.call;

import com.phonecraft.call.VoiceCodec;
import com.phonecraft.data.VoiceNote;
import java.io.ByteArrayOutputStream;

/** Records a voice message. The microphone is only on for as long as the page that shows the recording is open. */
public final class VoiceRecorder {
    private static final int KEEP_TICKS = 5;

    /** The page that shows the recording, or null if there is none. */
    private static Object owner;
    private static int ticksLeft;
    private static volatile boolean listening;
    private static VoiceCodec codec;
    private static ByteArrayOutputStream sound;
    private static boolean spoke;

    private VoiceRecorder() {}

    public static synchronized void start(Object newOwner) {
        owner = newOwner;
        codec = new VoiceCodec();
        sound = new ByteArrayOutputStream();
        spoke = false;
        ticksLeft = KEEP_TICKS;
        listening = true;
    }

    public static synchronized boolean isRecordedBy(Object page) {
        return owner == page;
    }

    /** Whether it still records. If not, what there is waits to be sent. */
    public static boolean isListening() {
        return listening;
    }

    /** The page calls this every tick, or else the recording ends. */
    public static synchronized void keep(Object page) {
        if (owner == page) {
            ticksLeft = KEEP_TICKS;
        }
    }

    public static synchronized void cancel(Object page) {
        if (owner == page) {
            clear();
        }
    }

    /** Ends the recording and returns its sound, or nothing at all if nobody spoke. */
    public static synchronized byte[] finish() {
        byte[] result = spoke ? sound.toByteArray() : new byte[0];
        clear();
        return result;
    }

    static synchronized void clear() {
        owner = null;
        codec = null;
        sound = null;
        listening = false;
    }

    public static synchronized int frames() {
        return sound == null ? 0 : sound.size() / VoiceCodec.PACKET;
    }

    /** Called every tick. During a call the microphone is for that alone. Returns whether to have it on for the recording. */
    static synchronized boolean tick(boolean inCall) {
        if (owner != null && --ticksLeft < 0) {
            clear();
        }
        listening &= !inCall;
        return listening;
    }

    /** Called on the thread of the microphone. */
    static synchronized void add(short[] frame, boolean speaks) {
        if (listening) {
            sound.writeBytes(codec.encode(speaks ? frame : new short[frame.length]));
            spoke |= speaks;
            listening = sound.size() < VoiceNote.MAX_BYTES;
        }
    }
}
