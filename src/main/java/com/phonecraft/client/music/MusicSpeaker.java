package com.phonecraft.client.music;

import com.mojang.logging.LogUtils;
import com.phonecraft.client.SoundCard;
import java.io.IOException;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.Util;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.slf4j.Logger;

/** Plays music on a thread of its own. It keeps to the time it is given, so that everyone around a television hears the same. */
final class MusicSpeaker {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** How far the sound may be off before it jumps to where it should be. */
    private static final int TOLERANCE = 400;
    private static final int BUFFERS = 6;
    private static final int BUFFER_MILLIS = 100;
    private static final int POLL_MILLIS = 15;
    private static final int CLOSE_AFTER_MILLIS = 5000;

    /** What to play, and which place in it, in milliseconds, belongs to which time. */
    record Wanted(String id, byte[] file, int position, long at, boolean playing, float gain) {
        private long now() {
            return playing ? position + Util.getMillis() - at : position;
        }
    }

    private static final Map<String, Voice> VOICES = new ConcurrentHashMap<>();
    private static Thread thread;

    /** The sound of one device. All but what is wanted belongs to the thread that plays. */
    private static final class Voice {
        volatile Wanted wanted;
        volatile String broken;
        private byte[] file;
        private SongStream stream;
        private int source;
        /** Where the oldest buffer in the queue starts, in samples. */
        private long oldest;
        private boolean ended;
        private short[] rest = new short[0];
        /** How long the last jump took, to jump that much further the next time. */
        private long jumpMillis;

        void play() {
            Wanted now = wanted;
            if (now.file != file) {
                close();
                file = now.file;
                try {
                    stream = SongStream.open(file);
                } catch (IOException e) {
                    fail(now, e);
                }
            }
            if (stream == null) {
                return;
            }
            boolean started = source != 0;
            if (!started) {
                source = AL10.alGenSources();
                AL10.alSourcei(source, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE);
            }
            AL10.alSourcef(source, AL10.AL_GAIN, now.gain);
            if (!now.playing || now.now() < 0) {
                if (AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE) == AL10.AL_PLAYING) {
                    AL10.alSourcePause(source);
                }
                return;
            }
            try {
                takePlayed();
                long heard = (oldest + AL10.alGetSourcei(source, AL11.AL_SAMPLE_OFFSET)) * 1000 / stream.rate();
                // At the end, there may be a moment of nothing before the next track.
                if (!started || Math.abs(heard - now.now()) > TOLERANCE && !(ended && now.now() >= heard)) {
                    jump(now);
                }
                fill();
            } catch (IOException e) {
                fail(now, e);
                return;
            }
            if (AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE) != AL10.AL_PLAYING && AL10.alGetSourcei(source, AL10.AL_BUFFERS_QUEUED) > 0) {
                AL10.alSourcePlay(source);
            }
        }

        private void fail(Wanted now, IOException e) {
            LOGGER.warn("Could not play {}", now.id, e);
            stream = null;
            broken = now.id;
        }

        private void jump(Wanted now) throws IOException {
            empty();
            long before = Util.getMillis();
            long sample = Math.max(0, now.now() + jumpMillis) * stream.rate() / 1000;
            stream.seek(sample);
            oldest = sample;
            ended = false;
            rest = new short[0];
            jumpMillis = Util.getMillis() - before;
        }

        private void takePlayed() {
            for (int done = AL10.alGetSourcei(source, AL10.AL_BUFFERS_PROCESSED); done > 0; done--) {
                int buffer = AL10.alSourceUnqueueBuffers(source);
                oldest += AL10.alGetBufferi(buffer, AL10.AL_SIZE) / 2 / stream.channels();
                AL10.alDeleteBuffers(buffer);
            }
        }

        private void fill() throws IOException {
            int size = stream.rate() * BUFFER_MILLIS / 1000 * stream.channels();
            for (int queued = AL10.alGetSourcei(source, AL10.AL_BUFFERS_QUEUED); queued < BUFFERS && !ended; queued++) {
                short[] samples = new short[size];
                int filled = 0;
                while (filled < size) {
                    if (rest.length == 0) {
                        rest = stream.read();
                        if (rest == null) {
                            rest = new short[0];
                            ended = true;
                            break;
                        }
                    }
                    int taken = Math.min(rest.length, size - filled);
                    System.arraycopy(rest, 0, samples, filled, taken);
                    filled += taken;
                    rest = Arrays.copyOfRange(rest, taken, rest.length);
                }
                if (filled > 0) {
                    int buffer = AL10.alGenBuffers();
                    AL10.alBufferData(buffer, stream.channels() == 2 ? AL10.AL_FORMAT_STEREO16 : AL10.AL_FORMAT_MONO16,
                            filled == size ? samples : Arrays.copyOf(samples, filled), stream.rate());
                    AL10.alSourceQueueBuffers(source, buffer);
                }
            }
        }

        private void empty() {
            AL10.alSourceStop(source);
            for (int left = AL10.alGetSourcei(source, AL10.AL_BUFFERS_QUEUED); left > 0; left--) {
                AL10.alDeleteBuffers(AL10.alSourceUnqueueBuffers(source));
            }
        }

        void close() {
            if (source != 0) {
                empty();
                AL10.alDeleteSources(source);
                source = 0;
            }
            stream = null;
            file = null;
        }
    }

    private MusicSpeaker() {}

    /** Has a device play something, or go on with it. Called every tick. */
    static void play(String number, Wanted wanted) {
        Voice voice = VOICES.get(number);
        if (voice == null) {
            voice = new Voice();
            voice.wanted = wanted;
            VOICES.put(number, voice);
        }
        voice.wanted = wanted;
        start();
    }

    static void stop(String number) {
        Voice voice = VOICES.get(number);
        if (voice != null) {
            voice.wanted = null;
        }
    }

    /** The id of a track that this device could not play, or null. */
    static String broken(String number) {
        Voice voice = VOICES.get(number);
        return voice == null ? null : voice.broken;
    }

    private static synchronized void start() {
        if (thread == null) {
            thread = new Thread(MusicSpeaker::run, "PhoneCraft music");
            thread.setDaemon(true);
            thread.start();
        }
    }

    /** Ends the thread after a while without music. Returns false if it goes on. */
    private static synchronized boolean stopIfQuiet(long quietSince) {
        if (VOICES.isEmpty() && Util.getMillis() - quietSince > CLOSE_AFTER_MILLIS) {
            thread = null;
            return true;
        }
        return false;
    }

    private static void run() {
        long lastPlayed = Util.getMillis();
        try (SoundCard card = new SoundCard("")) {
            if (!card.works()) {
                LOGGER.warn("No sound device to play music on");
            }
            while (!stopIfQuiet(lastPlayed)) {
                for (String number : VOICES.keySet()) {
                    lastPlayed = Util.getMillis();
                    Voice voice = VOICES.get(number);
                    if (voice.wanted == null) {
                        if (card.works()) {
                            voice.close();
                        }
                        // It may have been given something to play just now.
                        VOICES.computeIfPresent(number, (key, last) -> last.wanted == null ? null : last);
                    } else if (card.works()) {
                        voice.play();
                    }
                }
                Thread.sleep(POLL_MILLIS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
