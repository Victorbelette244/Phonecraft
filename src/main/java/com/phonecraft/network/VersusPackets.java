package com.phonecraft.network;

import com.phonecraft.PhoneCraft;
import com.phonecraft.data.PhoneStorage;
import com.phonecraft.network.Packets.PhonePacket;
import com.phonecraft.versus.Ending;
import com.phonecraft.versus.GameKind;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ByIdMap;

/** The packets of the Versus app. */
public final class VersusPackets {
    private static final StreamCodec<ByteBuf, String> NUMBER = ByteBufCodecs.stringUtf8(16);
    private static final StreamCodec<ByteBuf, Ending> ENDING = ByteBufCodecs.idMapper(
            ByIdMap.continuous(Ending::ordinal, Ending.values(), ByIdMap.OutOfBoundsStrategy.ZERO), Ending::ordinal);
    private static final StreamCodec<ByteBuf, List<Integer>> MOVES = ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list());

    private VersusPackets() {}

    /** Asks for the games of a phone. */
    public record OpenMatches(String number) implements PhonePacket {
        public static final Type<OpenMatches> TYPE = new Type<>(PhoneCraft.id("open_matches"));
        static final StreamCodec<ByteBuf, OpenMatches> CODEC = StreamCodec.composite(NUMBER, OpenMatches::number, OpenMatches::new);

        @Override
        public Type<OpenMatches> type() {
            return TYPE;
        }
    }

    /** Invites another number to a game, or accepts the same invitation from there. */
    public record Challenge(String number, String peer, GameKind game) implements PhonePacket {
        public static final Type<Challenge> TYPE = new Type<>(PhoneCraft.id("challenge"));
        static final StreamCodec<ByteBuf, Challenge> CODEC = StreamCodec.composite(
                NUMBER, Challenge::number,
                NUMBER, Challenge::peer,
                GameKind.STREAM_CODEC, Challenge::game,
                Challenge::new);

        @Override
        public Type<Challenge> type() {
            return TYPE;
        }
    }

    /** Does something with a game. The value is the move, or how many moves were made before for a draw. */
    public record UseMatch(String number, UUID match, Action action, int value) implements PhonePacket {
        /** DRAW offers one, or accepts it if the other side has. REMOVE also declines or withdraws an invitation. */
        public enum Action { ACCEPT, REMOVE, MOVE, RESIGN, DRAW }

        public static final Type<UseMatch> TYPE = new Type<>(PhoneCraft.id("use_match"));
        static final StreamCodec<ByteBuf, UseMatch> CODEC = StreamCodec.composite(
                NUMBER, UseMatch::number,
                UUIDUtil.STREAM_CODEC, UseMatch::match,
                ByteBufCodecs.idMapper(ByIdMap.continuous(Action::ordinal, Action.values(), ByIdMap.OutOfBoundsStrategy.ZERO), Action::ordinal), UseMatch::action,
                ByteBufCodecs.VAR_INT, UseMatch::value,
                UseMatch::new);

        @Override
        public Type<UseMatch> type() {
            return TYPE;
        }
    }

    /** A game as one of the two phones sees it. Before it is accepted, side 0 is the one that invites. */
    public record MatchInfo(UUID id, GameKind game, String peer, int side, boolean accepted, List<Integer> moves, Ending ending, int winner,
            boolean ownOffer, boolean otherOffer) {
        static final StreamCodec<ByteBuf, MatchInfo> CODEC = StreamCodec.of((buffer, info) -> {
            UUIDUtil.STREAM_CODEC.encode(buffer, info.id);
            GameKind.STREAM_CODEC.encode(buffer, info.game);
            NUMBER.encode(buffer, info.peer);
            buffer.writeByte(info.side);
            buffer.writeBoolean(info.accepted);
            MOVES.encode(buffer, info.moves);
            ENDING.encode(buffer, info.ending);
            buffer.writeByte(info.winner);
            buffer.writeBoolean(info.ownOffer);
            buffer.writeBoolean(info.otherOffer);
        }, buffer -> new MatchInfo(UUIDUtil.STREAM_CODEC.decode(buffer), GameKind.STREAM_CODEC.decode(buffer), NUMBER.decode(buffer), buffer.readByte(),
                buffer.readBoolean(), MOVES.decode(buffer), ENDING.decode(buffer), buffer.readByte(), buffer.readBoolean(), buffer.readBoolean()));

        public boolean isOver() {
            return ending != Ending.NONE;
        }
    }

    /**
     * What just happened in a game, for a notification. The name is what this phone calls
     * the number of the other one, or empty. A phone without the app also hears of invitations.
     */
    public record News(UUID match, Kind kind, String number, String name, boolean hasApp) {
        public enum Kind { INVITED, ACCEPTED, DECLINED, MOVED, DRAW_OFFERED, OVER }

        static final StreamCodec<ByteBuf, News> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, News::match,
                ByteBufCodecs.idMapper(ByIdMap.continuous(Kind::ordinal, Kind.values(), ByIdMap.OutOfBoundsStrategy.ZERO), Kind::ordinal), News::kind,
                NUMBER, News::number,
                ByteBufCodecs.stringUtf8(PhoneStorage.MAX_NAME), News::name,
                ByteBufCodecs.BOOL, News::hasApp,
                News::new);
    }

    /** All games of a phone. */
    public record Matches(String number, List<MatchInfo> matches, Optional<News> news) implements PhonePacket {
        public static final Type<Matches> TYPE = new Type<>(PhoneCraft.id("matches"));
        static final StreamCodec<ByteBuf, Matches> CODEC = StreamCodec.composite(
                NUMBER, Matches::number,
                MatchInfo.CODEC.apply(ByteBufCodecs.list()), Matches::matches,
                ByteBufCodecs.optional(News.CODEC), Matches::news,
                Matches::new);

        @Override
        public Type<Matches> type() {
            return TYPE;
        }
    }
}
