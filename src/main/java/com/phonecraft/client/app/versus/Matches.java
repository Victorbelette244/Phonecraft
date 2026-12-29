package com.phonecraft.client.app.versus;

import com.phonecraft.PhoneCraft;
import com.phonecraft.PhoneItem;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.Device;
import com.phonecraft.client.MessageToast;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.tv.TvClient;
import com.phonecraft.network.VersusPackets;
import com.phonecraft.network.VersusPackets.MatchInfo;
import com.phonecraft.network.VersusPackets.News;
import com.phonecraft.versus.Board;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** The games against other phones that the server has told this client about. */
public final class Matches {
    private static final ResourceLocation ICON = PhoneCraft.id("textures/app/versus.png");
    private static final long SHOWN_MILLIS = 300;

    private record Known(List<Integer> moves, Board board) {}

    /** A game that was in front of the player at some moment. */
    private record Shown(UUID match, long at) {}

    private static final Map<String, List<MatchInfo>> MATCHES = new HashMap<>();
    private static final Map<UUID, Known> BOARDS = new HashMap<>();
    private static final Map<String, Shown> SHOWN = new HashMap<>();

    private Matches() {}

    /** The games of the device in use, the last changed first. */
    static List<MatchInfo> all() {
        return MATCHES.getOrDefault(Device.current().numberInUse(), List.of());
    }

    static MatchInfo find(UUID id) {
        return all().stream().filter(match -> match.id().equals(id)).findFirst().orElse(null);
    }

    /** How a game stands. */
    static Board board(MatchInfo match) {
        Known known = BOARDS.get(match.id());
        List<Integer> moves = match.moves();
        if (known == null || known.moves.size() > moves.size() || !moves.subList(0, known.moves.size()).equals(known.moves)) {
            known = new Known(moves, match.game().replay(moves));
        } else if (known.moves.size() < moves.size()) {
            Board board = known.board;
            for (int move : moves.subList(known.moves.size(), moves.size())) {
                board = board.after(move);
            }
            known = new Known(moves, board);
        }
        BOARDS.put(match.id(), known);
        return known.board;
    }

    /** Whether the player has to do something: answer an invitation, or move. */
    static boolean isWaiting(MatchInfo match) {
        return !match.isOver() && (match.accepted() ? board(match).turn() == match.side() : match.side() == 1);
    }

    /** How many games wait for the player. */
    public static int waiting() {
        return (int) all().stream().filter(Matches::isWaiting).count();
    }

    /** Called for as long as a game shows, which then needs no notifications. */
    static void show(UUID match) {
        SHOWN.put(Device.current().numberInUse(), new Shown(match, System.currentTimeMillis()));
    }

    public static void receive(VersusPackets.Matches packet) {
        MATCHES.put(packet.number(), packet.matches());
        packet.news().ifPresent(news -> notify(packet, news));
    }

    private static void notify(VersusPackets.Matches packet, News news) {
        MatchInfo match = packet.matches().stream().filter(each -> each.id().equals(news.match())).findFirst().orElse(null);
        Device tv = TvClient.device(packet.number());
        Device device = tv == null ? Device.current() : tv;
        Shown shown = SHOWN.get(packet.number());
        if (shown != null && shown.match.equals(news.match()) && System.currentTimeMillis() - shown.at < SHOWN_MILLIS) {
            device.run(() -> RingtonePlayer.note(news.kind() == News.Kind.OVER ? "bell" : "hat", 12));
            return;
        }
        boolean rings = news.kind() == News.Kind.INVITED;
        if (tv != null) {
            tv.run(() -> {
                if (rings) {
                    RingtonePlayer.play(tv.settings());
                } else {
                    RingtonePlayer.note("pling", 12);
                }
                ClientPhone.showNotice(Component.literal(name(news) + ": ").append(text(match, news)));
            });
            return;
        }
        if (rings) {
            RingtonePlayer.play(PhoneItem.settings(ClientPhone.carried(packet.number())));
        } else {
            RingtonePlayer.note("pling", 12);
        }
        Minecraft.getInstance().getToasts().addToast(new MessageToast(ICON, Component.literal(name(news)), text(match, news)));
    }

    private static String name(News news) {
        return news.name().isEmpty() ? PhoneItem.format(news.number()) : news.name();
    }

    private static Component text(MatchInfo match, News news) {
        if (news.kind() == News.Kind.INVITED && match != null) {
            return news.hasApp() ? Component.translatable("phonecraft.versus.news.invited", VersusApp.title(match.game()))
                    : Component.translatable("phonecraft.versus.news.get_app");
        }
        if (news.kind() == News.Kind.OVER && match != null) {
            return BoardPage.result(match);
        }
        return Component.translatable("phonecraft.versus.news." + news.kind().name().toLowerCase(Locale.ROOT));
    }

    public static void clear() {
        MATCHES.clear();
        BOARDS.clear();
        SHOWN.clear();
    }
}
