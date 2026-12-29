package com.phonecraft.client.music;

import com.jcraft.jogg.Packet;
import com.jcraft.jogg.Page;
import com.jcraft.jogg.StreamState;
import com.jcraft.jorbis.Block;
import com.jcraft.jorbis.Comment;
import com.jcraft.jorbis.DspState;
import com.jcraft.jorbis.Info;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** An Ogg Vorbis file, read with the library that the game itself uses for its sounds. */
final class OggStream implements SongStream {
    private static final int HEADER = 27;
    private static final int HEADER_PACKETS = 3;

    private final List<Page> pages = new ArrayList<>();
    private final StreamState stream = new StreamState();
    private final Info info = new Info();
    private final Comment comment = new Comment();
    private final Packet packet = new Packet();
    private DspState decoder;
    private Block block;
    /** The first page with sound. */
    private final int firstPage;
    private int nextPage;
    private long toSkip;

    OggStream(byte[] file) throws IOException {
        findPages(file);
        if (pages.isEmpty()) {
            throw new IOException("Not an Ogg file");
        }
        stream.init(pages.getFirst().serialno());
        info.init();
        comment.init();
        for (int headers = 0; headers < HEADER_PACKETS; headers++) {
            if (!nextPacket() || info.synthesis_headerin(comment, packet) < 0) {
                throw new IOException("Not an Ogg file with Vorbis sound");
            }
        }
        if (info.channels < 1 || info.rate < 4000 || info.rate > 192000) {
            throw new IOException("Not a kind of Ogg file that this can play");
        }
        firstPage = nextPage; // Sound always starts on a page of its own.
        restart(firstPage);
    }

    /** Lists the pages of the first stream in the file with sound in it. Others can be pictures. */
    private void findPages(byte[] file) {
        int serial = 0;
        int place = 0;
        while (place + HEADER <= file.length) {
            if (!SongStream.startsWith(file, place, "OggS")) {
                place++;
                continue;
            }
            Page page = new Page();
            page.header_base = file;
            page.header = place;
            int segments = file[place + 26] & 0xFF;
            page.header_len = HEADER + segments;
            page.body_base = file;
            page.body = place + page.header_len;
            for (int i = 0; i < segments && place + HEADER + i < file.length; i++) {
                page.body_len += file[place + HEADER + i] & 0xFF;
            }
            place = page.body + page.body_len;
            if (place > file.length) {
                return;
            }
            if (pages.isEmpty()) {
                if (!SongStream.startsWith(file, page.body + 1, "vorbis")) {
                    continue;
                }
                serial = page.serialno();
            }
            if (page.serialno() == serial) {
                pages.add(page);
            }
        }
    }

    private void restart(int page) {
        stream.reset();
        decoder = new DspState();
        decoder.synthesis_init(info);
        block = new Block(decoder);
        nextPage = page;
        toSkip = 0;
    }

    /** Takes the next packet, with a new page if that is needed. Returns false at the end. */
    private boolean nextPacket() {
        while (true) {
            int result = stream.packetout(packet);
            if (result == 1) {
                return true;
            }
            if (result == 0) {
                if (nextPage >= pages.size()) {
                    return false;
                }
                stream.pagein(pages.get(nextPage++));
            }
        }
    }

    Comment comment() {
        return comment;
    }

    @Override
    public int rate() {
        return info.rate;
    }

    @Override
    public int channels() {
        return Math.min(info.channels, 2);
    }

    @Override
    public short[] read() throws IOException {
        try {
            while (nextPacket()) {
                short[] samples = decode();
                if (samples.length > 0) {
                    return samples;
                }
            }
            return null;
        } catch (RuntimeException e) {
            throw new IOException("A broken Ogg file", e);
        }
    }

    /** What the packet adds. The first packet after a start adds nothing. */
    private short[] decode() {
        if (block.synthesis(packet) != 0) {
            return new short[0];
        }
        decoder.synthesis_blockin(block);
        float[][][] sound = new float[1][][];
        int[] start = new int[info.channels];
        int count = decoder.synthesis_pcmout(sound, start);
        int skipped = (int) Math.min(count, toSkip);
        toSkip -= skipped;
        short[] samples = new short[(count - skipped) * channels()];
        for (int i = 0; i < samples.length; i++) {
            int channel = i % channels();
            float value = sound[0][channel][start[channel] + skipped + i / channels()];
            samples[i] = (short) (Math.clamp(value, -1, 1) * 32767);
        }
        decoder.synthesis_read(count);
        return samples;
    }

    @Override
    public void seek(long sample) throws IOException {
        try {
            // The last page that ends before that. It is played without being heard, because its end is where we know the time.
            int page = -1;
            for (int i = firstPage; i < pages.size() && pages.get(i).granulepos() <= sample; i++) {
                page = pages.get(i).granulepos() >= 0 ? i : page;
            }
            if (page < 0) {
                restart(firstPage);
                toSkip = sample;
                return;
            }
            restart(page);
            stream.pagein(pages.get(nextPage++));
            for (int result = stream.packetout(packet); result != 0; result = stream.packetout(packet)) {
                if (result == 1) {
                    decode();
                }
            }
            toSkip = sample - pages.get(page).granulepos();
        } catch (RuntimeException e) {
            throw new IOException("A broken Ogg file", e);
        }
    }

    @Override
    public long length() {
        for (Page page : pages.reversed()) {
            if (page.granulepos() > 0) {
                return page.granulepos();
            }
        }
        return 0;
    }
}
