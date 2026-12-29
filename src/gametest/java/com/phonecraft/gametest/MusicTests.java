package com.phonecraft.gametest;

import com.phonecraft.PhoneCraft;
import com.phonecraft.data.MusicFiles;
import com.phonecraft.data.MusicLibrary;
import com.phonecraft.data.MusicLibrary.Song;
import com.phonecraft.music.Playback;
import com.phonecraft.music.Playback.Action;
import com.phonecraft.music.Track;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(PhoneCraft.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MusicTests {
    private static final UUID ALEX = UUID.randomUUID();
    private static final UUID BEA = UUID.randomUUID();

    private MusicTests() {}

    private static Track track(int name) {
        return new Track(MusicFiles.hash(new byte[] {(byte) name, (byte) (name >> 8)}), "Song " + name, "", 10_000);
    }

    private static Playback playing(int tracks, int first) {
        return Playback.NONE.withVolume(5).play(IntStream.range(0, tracks).mapToObj(MusicTests::track).toList(), first);
    }

    @GameTest(template = "empty")
    public static void theQueueGoesOnByItself(GameTestHelper helper) {
        Playback playback = playing(3, 1).advance(9_000);
        helper.assertTrue(playback.index() == 1 && playback.position() == 9_000 && playback.upcoming().equals(track(2)), "wrong place: " + playback);
        playback = playback.advance(1_000);
        helper.assertTrue(playback.index() == 2 && playback.position() == 0 && playback.playing() && playback.upcoming() == null, "not the next: " + playback);
        Playback ended = playback.advance(20_000);
        helper.assertTrue(!ended.playing() && ended.index() == 0 && ended.advance(5_000).equals(ended), "does not stop: " + ended);
        Playback all = playback.apply(Action.REPEAT, 0).advance(20_000);
        helper.assertTrue(all.playing() && all.index() == 0, "does not start again: " + all);
        Playback one = playback.apply(Action.REPEAT, 0).apply(Action.REPEAT, 0).advance(20_000);
        helper.assertTrue(one.playing() && one.index() == 2 && one.position() == 0, "does not repeat: " + one);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theButtonsWork(GameTestHelper helper) {
        Playback playback = playing(3, 0);
        helper.assertTrue(!playback.apply(Action.TOGGLE, 0).advance(100).playing(), "goes on while paused");
        helper.assertTrue(playback.apply(Action.PREVIOUS, 0).index() == 2, "does not go round");
        helper.assertTrue(playback.apply(Action.NEXT, 0).apply(Action.PREVIOUS, 0).index() == 0, "does not go back");
        Playback later = playback.apply(Action.NEXT, 0).advance(5_000).apply(Action.PREVIOUS, 0);
        helper.assertTrue(later.index() == 1 && later.position() == 0, "does not start again");
        helper.assertTrue(playback.apply(Action.SEEK, 99_999).position() == 9_999 && playback.apply(Action.SEEK, -5).position() == 0, "left the track");
        helper.assertTrue(playback.apply(Action.VOLUME, 99).volume() == 10 && playback.apply(Action.VOLUME, -1).volume() == 0, "wrong volume");
        for (Action action : Action.values()) {
            helper.assertTrue(Playback.NONE.apply(action, 3).track() == null, "something in nothing: " + action);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void shufflePlaysEverythingOnce(GameTestHelper helper) {
        for (int seed = 1; seed < 20; seed++) {
            Playback playback = playing(12, 4).apply(Action.REPEAT, 0).apply(Action.SHUFFLE, seed);
            helper.assertTrue(playback.index() == 4, "shuffling changes the track");
            Set<Integer> heard = new HashSet<>();
            for (int i = 0; i < 12; i++) {
                heard.add(playback.index());
                Playback next = playback.advance(10_000);
                helper.assertTrue(next.apply(Action.PREVIOUS, 0).index() == playback.index(), "previous is not what was heard");
                playback = next;
            }
            helper.assertTrue(heard.size() == 12, "left out some: " + heard);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void playbackSurvivesTheTrip(GameTestHelper helper) {
        Playback playback = playing(Playback.MAX_QUEUE, 7).at(-1500).apply(Action.REPEAT, 0).apply(Action.SHUFFLE, 123456);
        ByteBuf buffer = Unpooled.buffer();
        Playback.STREAM_CODEC.encode(buffer, playback);
        helper.assertTrue(Playback.STREAM_CODEC.decode(buffer).equals(playback), "not the same");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void everyPlayerHasTheirOwnSongs(GameTestHelper helper) {
        MusicLibrary library = new MusicLibrary();
        library.add(ALEX, new Song(track(1), 100));
        library.add(ALEX, new Song(track(2), 50));
        library.add(BEA, new Song(track(2), 50));
        var registries = helper.getLevel().registryAccess();
        MusicLibrary loaded = MusicLibrary.load(library.save(new CompoundTag(), registries), registries);
        helper.assertTrue(loaded.tracks(ALEX).equals(List.of(track(2), track(1))) && loaded.size(ALEX) == 150, "wrong songs");
        loaded.remove(ALEX, track(2).id());
        helper.assertTrue(track(2).equals(loaded.find(track(2).id())) && !loaded.contains(ALEX, track(2).id()), "Bea lost hers");
        loaded.remove(BEA, track(2).id());
        helper.assertTrue(loaded.find(track(2).id()) == null, "still there");
        for (int i = 10; loaded.tracks(ALEX).size() < MusicLibrary.MAX_SONGS; i++) {
            helper.assertTrue(loaded.add(ALEX, new Song(track(i), 1)), "full too early");
        }
        helper.assertTrue(!loaded.add(ALEX, new Song(track(9999), 1)), "no limit");
        helper.assertTrue(loaded.add(ALEX, new Song(track(1), 100)), "a known song cannot be added again");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void filesComeBackInParts(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        byte[] file = new byte[MusicFiles.PART * 2 + 77];
        new Random(5).nextBytes(file);
        String id = MusicFiles.hash(file);
        helper.assertTrue(Track.isHash(id) && !Track.isHash("../" + id.substring(3)) && !Track.isHash("minecraft:cat"), "wrong ids");
        MusicFiles.write(MusicFiles.file(server, id), file);
        helper.assertTrue(MusicFiles.size(server, id) == file.length && MusicFiles.parts(file.length) == 3, "wrong size");
        ByteBuf whole = Unpooled.buffer();
        for (int part = 0; part < 3; part++) {
            whole.writeBytes(MusicFiles.read(server, id, part));
        }
        byte[] read = new byte[whole.readableBytes()];
        whole.readBytes(read);
        helper.assertTrue(MusicFiles.hash(read).equals(id), "not the same file");
        helper.assertTrue(MusicFiles.read(server, id, 3).length == 0 && MusicFiles.read(server, id, -1).length == 0
                && MusicFiles.read(server, id, Integer.MAX_VALUE).length == 0, "reads past the end");
        MusicFiles.delete(server, id);
        helper.assertTrue(MusicFiles.size(server, id) == 0 && MusicFiles.read(server, id, 0).length == 0, "not deleted");
        helper.succeed();
    }
}
