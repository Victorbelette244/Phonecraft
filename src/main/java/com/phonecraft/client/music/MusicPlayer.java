package com.phonecraft.client.music;

import com.phonecraft.client.ClientConfig;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.Device;
import com.phonecraft.client.call.Calls;
import com.phonecraft.music.Playback;
import com.phonecraft.music.Playback.Action;
import com.phonecraft.music.Track;
import com.phonecraft.network.MusicPackets;
import com.phonecraft.tv.ScreenBlockEntity;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.SelectMusicEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The music that this player hears: that of the phone they carry, which goes on when it is put away, and that of the televisions
 * around them.
 */
public final class MusicPlayer {
    /** The next track is loaded this long before the end. */
    private static final int LOAD_AHEAD = 20_000;
    /** How much of the music is left during a call. */
    private static final float DURING_CALL = 0.15F;
    /** An item can be nowhere for a moment while it is moved. */
    private static final int TICKS_BEFORE_LOST = 40;

    private static final class Station {
        Playback playback;
        /** Null for a phone. */
        BlockPos pos;
    }

    /** The songs that each device shows. */
    private static final Map<String, MusicPackets.Songs> SONGS = new HashMap<>();
    private static final Map<String, Station> TVS = new HashMap<>();
    private static Station phone;
    private static String phoneNumber = "";
    private static int ticksLost;
    /** How many tracks in a row could not be played. */
    private static int failures;
    private static long lastTick;

    private MusicPlayer() {}

    public static void register(IEventBus bus) {
        // The game's own background music makes room.
        bus.addListener((SelectMusicEvent event) -> {
            if (isAnythingHeard()) {
                event.overrideMusic(null);
            }
        });
    }

    private static boolean isAnythingHeard() {
        return phone != null && phone.playback.playing()
                || TVS.values().stream().anyMatch(tv -> tv.playback.playing() && hearing(tv) > 0.1F);
    }

    // The songs of the player

    /** Opens the songs of the player who uses the device. */
    public static void openSongs() {
        SONGS.remove(Device.current().numberInUse());
        boolean byOther = Device.current().isUsedByOther();
        ClientPhone.send(number -> new MusicPackets.OpenMusic(number, byOther));
    }

    /** The songs that the device in use shows, or null while they load. */
    public static MusicPackets.Songs songs() {
        return SONGS.get(Device.current().numberInUse());
    }

    public static void remove(Track track) {
        boolean byOther = Device.current().isUsedByOther();
        ClientPhone.send(number -> new MusicPackets.RemoveSong(number, byOther, track.id()));
    }

    // The player of the device in use

    public static Playback playback() {
        return playback(Device.current());
    }

    private static Playback playback(Device device) {
        String number = device.numberInUse();
        if (device.isTv()) {
            return TVS.containsKey(number) ? TVS.get(number).playback : Playback.NONE;
        }
        return phone != null && phoneNumber.equals(number) ? phone.playback : Playback.NONE.withVolume(ClientConfig.MUSIC_VOLUME.get());
    }

    public static void play(List<Track> tracks, int index) {
        failures = 0;
        int from = Math.clamp(index - Playback.MAX_QUEUE / 2, 0, Math.max(0, tracks.size() - Playback.MAX_QUEUE));
        List<Track> queue = List.copyOf(tracks.subList(from, Math.min(tracks.size(), from + Playback.MAX_QUEUE)));
        if (Device.current().isTv()) {
            ClientPhone.send(number -> new MusicPackets.UseMusic(number, Action.PLAY, queue.stream().map(Track::id).toList(), index - from));
            return;
        }
        Station station = new Station();
        station.playback = playback().play(queue, index - from);
        phone = station;
        phoneNumber = Device.current().numberInUse();
    }

    public static void use(Action action, int value) {
        failures = 0;
        if (Device.current().isTv()) {
            ClientPhone.send(number -> new MusicPackets.UseMusic(number, action, List.of(), value));
        } else if (phone != null && phoneNumber.equals(Device.current().numberInUse())) {
            if (action == Action.STOP) {
                stopPhone();
                return;
            }
            phone.playback = phone.playback.apply(action, value);
        }
        if (action == Action.VOLUME && !Device.current().isTv()) {
            ClientConfig.setMusicVolume(Math.clamp(value, 0, Playback.MAX_VOLUME));
        }
    }

    /** Shuffles in an order of its own every time, or stops that. */
    public static void shuffle() {
        use(Action.SHUFFLE, playback().shuffle() != 0 ? 0 : ThreadLocalRandom.current().nextInt(1, Integer.MAX_VALUE));
    }

    private static void stopPhone() {
        MusicSpeaker.stop(phoneNumber);
        phone = null;
        ticksLost = 0;
    }

    // Every tick

    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        long now = Util.getMillis();
        int millis = minecraft.isPaused() ? 0 : (int) Math.min(now - lastTick, Integer.MAX_VALUE);
        lastTick = now;
        if (minecraft.level == null || minecraft.player == null) {
            return;
        }
        if (phone != null) {
            boolean carried = !ClientPhone.carried(phoneNumber).isEmpty();
            ticksLost = carried ? 0 : ticksLost + 1;
            if (ticksLost > TICKS_BEFORE_LOST) {
                stopPhone();
            } else {
                tickPhone(millis);
            }
        }
        TVS.forEach((number, tv) -> {
            // The server says when the next track starts.
            Playback playback = tv.playback;
            if (playback.playing()) {
                tv.playback = playback.at(Math.min(playback.position() + millis, playback.track().millis()));
            }
            sound(number, tv, hearing(tv));
        });
    }

    private static void tickPhone(int millis) {
        Track track = phone.playback.track();
        if (track == null) {
            stopPhone();
            return;
        }
        if (track.id().equals(MusicSpeaker.broken(phoneNumber))) {
            MusicFetcher.markGone(track.id());
        }
        if (MusicFetcher.isGone(track) && phone.playback.playing()) {
            ClientPhone.showNotice(Component.translatable("phonecraft.music.cannot_play", MusicDiscs.title(track)));
            boolean goesOn = ++failures < phone.playback.queue().size();
            phone.playback = goesOn ? phone.playback.apply(Action.NEXT, 0) : phone.playback.pause();
            return;
        }
        // It waits for the file to load.
        if (MusicFetcher.get(track) != null) {
            phone.playback = phone.playback.advance(millis);
            if (phone.playback.position() > 1000) {
                failures = 0;
            }
        }
        sound(phoneNumber, phone, 1);
    }

    private static void sound(String number, Station station, float hearing) {
        Playback playback = station.playback;
        Track track = playback.track();
        byte[] file = track == null || MusicFetcher.isGone(track) ? null : MusicFetcher.get(track);
        if (track != null && playback.upcoming() != null && track.millis() - playback.position() < LOAD_AHEAD) {
            MusicFetcher.get(playback.upcoming());
        }
        if (file == null || track.id().equals(MusicSpeaker.broken(number)) && station.pos != null) {
            MusicSpeaker.stop(number);
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        float volume = (float) playback.volume() / Playback.MAX_VOLUME;
        // Loudness is not heard in proportion.
        float gain = volume * volume * hearing * (Calls.isInCall() ? DURING_CALL : 1)
                * minecraft.options.getSoundSourceVolume(SoundSource.RECORDS) * minecraft.options.getSoundSourceVolume(SoundSource.MASTER);
        MusicSpeaker.play(number, new MusicSpeaker.Wanted(track.id(), file, playback.position(), Util.getMillis(),
                playback.playing() && !minecraft.isPaused(), gain));
    }

    /** How well the player hears a television, from 0 to 1. */
    private static float hearing(Station tv) {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level != null && minecraft.player != null && minecraft.level.getBlockEntity(tv.pos) instanceof ScreenBlockEntity screen
                ? (float) Math.clamp(1 - screen.distance(minecraft.player) / screen.range(), 0, 1) : 0;
    }

    // Packets from the server

    public static void receive(MusicPackets.Songs packet) {
        SONGS.put(packet.number(), packet);
    }

    public static void receive(MusicPackets.TvMusic packet) {
        if (packet.playback().queue().isEmpty()) {
            TVS.remove(packet.number());
            MusicSpeaker.stop(packet.number());
            return;
        }
        Station tv = new Station();
        tv.playback = packet.playback();
        tv.pos = packet.pos();
        TVS.put(packet.number(), tv);
    }

    public static void clear() {
        if (phone != null) {
            stopPhone();
        }
        TVS.keySet().forEach(MusicSpeaker::stop);
        TVS.clear();
        SONGS.clear();
        MusicFetcher.clear();
        MusicImporter.clear();
    }
}
