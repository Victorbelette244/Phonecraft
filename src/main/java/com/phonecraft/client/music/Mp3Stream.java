package com.phonecraft.client.music;

import com.phonecraft.libs.jlayer.decoder.Bitstream;
import com.phonecraft.libs.jlayer.decoder.Decoder;
import com.phonecraft.libs.jlayer.decoder.Header;
import com.phonecraft.libs.jlayer.decoder.JavaLayerException;
import com.phonecraft.libs.jlayer.decoder.SampleBuffer;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Arrays;

/** An MP3 file, read with JLayer. */
final class Mp3Stream implements SongStream {
    /** Frames use what is left over in those before them, so after a jump the first few do not sound right. */
    private static final int WARM_UP = 4;
    /** So many broken frames in a row mean that this is not music at all. */
    private static final int MAX_BROKEN = 50;

    private final byte[] file;
    private final int rate;
    private final int channels;
    /** How many samples of each channel are in a frame. */
    private final int frameSize;
    private Bitstream bits;
    private Decoder decoder;
    private short[] ready;
    private long length = -1;
    private int broken;

    Mp3Stream(byte[] file) throws IOException {
        this.file = file;
        restart();
        Header first = header();
        if (first == null) {
            throw new IOException("Not an MP3 file");
        }
        rate = first.frequency();
        channels = first.mode() == Header.SINGLE_CHANNEL ? 1 : 2;
        frameSize = Math.round(first.ms_per_frame() * rate / 1000);
        restart();
    }

    private void restart() {
        bits = new Bitstream(new ByteArrayInputStream(file));
        decoder = new Decoder();
        ready = null;
        broken = 0;
    }

    private Header header() throws IOException {
        try {
            return bits.readFrame();
        } catch (JavaLayerException | RuntimeException e) {
            throw new IOException("A broken MP3 file", e);
        }
    }

    @Override
    public int rate() {
        return rate;
    }

    @Override
    public int channels() {
        return channels;
    }

    @Override
    public short[] read() throws IOException {
        if (ready != null) {
            short[] samples = ready;
            ready = null;
            return samples;
        }
        Header header = header();
        if (header == null) {
            return null;
        }
        short[] samples = new short[frameSize * channels]; // silence if this frame is broken
        try {
            SampleBuffer decoded = (SampleBuffer) decoder.decodeFrame(header, bits);
            if (decoded.getChannelCount() == channels) {
                samples = Arrays.copyOf(decoded.getBuffer(), decoded.getBufferLength());
            }
            broken = 0;
        } catch (JavaLayerException | RuntimeException e) {
            if (++broken > MAX_BROKEN) {
                throw new IOException("A broken MP3 file", e);
            }
        }
        bits.closeFrame();
        return samples;
    }

    @Override
    public void seek(long sample) throws IOException {
        restart();
        long frame = sample / frameSize;
        for (long i = 0; i < frame - WARM_UP; i++) {
            if (header() == null) {
                return;
            }
            bits.closeFrame();
        }
        for (long i = Math.max(0, frame - WARM_UP); i < frame; i++) {
            read();
        }
        short[] samples = read();
        int skipped = (int) (sample % frameSize) * channels;
        ready = samples == null || skipped >= samples.length ? null : Arrays.copyOfRange(samples, skipped, samples.length);
    }

    @Override
    public long length() throws IOException {
        if (length < 0) {
            restart();
            long frames = 0;
            while (header() != null) {
                bits.closeFrame();
                frames++;
            }
            length = frames * frameSize;
            restart();
        }
        return length;
    }
}
