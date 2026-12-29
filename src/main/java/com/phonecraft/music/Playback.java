package com.phonecraft.music;

import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ByIdMap;

/**
 * What a phone or television plays: the queue, the place in it, and how it goes on. The position is in milliseconds, and below
 * zero just before a track starts. A seed other than zero shuffles the queue, always in the same order for the same seed.
 */
public record Playback(List<Track> queue, int index, int position, boolean playing, int volume, Repeat repeat, int shuffle) {
    public static final int MAX_QUEUE = 250;
    public static final int MAX_VOLUME = 10;
    /** With more than this heard, going back starts the same track again. */
    private static final int RESTART_AFTER = 3000;

    public enum Repeat {
        OFF, ALL, ONE;

        Repeat next() {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    /** What the buttons do. PLAY and STOP are about the queue, and so not for {@link #apply}. */
    public enum Action {
        PLAY, STOP, TOGGLE, SEEK, NEXT, PREVIOUS, VOLUME, REPEAT, SHUFFLE;

        public static final StreamCodec<ByteBuf, Action> STREAM_CODEC =
                ByteBufCodecs.idMapper(ByIdMap.continuous(Action::ordinal, values(), ByIdMap.OutOfBoundsStrategy.ZERO), Action::ordinal);
    }

    /** Nothing to play. */
    public static final Playback NONE = new Playback(List.of(), 0, 0, false, 0, Repeat.OFF, 0);

    private static final StreamCodec<ByteBuf, List<Track>> QUEUE = Track.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_QUEUE));
    private static final StreamCodec<ByteBuf, Repeat> REPEAT =
            ByteBufCodecs.idMapper(ByIdMap.continuous(Repeat::ordinal, Repeat.values(), ByIdMap.OutOfBoundsStrategy.ZERO), Repeat::ordinal);
    public static final StreamCodec<ByteBuf, Playback> STREAM_CODEC = StreamCodec.of((buffer, playback) -> {
        QUEUE.encode(buffer, playback.queue);
        ByteBufCodecs.VAR_INT.encode(buffer, playback.index);
        ByteBufCodecs.INT.encode(buffer, playback.position);
        ByteBufCodecs.BOOL.encode(buffer, playback.playing);
        ByteBufCodecs.VAR_INT.encode(buffer, playback.volume);
        REPEAT.encode(buffer, playback.repeat);
        ByteBufCodecs.INT.encode(buffer, playback.shuffle);
    }, buffer -> new Playback(QUEUE.decode(buffer), ByteBufCodecs.VAR_INT.decode(buffer), ByteBufCodecs.INT.decode(buffer),
            ByteBufCodecs.BOOL.decode(buffer), ByteBufCodecs.VAR_INT.decode(buffer), REPEAT.decode(buffer), ByteBufCodecs.INT.decode(buffer)));

    public Playback {
        index = queue.isEmpty() ? 0 : Math.clamp(index, 0, queue.size() - 1);
        volume = Math.clamp(volume, 0, MAX_VOLUME);
    }

    /** Starts another queue. Volume, repeat and shuffle stay as they were. */
    public Playback play(List<Track> tracks, int first) {
        return new Playback(tracks, first, 0, !tracks.isEmpty(), volume, repeat, shuffle);
    }

    /** The track that plays or waits, or null. */
    public Track track() {
        return queue.isEmpty() ? null : queue.get(index);
    }

    /** The track that comes after this one by itself, or null. */
    public Track upcoming() {
        int next = after(1);
        return repeat == Repeat.ONE || queue.isEmpty() ? track() : next < 0 ? null : queue.get(next);
    }

    public Playback at(int newPosition) {
        return new Playback(queue, index, newPosition, playing, volume, repeat, shuffle);
    }

    private Playback go(int newIndex, boolean on) {
        return new Playback(queue, newIndex, 0, on, volume, repeat, shuffle);
    }

    public Playback pause() {
        return new Playback(queue, index, position, false, volume, repeat, shuffle);
    }

    public Playback withVolume(int newVolume) {
        return new Playback(queue, index, position, playing, newVolume, repeat, shuffle);
    }

    public Playback apply(Action action, int value) {
        if (queue.isEmpty()) {
            return this;
        }
        return switch (action) {
            case PLAY, STOP -> this;
            case TOGGLE -> new Playback(queue, index, position, !playing, volume, repeat, shuffle);
            case SEEK -> at(Math.clamp(value, 0, Math.max(0, track().millis() - 1)));
            case NEXT -> go(orWrapped(1), true);
            case PREVIOUS -> position > RESTART_AFTER ? at(0) : go(orWrapped(-1), true);
            case VOLUME -> withVolume(value);
            case REPEAT -> new Playback(queue, index, position, playing, volume, repeat.next(), shuffle);
            case SHUFFLE -> new Playback(queue, index, position, playing, volume, repeat, value);
        };
    }

    /** Lets time pass, and goes on to the next track at the end of this one. At the end of the queue it stops at its start. */
    public Playback advance(int millis) {
        if (!playing || queue.isEmpty()) {
            return this;
        }
        if (position + millis < track().millis()) {
            return at(position + millis);
        }
        if (repeat == Repeat.ONE) {
            return at(0);
        }
        int next = after(1);
        return next >= 0 ? go(next, true) : go(order().getFirst(), false);
    }

    /** The place in the queue some steps on in the order of playing, or -1 past an end when that does not repeat. */
    private int after(int steps) {
        if (queue.isEmpty()) {
            return -1;
        }
        List<Integer> order = order();
        int place = order.indexOf(index) + steps;
        return place >= 0 && place < order.size() ? order.get(place)
                : repeat == Repeat.OFF ? -1 : order.get(Math.floorMod(place, order.size()));
    }

    /** The same for the buttons, which always go round. */
    private int orWrapped(int steps) {
        List<Integer> order = order();
        return order.get(Math.floorMod(order.indexOf(index) + steps, order.size()));
    }

    private List<Integer> order() {
        List<Integer> order = new ArrayList<>(IntStream.range(0, queue.size()).boxed().toList());
        if (shuffle != 0) {
            Collections.shuffle(order, new Random(shuffle));
        }
        return order;
    }
}
