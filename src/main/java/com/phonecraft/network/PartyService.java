package com.phonecraft.network;

import com.phonecraft.game.party.PartyGame;
import com.phonecraft.game.party.PartyLine;
import com.phonecraft.network.PartyPackets.Member;
import com.phonecraft.network.PartyPackets.PartyInfo;
import com.phonecraft.network.PartyPackets.PartyState;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/**
 * Parties: players who are in one 3D game together. The games run on the players' own computers, and the server passes on what
 * they tell each other. It arrives on threads of the network, so everything here waits for its turn, which also keeps one order for all.
 */
public final class PartyService {
    private static final int MAX_LISTED = 8;
    private static final int TICKS_BETWEEN_INVITATIONS = 20;
    private static final int MAX_MESSAGES_PER_SECOND = 200;
    private static final int MAX_BYTES_PER_SECOND = 250_000;

    private static final class Seat {
        final int index;
        final String number;
        final ServerPlayer player;
        long second;
        int messages;
        int bytes;

        Seat(int index, String number, ServerPlayer player) {
            this.index = index;
            this.number = number;
            this.player = player;
        }

        boolean isOf(ServerPlayer other, String otherNumber) {
            return number.equals(otherNumber) && player.getUUID().equals(other.getUUID());
        }

        boolean maySay(int length) {
            long now = System.nanoTime() / 1_000_000_000;
            if (now != second) {
                second = now;
                messages = 0;
                bytes = 0;
            }
            bytes += length;
            return ++messages <= MAX_MESSAGES_PER_SECOND && bytes <= MAX_BYTES_PER_SECOND;
        }
    }

    private static final class Party {
        final int id;
        final PartyGame game;
        final boolean open;
        final List<Seat> seats = new ArrayList<>();
        final Set<UUID> invited = new HashSet<>();
        final Set<UUID> sentAway = new HashSet<>();
        int host;

        Party(int id, PartyGame game, boolean open) {
            this.id = id;
            this.game = game;
            this.open = open;
        }

        Seat seat(int index) {
            return seats.stream().filter(seat -> seat.index == index).findFirst().orElse(null);
        }

        String hostName() {
            return seat(host).player.getGameProfile().getName();
        }

        boolean isFor(ServerPlayer player) {
            return !sentAway.contains(player.getUUID()) && (open || invited.contains(player.getUUID()));
        }
    }

    private static final List<Party> PARTIES = new ArrayList<>();
    private static int lastId;

    private PartyService() {}

    private static Party partyOf(ServerPlayer player, String number) {
        return PARTIES.stream().filter(party -> party.seats.stream().anyMatch(seat -> seat.isOf(player, number))).findFirst().orElse(null);
    }

    private static Seat seatOf(Party party, ServerPlayer player, String number) {
        return party.seats.stream().filter(seat -> seat.isOf(player, number)).findFirst().orElseThrow();
    }

    private static void sendOut(ServerPlayer player, String number, String news) {
        PhoneService.send(player, new PartyState(number, 0, 0, 0, List.of(), news));
    }

    private static void tellAll(Party party) {
        List<Member> members = party.seats.stream().map(seat -> new Member(seat.index, seat.player.getUUID(), seat.player.getGameProfile().getName())).toList();
        party.seats.forEach(seat -> PhoneService.send(seat.player, new PartyState(seat.number, party.id, seat.index, party.host, members, "")));
    }

    private static void sit(Party party, ServerPlayer player, String number) {
        int index = 0;
        while (party.seat(index) != null) {
            index++;
        }
        party.seats.add(new Seat(index, number, player));
        tellAll(party);
    }

    private static void remove(Party party, Seat seat) {
        party.seats.remove(seat);
        if (party.seats.isEmpty() || party.game.needsHost && seat.index == party.host) {
            PARTIES.remove(party);
            party.seats.forEach(other -> sendOut(other.player, other.number, "host_left"));
            return;
        }
        if (seat.index == party.host) {
            party.host = party.seats.getFirst().index;
        }
        tellAll(party);
    }

    static synchronized void open(ServerPlayer player, PartyPackets.OpenParties packet) {
        PhoneService.send(player, new PartyPackets.Parties(packet.number(), PARTIES.stream().filter(party -> party.game == packet.game() && party.isFor(player))
                .sorted((a, b) -> Boolean.compare(b.invited.contains(player.getUUID()), a.invited.contains(player.getUUID()))).limit(MAX_LISTED)
                .map(party -> new PartyInfo(party.id, party.hostName(), party.seats.size(), party.invited.contains(player.getUUID()))).toList()));
    }

    static synchronized void start(ServerPlayer player, PartyPackets.StartParty packet) {
        leave(player, packet.number());
        Party party = new Party(++lastId, packet.game(), packet.open());
        PARTIES.add(party);
        sit(party, player, packet.number());
    }

    static synchronized void join(ServerPlayer player, PartyPackets.JoinParty packet) {
        Party party = PARTIES.stream().filter(each -> each.id == packet.party() && each.game == packet.game()).findFirst().orElse(null);
        if (party != null && party == partyOf(player, packet.number())) {
            return;
        }
        leave(player, packet.number());
        if (party == null || !PARTIES.contains(party) || !party.isFor(player)) {
            sendOut(player, packet.number(), "gone");
        } else if (party.seats.size() >= PartyLine.MAX_PLAYERS) {
            sendOut(player, packet.number(), "full");
        } else {
            sit(party, player, packet.number());
        }
    }

    static synchronized void invite(ServerPlayer player, PartyPackets.InvitePlayer packet) {
        Party party = partyOf(player, packet.number());
        ServerPlayer other = player.server.getPlayerList().getPlayer(packet.player());
        if (party == null || other == null || other == player) {
            return;
        }
        if (PhoneService.tooSoon(player, TICKS_BETWEEN_INVITATIONS)) {
            PhoneService.notice(player, "phonecraft.notice.too_fast");
            return;
        }
        // Whom the host has sent away, only the host can bring back.
        if (seatOf(party, player, packet.number()).index == party.host) {
            party.sentAway.remove(other.getUUID());
        }
        if (!party.sentAway.contains(other.getUUID())) {
            party.invited.add(other.getUUID());
            PhoneService.send(other, new PartyPackets.Invitation(party.game, player.getGameProfile().getName()));
        }
    }

    private static void leave(ServerPlayer player, String number) {
        Party party = partyOf(player, number);
        if (party != null) {
            remove(party, seatOf(party, player, number));
        }
    }

    /** Someone who no longer has the device must be able to leave too, so this checks nothing but the seat. */
    static synchronized void leave(ServerPlayer player, PartyPackets.LeaveParty packet) {
        Party party = partyOf(player, packet.number());
        if (party == null) {
            return;
        }
        Seat own = seatOf(party, player, packet.number());
        if (packet.member() == own.index) {
            remove(party, own);
            sendOut(player, packet.number(), "");
            return;
        }
        Seat other = party.seat(packet.member());
        if (own.index == party.host && other != null) {
            party.sentAway.add(other.player.getUUID());
            party.invited.remove(other.player.getUUID());
            remove(party, other);
            sendOut(other.player, other.number, "sent_away");
        }
    }

    /** Called on a thread of the network. */
    static synchronized void say(ServerPlayer player, PartyPackets.Say packet) {
        Party party = partyOf(player, packet.number());
        if (party == null) {
            return;
        }
        Seat own = seatOf(party, player, packet.number());
        if (!own.maySay(packet.data().length)) {
            return;
        }
        for (Seat seat : party.seats) {
            if (packet.to() == PartyLine.ALL || packet.to() == PartyLine.OTHERS && seat != own || packet.to() == seat.index) {
                PhoneService.send(seat.player, new PartyPackets.Heard(seat.number, own.index, packet.data()));
            }
        }
    }

    public static synchronized void onLeave(PlayerEvent.PlayerLoggedOutEvent event) {
        for (Party party : List.copyOf(PARTIES)) {
            for (Seat seat : List.copyOf(party.seats)) {
                if (party.seats.contains(seat) && seat.player.getUUID().equals(event.getEntity().getUUID())) {
                    remove(party, seat);
                }
            }
        }
    }

    public static synchronized void onServerStopped(ServerStoppedEvent event) {
        PARTIES.clear();
    }
}
