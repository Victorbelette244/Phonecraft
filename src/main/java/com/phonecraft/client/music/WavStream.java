package com.phonecraft.client.music;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Sound as it is, in whole numbers of 8 to 32 bits or in floats. */
final class WavStream implements SongStream {
    private static final int BLOCK = 4096;
    private static final int PCM = 1;
    private static final int FLOAT = 3;
    private static final int EXTENSIBLE = 0xFFFE;

    private final ByteBuffer file;
    private int format;
    private int fileChannels;
    private int rate;
    private int bytes;
    private int start = -1;
    private long length;
    private long next;

    WavStream(byte[] data) throws IOException {
        file = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        long place = 12;
        while (place + 8 <= data.length && start < 0) {
            int at = (int) place;
            long size = file.getInt(at + 4) & 0xFFFFFFFFL;
            if (SongStream.startsWith(data, at, "fmt ")) {
                format = file.getShort(at + 8) & 0xFFFF;
                fileChannels = file.getShort(at + 10);
                rate = file.getInt(at + 12);
                bytes = file.getShort(at + 22) / 8;
                if (format == EXTENSIBLE) {
                    format = file.getShort(at + 32) & 0xFFFF;
                }
            } else if (SongStream.startsWith(data, at, "data")) {
                start = at + 8;
                length = Math.min(size, data.length - start);
            }
            place += 8 + size + size % 2;
        }
        if (start < 0 || fileChannels < 1 || rate < 4000 || rate > 192000
                || !(format == PCM && bytes >= 1 && bytes <= 4 || format == FLOAT && bytes == 4)) {
            throw new IOException("Not a kind of WAV file that this can play");
        }
        length /= (long) fileChannels * bytes;
    }

    @Override
    public int rate() {
        return rate;
    }

    @Override
    public int channels() {
        return Math.min(fileChannels, 2);
    }

    @Override
    public short[] read() {
        int count = (int) Math.min(BLOCK, length - next);
        if (count <= 0) {
            return null;
        }
        short[] samples = new short[count * channels()];
        for (int i = 0; i < samples.length; i++) {
            long frame = next + i / channels();
            samples[i] = sample((int) (start + (frame * fileChannels + i % channels()) * bytes));
        }
        next += count;
        return samples;
    }

    private short sample(int at) {
        if (format == FLOAT) {
            return (short) (Math.clamp(file.getFloat(at), -1, 1) * 32767);
        }
        // The highest two bytes are enough. Only samples of one byte have no sign.
        return bytes == 1 ? (short) ((file.get(at) & 0xFF) - 128 << 8) : file.getShort(at + bytes - 2);
    }

    @Override
    public void seek(long sample) {
        next = Math.clamp(sample, 0, length);
    }

    @Override
    public long length() {
        return length;
    }
}
