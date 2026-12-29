package com.phonecraft.client.music;

import com.phonecraft.music.Track;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import net.minecraft.util.StringUtil;

/** The title and artist that a file gives for its song, or else its name. */
record SongTags(String title, String artist) {
    static SongTags of(byte[] file, SongStream stream, String fileName) {
        String title = "";
        String artist = "";
        if (stream instanceof OggStream ogg) {
            title = clean(ogg.comment().query("TITLE"));
            artist = clean(ogg.comment().query("ARTIST"));
        } else if (SongStream.startsWith(file, 0, "ID3")) {
            try {
                String[] tags = id3(file);
                title = clean(tags[0]);
                artist = clean(tags[1]);
            } catch (RuntimeException e) {
                title = ""; // Broken tags are no reason to refuse a song.
            }
        }
        if (title.isEmpty()) {
            String name = fileName.contains(".") ? fileName.substring(0, fileName.lastIndexOf('.')) : fileName;
            int dash = name.indexOf(" - ");
            // Most files are called "artist - title".
            if (artist.isEmpty() && dash > 0) {
                artist = clean(name.substring(0, dash));
                name = name.substring(dash + 3);
            }
            title = clean(name);
        }
        return new SongTags(title.isEmpty() ? "?" : title, artist);
    }

    private static String clean(String text) {
        if (text == null) {
            return "";
        }
        int end = text.indexOf('\0'); // Several values are separated like this.
        String line = StringUtil.filterText(end < 0 ? text : text.substring(0, end)).strip();
        return StringUtil.truncateStringIfNecessary(line, Track.MAX_NAME, false);
    }

    /** Reads the title and the artist from the ID3 tag at the start of a file, versions 2.2 to 2.4. */
    private static String[] id3(byte[] file) {
        String[] tags = new String[2];
        int version = file[3];
        int end = Math.min(file.length, 10 + size(file, 6, 4, 7));
        int place = 10;
        if ((file[5] & 0x40) != 0 && version >= 3) {
            place += version == 3 ? 4 + size(file, 10, 4, 8) : size(file, 10, 4, 7);
        }
        int nameLength = version == 2 ? 3 : 4;
        int headerLength = version == 2 ? 6 : 10;
        while (place + headerLength < end && file[place] != 0) {
            String name = new String(file, place, nameLength, StandardCharsets.ISO_8859_1);
            int length = size(file, place + nameLength, nameLength, version == 4 ? 7 : 8);
            int start = place + headerLength;
            if (length <= 0 || length > end - start) {
                break;
            }
            switch (name) {
                case "TIT2", "TT2" -> tags[0] = text(file, start, length);
                case "TPE1", "TP1" -> tags[1] = text(file, start, length);
                default -> { }
            }
            place = start + length;
        }
        return tags;
    }

    private static int size(byte[] file, int from, int bytes, int bits) {
        int size = 0;
        for (int i = 0; i < bytes; i++) {
            size = size << bits | file[from + i] & (1 << bits) - 1;
        }
        return size;
    }

    private static String text(byte[] file, int from, int length) {
        Charset charset = switch (file[from]) {
            case 1 -> StandardCharsets.UTF_16;
            case 2 -> StandardCharsets.UTF_16BE;
            case 3 -> StandardCharsets.UTF_8;
            default -> StandardCharsets.ISO_8859_1;
        };
        return new String(Arrays.copyOfRange(file, from + 1, from + length), charset);
    }
}
