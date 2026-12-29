package com.phonecraft.network;

import com.phonecraft.PhoneCraft;
import com.phonecraft.data.MusicFiles;
import com.phonecraft.data.MusicLibrary;
import com.phonecraft.music.Playback;
import com.phonecraft.music.Track;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** The packets of the Music app. */
public final class MusicPackets {
    private static final StreamCodec<ByteBuf, String> NUMBER = ByteBufCodecs.stringUtf8(16);
    private static final StreamCodec<ByteBuf, String> ID = ByteBufCodecs.stringUtf8(Track.MAX_ID);
    private static final StreamCodec<ByteBuf, byte[]> PART = ByteBufCodecs.byteArray(MusicFiles.PART);

    private MusicPackets() {}

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String name) {
        return new CustomPacketPayload.Type<>(PhoneCraft.id(name));
    }

    // From the client to the server

    /** Asks for the songs of the player who uses the device. By other means that it is not the player whose game runs it. */
    public record OpenMusic(String number, boolean byOther) implements Packets.PhonePacket {
        public static final Type<OpenMusic> TYPE = MusicPackets.type("open_music");
        static final StreamCodec<ByteBuf, OpenMusic> CODEC = StreamCodec.composite(
                NUMBER, OpenMusic::number,
                ByteBufCodecs.BOOL, OpenMusic::byOther,
                OpenMusic::new);

        @Override
        public Type<OpenMusic> type() {
            return TYPE;
        }
    }

    public record RemoveSong(String number, boolean byOther, String id) implements Packets.PhonePacket {
        public static final Type<RemoveSong> TYPE = MusicPackets.type("remove_song");
        static final StreamCodec<ByteBuf, RemoveSong> CODEC = StreamCodec.composite(
                NUMBER, RemoveSong::number,
                ByteBufCodecs.BOOL, RemoveSong::byOther,
                ID, RemoveSong::id,
                RemoveSong::new);

        @Override
        public Type<RemoveSong> type() {
            return TYPE;
        }
    }

    /** Presses a button of the player on a television. The queue is only for PLAY, and the value is its first place then. */
    public record UseMusic(String number, Playback.Action action, List<String> queue, int value) implements Packets.PhonePacket {
        public static final Type<UseMusic> TYPE = MusicPackets.type("use_music");
        static final StreamCodec<ByteBuf, UseMusic> CODEC = StreamCodec.composite(
                NUMBER, UseMusic::number,
                Playback.Action.STREAM_CODEC, UseMusic::action,
                ID.apply(ByteBufCodecs.list(Playback.MAX_QUEUE)), UseMusic::queue,
                ByteBufCodecs.INT, UseMusic::value,
                UseMusic::new);

        @Override
        public Type<UseMusic> type() {
            return TYPE;
        }
    }

    /** Wants to add a song to the player's own library. Its file has this many bytes. */
    public record AddSong(Track track, int size) implements CustomPacketPayload {
        public static final Type<AddSong> TYPE = MusicPackets.type("add_song");
        static final StreamCodec<ByteBuf, AddSong> CODEC = StreamCodec.composite(
                Track.STREAM_CODEC, AddSong::track,
                ByteBufCodecs.VAR_INT, AddSong::size,
                AddSong::new);

        @Override
        public Type<AddSong> type() {
            return TYPE;
        }
    }

    /** Asks for a part of the file of a song. */
    public record LoadSong(String id, int part) implements CustomPacketPayload {
        public static final Type<LoadSong> TYPE = MusicPackets.type("load_song");
        static final StreamCodec<ByteBuf, LoadSong> CODEC = StreamCodec.composite(
                ID, LoadSong::id,
                ByteBufCodecs.VAR_INT, LoadSong::part,
                LoadSong::new);

        @Override
        public Type<LoadSong> type() {
            return TYPE;
        }
    }

    // Both ways

    /** A part of the file of a song, and the size of the whole file, which is 0 if it is gone. */
    public record SongPart(String id, int part, int size, byte[] data) implements CustomPacketPayload {
        public static final Type<SongPart> TYPE = MusicPackets.type("song_part");
        static final StreamCodec<ByteBuf, SongPart> CODEC = StreamCodec.composite(
                ID, SongPart::id,
                ByteBufCodecs.VAR_INT, SongPart::part,
                ByteBufCodecs.VAR_INT, SongPart::size,
                PART, SongPart::data,
                SongPart::new);

        @Override
        public Type<SongPart> type() {
            return TYPE;
        }
    }

    // From the server to the client

    /**
     * The songs that a device shows, the last added first. The owner is empty when it shows none. A song to add can have as many
     * megabytes as this says, and with 0 nobody can add any.
     */
    public record Songs(String number, String owner, boolean yours, int maxMegabytes, List<Track> songs) implements Packets.PhonePacket {
        public static final Type<Songs> TYPE = MusicPackets.type("songs");
        static final StreamCodec<ByteBuf, Songs> CODEC = StreamCodec.composite(
                NUMBER, Songs::number,
                ByteBufCodecs.stringUtf8(16), Songs::owner,
                ByteBufCodecs.BOOL, Songs::yours,
                ByteBufCodecs.VAR_INT, Songs::maxMegabytes,
                Track.STREAM_CODEC.apply(ByteBufCodecs.list(MusicLibrary.MAX_SONGS)), Songs::songs,
                Songs::new);

        @Override
        public Type<Songs> type() {
            return TYPE;
        }
    }

    /** The server takes the parts of a file before this one. With 0 it is done with the file. The problem is empty if all is well. */
    public record WantSong(String id, int before, String problem) implements CustomPacketPayload {
        public static final Type<WantSong> TYPE = MusicPackets.type("want_song");
        static final StreamCodec<ByteBuf, WantSong> CODEC = StreamCodec.composite(
                ID, WantSong::id,
                ByteBufCodecs.VAR_INT, WantSong::before,
                ByteBufCodecs.stringUtf8(64), WantSong::problem,
                WantSong::new);

        @Override
        public Type<WantSong> type() {
            return TYPE;
        }
    }

    /** What a television nearby plays now. */
    public record TvMusic(String number, BlockPos pos, Playback playback) implements CustomPacketPayload {
        public static final Type<TvMusic> TYPE = MusicPackets.type("tv_music");
        static final StreamCodec<ByteBuf, TvMusic> CODEC = StreamCodec.composite(
                NUMBER, TvMusic::number,
                BlockPos.STREAM_CODEC, TvMusic::pos,
                Playback.STREAM_CODEC, TvMusic::playback,
                TvMusic::new);

        @Override
        public Type<TvMusic> type() {
            return TYPE;
        }
    }
}
