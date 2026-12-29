package com.phonecraft.network;

import com.phonecraft.data.PhoneDirectory;
import com.phonecraft.data.PhoneStorage;
import com.phonecraft.network.VersusPackets.MatchInfo;
import com.phonecraft.network.VersusPackets.News;
import com.phonecraft.versus.Board;
import com.phonecraft.versus.Ending;
import com.phonecraft.versus.GameKind;
import com.phonecraft.versus.Match;
import com.phonecraft.versus.MatchBook;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Games between two phones. The server knows the rules and keeps every game, so nobody can cheat, and a game goes on
 * whenever both like, also when they are never online together.
 */
public final class VersusService {
    private static final int TICKS_BETWEEN_INVITES = 20;

    private VersusService() {}

    static void open(ServerPlayer player, VersusPackets.OpenMatches packet) {
        send(player, packet.number());
    }

    static void send(ServerPlayer player, String number) {
        PhoneService.send(player, contents(player.server, number, Optional.empty()));
    }

    private static VersusPackets.Matches contents(MinecraftServer server, String number, Optional<News> news) {
        List<MatchInfo> matches = MatchBook.get(server).of(number).stream().map(match -> new MatchInfo(match.id(), match.game(), match.peer(number),
                match.side(number), match.accepted(), match.moves(), match.ending(), match.winner(), match.drawOffer().equals(number),
                match.drawOffer().equals(match.peer(number)))).toList();
        return new VersusPackets.Matches(number, matches, news);
    }

    /** Shows both phones how things are now, wherever they are, and tells the other one what happened. */
    private static void tell(ServerPlayer player, String number, Match match, News.Kind kind) {
        MinecraftServer server = player.server;
        String peer = match.peer(number);
        CallService.holders(server, number).forEach(holder -> send(holder, number));
        Optional<News> news = Optional.ofNullable(kind).map(what -> new News(match.id(), what, number, PhoneStorage.get(server).contactName(peer, number), hasApp(server, peer)));
        CallService.holders(server, peer).forEach(holder -> PhoneService.send(holder, contents(server, peer, news)));
    }

    private static boolean hasApp(MinecraftServer server, String number) {
        return PhoneStorage.get(server).apps(number).stream().anyMatch(app -> app.hash().equals(StoreService.VERSUS_HASH));
    }

    static void challenge(ServerPlayer player, VersusPackets.Challenge packet) {
        String number = packet.number();
        String peer = packet.peer();
        String problem = peer.equals(number) ? "own_number"
                : !PhoneDirectory.get(player.server).isIssued(peer) ? "unknown_number"
                : PhoneService.tooSoon(player, TICKS_BETWEEN_INVITES) ? "too_fast"
                : challenge(player, number, peer, packet.game());
        if (problem != null) {
            PhoneService.notice(player, "phonecraft.notice." + problem);
        }
    }

    /** Returns what is wrong, or null. */
    private static String challenge(ServerPlayer player, String number, String peer, GameKind game) {
        MatchBook book = MatchBook.get(player.server);
        Match running = book.of(number).stream().filter(match -> match.game() == game && match.isBetween(number, peer) && !match.isOver())
                .findFirst().orElse(null);
        if (running != null) {
            if (running.accepted() || running.first().equals(number)) {
                return "versus_running";
            }
            accept(player, number, running);
            return null;
        }
        if (!book.makeRoom(number)) {
            return "versus_full";
        }
        if (!book.makeRoom(peer)) {
            return "versus_peer_full";
        }
        Match match = Match.invite(game, number, peer);
        book.put(match);
        tell(player, number, match, News.Kind.INVITED);
        PhoneService.notice(player, hasApp(player.server, peer) ? "phonecraft.notice.versus_invited" : "phonecraft.notice.versus_invited_no_app");
        return null;
    }

    private static void accept(ServerPlayer player, String number, Match match) {
        Match accepted = match.accept(player.getRandom().nextBoolean());
        MatchBook.get(player.server).put(accepted);
        tell(player, number, accepted, News.Kind.ACCEPTED);
    }

    static void use(ServerPlayer player, VersusPackets.UseMatch packet) {
        String number = packet.number();
        UUID id = packet.match();
        MatchBook book = MatchBook.get(player.server);
        Match match = book.find(id);
        if (match == null || !match.has(number) || match.hiddenBy().contains(number)) {
            send(player, number);
            return;
        }
        boolean playing = match.accepted() && !match.isOver();
        switch (packet.action()) {
            case ACCEPT -> {
                if (!match.accepted() && match.second().equals(number)) {
                    accept(player, number, match);
                }
            }
            case REMOVE -> {
                if (!match.accepted()) {
                    book.remove(match);
                    tell(player, number, match, match.second().equals(number) ? News.Kind.DECLINED : null);
                } else if (match.isOver()) {
                    book.hide(match, number);
                    CallService.holders(player.server, number).forEach(holder -> send(holder, number));
                }
            }
            case MOVE -> {
                Board board = playing ? book.board(match) : null;
                if (board == null || board.turn() != match.side(number) || !board.moves().contains(packet.value())) {
                    send(player, number); // The phone may show the move already.
                    return;
                }
                Match next = book.play(match, packet.value());
                // Whoever has to jump on is not done yet.
                boolean done = next.isOver() || book.board(next).turn() != match.side(number);
                tell(player, number, next, next.isOver() ? News.Kind.OVER : done ? News.Kind.MOVED : null);
            }
            case RESIGN -> {
                if (playing) {
                    Match next = match.end(Ending.RESIGNED, 1 - match.side(number));
                    book.put(next);
                    tell(player, number, next, News.Kind.OVER);
                }
            }
            case DRAW -> {
                // The offer that a player accepts must be the one they saw.
                if (!playing || match.drawOffer().equals(number) || packet.value() != match.moves().size()) {
                    send(player, number);
                    return;
                }
                boolean agreed = !match.drawOffer().isEmpty();
                Match next = agreed ? match.end(Ending.AGREED, -1) : match.offerDraw(number);
                book.put(next);
                tell(player, number, next, agreed ? News.Kind.OVER : News.Kind.DRAW_OFFERED);
            }
        }
    }
}
