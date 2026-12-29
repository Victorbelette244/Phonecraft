package com.phonecraft.client.call;

import com.mojang.logging.LogUtils;
import com.phonecraft.call.VoiceCodec;
import com.phonecraft.client.ClientConfig;
import com.phonecraft.client.SoundCard;
import com.phonecraft.network.Packets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;
import org.lwjgl.openal.AL10;
import org.slf4j.Logger;

/**
 * Plays the voices of calls, and voice messages. It has its own connection to the sound card on its own thread, so that neither the game's
 * sounds nor another mod can get in its way.
 */
public final class Speaker {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** How much of a voice to have before starting to play it, so that small delays on the way are not heard. In frames. */
    private static final int HEAD_START = 3;
    private static final int HEAD_START_MILLIS = 150;
    /** With more than this waiting, the oldest is left out to catch up. */
    private static final int MAX_WAITING = 12;
    private static final int BUFFERS = 4;
    private static final int POLL_MILLIS = 5;
    private static final int CLOSE_AFTER_MILLIS = 5000;
    private static final int HEARD_MILLIS = 1000;
    private static final UUID SELF = new UUID(0, 0);

    private static final Map<UUID, Voice> VOICES = new ConcurrentHashMap<>();
    private static volatile float gain = 1;
    private static volatile boolean wanted;
    private static Thread thread;

    /** One player who speaks. Its frames come in on one thread and are played on another. */
    private static final class Voice {
        private final Deque<short[]> waiting = new ArrayDeque<>();
        volatile float volume = 1;
        volatile long heardAt = Util.getMillis();
        volatile float level;
        private long startedAt;
        private int source;
        private boolean playing;

        synchronized void add(short[] frame) {
            if (waiting.isEmpty()) {
                startedAt = Util.getMillis();
            }
            waiting.add(frame);
            if (waiting.size() > MAX_WAITING) {
                while (waiting.size() > HEAD_START) {
                    waiting.poll();
                }
            }
            heardAt = Util.getMillis();
        }

        synchronized int waiting() {
            return waiting.size();
        }

        synchronized void silence() {
            waiting.clear();
        }

        private synchronized short[] take() {
            return waiting.poll();
        }

        private synchronized boolean isReady() {
            return waiting.size() >= HEAD_START || !waiting.isEmpty() && Util.getMillis() - startedAt > HEAD_START_MILLIS;
        }

        void play() {
            if (source == 0) {
                source = AL10.alGenSources();
                AL10.alSourcei(source, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE);
            }
            AL10.alSourcef(source, AL10.AL_GAIN, volume * gain);
            for (int done = AL10.alGetSourcei(source, AL10.AL_BUFFERS_PROCESSED); done > 0; done--) {
                AL10.alDeleteBuffers(AL10.alSourceUnqueueBuffers(source));
            }
            int queued = AL10.alGetSourcei(source, AL10.AL_BUFFERS_QUEUED);
            if (queued == 0) {
                playing = false;
                level = 0;
            }
            if (!playing && !isReady()) {
                return;
            }
            for (; queued < BUFFERS; queued++) {
                short[] frame = take();
                if (frame == null) {
                    break;
                }
                level = loudness(frame);
                int buffer = AL10.alGenBuffers();
                AL10.alBufferData(buffer, AL10.AL_FORMAT_MONO16, frame, VoiceCodec.SAMPLE_RATE);
                AL10.alSourceQueueBuffers(source, buffer);
            }
            if (AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE) != AL10.AL_PLAYING) {
                AL10.alSourcePlay(source);
            }
            playing = true;
        }

        void close() {
            if (source != 0) {
                AL10.alSourceStop(source);
                for (int done = AL10.alGetSourcei(source, AL10.AL_BUFFERS_PROCESSED); done > 0; done--) {
                    AL10.alDeleteBuffers(AL10.alSourceUnqueueBuffers(source));
                }
                AL10.alDeleteSources(source);
            }
        }
    }

    private Speaker() {}

    /** Called on a thread of the network. */
    public static void receive(Packets.Hear packet) {
        short[] frame = VoiceCodec.decode(packet.voice());
        if (frame != null) {
            add(packet.speaker(), packet.volume(), frame);
        }
    }

    /** Plays a moment of a voice message. */
    static void play(UUID voice, float volume, byte[] frame) {
        short[] samples = VoiceCodec.decode(frame);
        if (samples != null) {
            add(voice, volume, samples);
        }
    }

    /** How many frames of a voice are still to be played. */
    static int waiting(UUID speaker) {
        Voice voice = VOICES.get(speaker);
        return voice == null ? 0 : voice.waiting();
    }

    /** Leaves out what is still to be played. */
    static void silence(UUID speaker) {
        Voice voice = VOICES.get(speaker);
        if (voice != null) {
            voice.silence();
        }
    }

    /** Lets the player hear their own microphone. */
    static void playBack(short[] frame) {
        add(SELF, 1, frame.clone());
    }

    private static synchronized void add(UUID speaker, float volume, short[] frame) {
        Voice voice = VOICES.computeIfAbsent(speaker, key -> new Voice());
        voice.volume = volume;
        voice.add(frame);
        start();
    }

    private static synchronized void start() {
        if (thread == null) {
            thread = new Thread(Speaker::run, "PhoneCraft voices");
            thread.setDaemon(true);
            thread.start();
        }
    }

    /** Called every tick on the main thread. During a call it stays open, because opening it takes long enough to miss a word. */
    static void tick(boolean inCall) {
        wanted = inCall;
        if (inCall) {
            start();
        }
        gain = ClientConfig.CALL_VOLUME.get() / 100F * Minecraft.getInstance().options.getSoundSourceVolume(SoundSource.MASTER);
    }

    /** How loud a player speaks now, from 0 to 1. */
    static float level(UUID speaker) {
        Voice voice = VOICES.get(speaker);
        return voice == null ? 0 : voice.level;
    }

    /** Whether the voice of a player came in through a call a moment ago. */
    static boolean hears(UUID speaker) {
        Voice voice = VOICES.get(speaker);
        return voice != null && Util.getMillis() - voice.heardAt < HEARD_MILLIS;
    }

    private static float loudness(short[] frame) {
        double sum = 0;
        for (short sample : frame) {
            sum += sample * sample;
        }
        return (float) Math.min(1, Math.sqrt(sum / frame.length) / 6000);
    }

    /** Ends the thread when there is no call and nobody has spoken for a while. Returns false if it goes on. */
    private static synchronized boolean stopIfQuiet() {
        if (VOICES.isEmpty() && !wanted) {
            thread = null;
            return true;
        }
        return false;
    }

    private static void run() {
        try (SoundCard card = new SoundCard(VoiceChatBridge.speaker())) {
            if (!card.works()) {
                LOGGER.warn("No sound device to play calls on");
            }
            while (!stopIfQuiet()) {
                for (UUID speaker : VOICES.keySet()) {
                    Voice voice = VOICES.get(speaker);
                    boolean quiet = Util.getMillis() - voice.heardAt > CLOSE_AFTER_MILLIS;
                    if (card.works()) {
                        if (quiet) {
                            voice.close();
                        } else {
                            voice.play();
                        }
                    }
                    if (quiet) {
                        VOICES.remove(speaker);
                    }
                }
                Thread.sleep(POLL_MILLIS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
