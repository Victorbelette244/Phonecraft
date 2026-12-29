package com.phonecraft.client.call;

import com.mojang.logging.LogUtils;
import com.phonecraft.call.VoiceCleaner;
import com.phonecraft.call.VoiceCodec;
import com.phonecraft.client.ClientConfig;
import com.phonecraft.network.Packets;
import java.util.List;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.ALC11;
import org.lwjgl.openal.ALUtil;
import org.slf4j.Logger;

/**
 * The microphone of this player. It is only open while a call, a voice message or a test in the settings needs it, and is closed again as soon
 * as the player mutes it.
 */
public final class Microphone {
    private static final Logger LOGGER = LogUtils.getLogger();
    enum Use { OFF, CALL, RECORDING, TEST }

    /** NONE while all is well. SILENT is when it gives nothing at all, as happens when the system does not allow it. */
    enum Problem { NONE, NOT_FOUND, SILENT }

    private static final int SILENT_FRAMES = 75;
    private static final int BUFFER_FRAMES = 8;
    private static final int POLL_MILLIS = 5;
    private static final int RETRY_MILLIS = 2000;

    private static volatile Use use = Use.OFF;
    private static volatile Problem problem = Problem.NONE;
    private static volatile float level;
    /** Raised when another microphone is chosen. */
    private static volatile int choice;
    private static Thread thread;

    private Microphone() {}

    /** Called on the main thread, every tick. */
    static void set(Use wanted) {
        use = wanted;
        if (wanted == Use.OFF) {
            level = 0;
            problem = Problem.NONE;
        } else if (thread == null || !thread.isAlive()) {
            thread = new Thread(Microphone::run, "PhoneCraft microphone");
            thread.setDaemon(true);
            thread.start();
        }
    }

    static Problem problem() {
        return problem;
    }

    static float level() {
        return level;
    }

    /** The names of all microphones, as the system gives them. */
    public static List<String> all() {
        List<String> names = ALUtil.getStringList(0, ALC11.ALC_CAPTURE_DEVICE_SPECIFIER);
        return names == null ? List.of() : names;
    }

    /** Uses the next one, and after the last one again the one that the system prefers. */
    public static void chooseNext() {
        List<String> names = all();
        int next = names.indexOf(ClientConfig.MICROPHONE.get()) + 1;
        ClientConfig.setMicrophone(next < names.size() ? names.get(next) : "");
        choice++;
    }

    private static void run() {
        while (use != Use.OFF) {
            int chosen = choice;
            long device = open();
            if (device == 0) {
                problem = Problem.NOT_FOUND;
                pause(RETRY_MILLIS);
                continue;
            }
            try {
                ALC11.alcCaptureStart(device);
                listen(device, chosen);
            } finally {
                ALC11.alcCaptureStop(device);
                ALC11.alcCaptureCloseDevice(device);
            }
        }
    }

    private static long open() {
        String wanted = ClientConfig.MICROPHONE.get();
        if (wanted.isEmpty()) {
            wanted = VoiceChatBridge.microphone();
        }
        long device = wanted.isEmpty() ? 0 : open(wanted);
        return device == 0 ? open(null) : device; // The chosen one may be unplugged.
    }

    private static long open(String name) {
        return ALC11.alcCaptureOpenDevice(name, VoiceCodec.SAMPLE_RATE, AL10.AL_FORMAT_MONO16, VoiceCodec.FRAME * BUFFER_FRAMES);
    }

    private static void listen(long device, int chosen) {
        VoiceCodec codec = new VoiceCodec();
        VoiceCleaner cleaner = new VoiceCleaner();
        short[] frame = new short[VoiceCodec.FRAME];
        int silent = 0;
        while (use != Use.OFF && choice == chosen) {
            if (ALC10.alcGetInteger(device, ALC11.ALC_CAPTURE_SAMPLES) < VoiceCodec.FRAME) {
                if (ALC10.alcGetError(device) != ALC10.ALC_NO_ERROR) {
                    LOGGER.warn("The microphone stopped working");
                    return; // It was unplugged, for example. It is opened again.
                }
                pause(POLL_MILLIS);
                continue;
            }
            ALC11.alcCaptureSamples(device, frame, VoiceCodec.FRAME);
            boolean nothing = true;
            for (short sample : frame) {
                nothing &= sample == 0;
            }
            silent = nothing ? silent + 1 : 0;
            problem = silent > SILENT_FRAMES ? Problem.SILENT : Problem.NONE;
            boolean speaks = cleaner.clean(frame);
            level = cleaner.level();
            if (use == Use.CALL && speaks) {
                PacketDistributor.sendToServer(new Packets.Speak(codec.encode(frame)));
            } else if (use == Use.RECORDING) {
                VoiceRecorder.add(frame, speaks);
            } else if (use == Use.TEST) {
                Speaker.playBack(frame);
            }
        }
    }

    private static void pause(int millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
