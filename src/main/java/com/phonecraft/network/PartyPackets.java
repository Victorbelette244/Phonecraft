package com.phonecraft.network;

import com.phonecraft.PhoneCraft;
import com.phonecraft.game.party.PartyGame;
import com.phonecraft.game.party.PartyLine;
import com.phonecraft.network.Packets.PhonePacket;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** The packets of 3D games that several players are in. */
public final class PartyPackets {
    private static final StreamCodec<ByteBuf, String> NUMBER = ByteBufCodecs.stringUtf8(16);
    private static final StreamCodec<ByteBuf, String> NAME = ByteBufCodecs.stringUtf8(64);
    private static final StreamCodec<ByteBuf, byte[]> DATA = ByteBufCodecs.byteArray(PartyLine.MAX_BYTES);

    private PartyPackets() {}

    /** Asks which parties a player could join. */
    public record OpenParties(String number, PartyGame game) implements PhonePacket {
        public static final Type<OpenParties> TYPE = new Type<>(PhoneCraft.id("open_parties"));
        static final StreamCodec<ByteBuf, OpenParties> CODEC = StreamCodec.composite(
                NUMBER, OpenParties::number, PartyGame.STREAM_CODEC, OpenParties::game, OpenParties::new);

        @Override
        public Type<OpenParties> type() {
            return TYPE;
        }
    }

    /** Starts a party, for everyone on the server or only for those who get an invitation. */
    public record StartParty(String number, PartyGame game, boolean open) implements PhonePacket {
        public static final Type<StartParty> TYPE = new Type<>(PhoneCraft.id("start_party"));
        static final StreamCodec<ByteBuf, StartParty> CODEC = StreamCodec.composite(
                NUMBER, StartParty::number, PartyGame.STREAM_CODEC, StartParty::game, ByteBufCodecs.BOOL, StartParty::open, StartParty::new);

        @Override
        public Type<StartParty> type() {
            return TYPE;
        }
    }

    public record JoinParty(String number, PartyGame game, int party) implements PhonePacket {
        public static final Type<JoinParty> TYPE = new Type<>(PhoneCraft.id("join_party"));
        static final StreamCodec<ByteBuf, JoinParty> CODEC = StreamCodec.composite(
                NUMBER, JoinParty::number, PartyGame.STREAM_CODEC, JoinParty::game, ByteBufCodecs.VAR_INT, JoinParty::party, JoinParty::new);

        @Override
        public Type<JoinParty> type() {
            return TYPE;
        }
    }

    public record InvitePlayer(String number, UUID player) implements PhonePacket {
        public static final Type<InvitePlayer> TYPE = new Type<>(PhoneCraft.id("invite_player"));
        static final StreamCodec<ByteBuf, InvitePlayer> CODEC = StreamCodec.composite(
                NUMBER, InvitePlayer::number, UUIDUtil.STREAM_CODEC, InvitePlayer::player, InvitePlayer::new);

        @Override
        public Type<InvitePlayer> type() {
            return TYPE;
        }
    }

    /** Leaves the party. The host can also send away someone else. */
    public record LeaveParty(String number, int member) implements CustomPacketPayload {
        public static final Type<LeaveParty> TYPE = new Type<>(PhoneCraft.id("leave_party"));
        static final StreamCodec<ByteBuf, LeaveParty> CODEC = StreamCodec.composite(
                NUMBER, LeaveParty::number, ByteBufCodecs.VAR_INT, LeaveParty::member, LeaveParty::new);

        @Override
        public Type<LeaveParty> type() {
            return TYPE;
        }
    }

    /** Something of the game for one of the others, or for several, as {@link PartyLine} tells. Only the games know what it means. */
    public record Say(String number, int to, byte[] data) implements CustomPacketPayload {
        public static final Type<Say> TYPE = new Type<>(PhoneCraft.id("party_say"));
        static final StreamCodec<ByteBuf, Say> CODEC = StreamCodec.composite(
                NUMBER, Say::number, ByteBufCodecs.VAR_INT, Say::to, DATA, Say::data, Say::new);

        @Override
        public Type<Say> type() {
            return TYPE;
        }
    }

    public record Heard(String number, int from, byte[] data) implements CustomPacketPayload {
        public static final Type<Heard> TYPE = new Type<>(PhoneCraft.id("party_heard"));
        static final StreamCodec<ByteBuf, Heard> CODEC = StreamCodec.composite(
                NUMBER, Heard::number, ByteBufCodecs.VAR_INT, Heard::from, DATA, Heard::data, Heard::new);

        @Override
        public Type<Heard> type() {
            return TYPE;
        }
    }

    /** A party that a player could join. */
    public record PartyInfo(int id, String host, int players, boolean invited) {
        static final StreamCodec<ByteBuf, PartyInfo> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, PartyInfo::id, NAME, PartyInfo::host, ByteBufCodecs.VAR_INT, PartyInfo::players,
                ByteBufCodecs.BOOL, PartyInfo::invited, PartyInfo::new);
    }

    public record Parties(String number, List<PartyInfo> parties) implements CustomPacketPayload {
        public static final Type<Parties> TYPE = new Type<>(PhoneCraft.id("parties"));
        static final StreamCodec<ByteBuf, Parties> CODEC = StreamCodec.composite(
                NUMBER, Parties::number, PartyInfo.CODEC.apply(ByteBufCodecs.list()), Parties::parties, Parties::new);

        @Override
        public Type<Parties> type() {
            return TYPE;
        }
    }

    public record Member(int index, UUID player, String name) {
        static final StreamCodec<ByteBuf, Member> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Member::index, UUIDUtil.STREAM_CODEC, Member::player, NAME, Member::name, Member::new);
    }

    /** Who is in the party of a device now. With an id of 0 it is in none, and the news says why. */
    public record PartyState(String number, int id, int self, int host, List<Member> members, String news) implements CustomPacketPayload {
        public static final Type<PartyState> TYPE = new Type<>(PhoneCraft.id("party_state"));
        static final StreamCodec<ByteBuf, PartyState> CODEC = StreamCodec.composite(
                NUMBER, PartyState::number, ByteBufCodecs.VAR_INT, PartyState::id, ByteBufCodecs.VAR_INT, PartyState::self,
                ByteBufCodecs.VAR_INT, PartyState::host, Member.CODEC.apply(ByteBufCodecs.list()), PartyState::members, NAME, PartyState::news, PartyState::new);

        @Override
        public Type<PartyState> type() {
            return TYPE;
        }
    }

    /** Someone wants this player in their party. */
    public record Invitation(PartyGame game, String host) implements CustomPacketPayload {
        public static final Type<Invitation> TYPE = new Type<>(PhoneCraft.id("party_invitation"));
        static final StreamCodec<ByteBuf, Invitation> CODEC = StreamCodec.composite(
                PartyGame.STREAM_CODEC, Invitation::game, NAME, Invitation::host, Invitation::new);

        @Override
        public Type<Invitation> type() {
            return TYPE;
        }
    }
}
