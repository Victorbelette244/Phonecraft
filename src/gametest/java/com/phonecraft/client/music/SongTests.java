package com.phonecraft.client.music;

import com.phonecraft.PhoneCraft;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Reads files that hold 4 seconds of a tone, which goes from 400 to 1100 Hz in steps of 100 Hz, one every half a second. */
@GameTestHolder(PhoneCraft.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SongTests {
    private static final List<String> FILES = List.of("stereo.mp3", "variable.mp3", "stereo.ogg", "small.wav");

    private SongTests() {}

    private static byte[] file(String name) throws IOException {
        try (InputStream in = SongTests.class.getResourceAsStream("/music/" + name)) {
            return in.readAllBytes();
        }
    }

    private static short[] samples(SongStream stream, int count) throws IOException {
        short[] all = new short[0];
        while (all.length < count * stream.channels()) {
            short[] more = stream.read();
            if (more == null) {
                break;
            }
            int before = all.length;
            all = Arrays.copyOf(all, before + more.length);
            System.arraycopy(more, 0, all, before, more.length);
        }
        return all;
    }

    /** The pitch that is heard from some place on, for a fifth of a second. */
    private static double pitch(SongStream stream) throws IOException {
        short[] samples = samples(stream, stream.rate() / 5);
        int count = stream.rate() / 5;
        int crossings = 0;
        for (int i = 1; i < count; i++) {
            if (samples[(i - 1) * stream.channels()] < 0 && samples[i * stream.channels()] >= 0) {
                crossings++;
            }
        }
        return crossings * 5;
    }

    @GameTest(template = "empty")
    public static void songsPlayFromAnyPlace(GameTestHelper helper) throws IOException {
        for (String name : FILES) {
            SongStream stream = SongStream.open(file(name));
            double seconds = (double) stream.length() / stream.rate();
            helper.assertTrue(seconds > 3.95 && seconds < 4.15, name + " has the wrong length: " + seconds);
            for (int step : new int[] {0, 5, 2, 7, 1, 0}) {
                stream.seek((long) ((step * 0.5 + 0.15) * stream.rate()));
                double pitch = pitch(stream);
                helper.assertTrue(Math.abs(pitch - (400 + 100 * step)) <= 15, name + " at step " + step + ": " + pitch);
            }
            stream.seek(0);
            int played = samples(stream, Integer.MAX_VALUE / 4).length / stream.channels();
            helper.assertTrue(Math.abs(played - stream.length()) < stream.rate() / 10, name + " played " + played + " of " + stream.length());
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void songsHaveNames(GameTestHelper helper) throws IOException {
        SongTags wanted = new SongTags("Études, №1", "Test Band");
        for (String name : List.of("stereo.mp3", "stereo.ogg")) {
            SongTags tags = SongTags.of(file(name), SongStream.open(file(name)), name);
            helper.assertTrue(tags.equals(wanted), name + ": " + tags);
        }
        byte[] plain = file("small.wav");
        SongTags tags = SongTags.of(plain, SongStream.open(plain), "Some One - My song.v2.wav");
        helper.assertTrue(tags.equals(new SongTags("My song.v2", "Some One")), "from the file name: " + tags);
        helper.succeed();
    }

    /** Whatever other players send must not do more than fail. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void brokenSongsAreRefused(GameTestHelper helper) throws IOException {
        for (byte[] wrong : List.of(new byte[0], new byte[] {1, 2, 3}, "RIFF1234WAVE".getBytes(), file("opus.ogg"), new byte[50_000])) {
            try {
                SongStream.open(wrong);
                helper.fail("opened something that is no song");
            } catch (IOException e) {
                // as it should
            }
        }
        Random random = new Random(1);
        for (String name : FILES) {
            for (int round = 0; round < 60; round++) {
                byte[] broken = file(name);
                for (int i = 0; i < 1 + round; i++) {
                    broken[random.nextInt(round % 2 == 0 ? 300 : broken.length)] = (byte) random.nextInt();
                }
                try {
                    SongStream stream = SongStream.open(Arrays.copyOf(broken, broken.length - random.nextInt(broken.length / 2)));
                    stream.length();
                    stream.seek(stream.rate());
                    samples(stream, stream.rate() * 10);
                    SongTags.of(broken, stream, name);
                } catch (IOException e) {
                    // fine as well
                }
            }
        }
        helper.succeed();
    }
}
