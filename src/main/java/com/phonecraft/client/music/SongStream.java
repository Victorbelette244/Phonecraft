package com.phonecraft.client.music;

import java.io.IOException;

/** The sound of a song, taken out of its file bit by bit. Files come from other players, so broken ones must do no harm. */
interface SongStream {
    int rate();

    /** 1 or 2. */
    int channels();

    /** The next samples, those of both channels in turn, or null at the end. */
    short[] read() throws IOException;

    /** Goes on from this many samples of each channel after the start. */
    void seek(long sample) throws IOException;

    /** How long all of it is, in samples of each channel. */
    long length() throws IOException;

    /** Opens a file by what is in it, whatever it is called. */
    static SongStream open(byte[] file) throws IOException {
        try {
            if (startsWith(file, 0, "RIFF") && startsWith(file, 8, "WAVE")) {
                return new WavStream(file);
            }
            if (startsWith(file, 0, "OggS")) {
                return new OggStream(file);
            }
            if (startsWith(file, 0, "fLaC") || startsWith(file, 4, "ftyp")) {
                throw new IOException("Not a kind of file that this can play");
            }
            return new Mp3Stream(file);
        } catch (RuntimeException e) {
            throw new IOException("A broken file", e);
        }
    }

    static boolean startsWith(byte[] file, int from, String text) {
        for (int i = 0; i < text.length(); i++) {
            if (from + i >= file.length || file[from + i] != text.charAt(i)) {
                return false;
            }
        }
        return true;
    }
}
