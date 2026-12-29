package com.phonecraft.versus;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;

/**
 * A game between two numbers, from the invitation to the end. Until it is accepted, the first number is the one that
 * invites. After that it is the one that begins. The winner is -1 for a draw, and while nobody has won.
 */
public record Match(UUID id, GameKind game, String first, String second, boolean accepted, List<Integer> moves, Ending ending, int winner,
        String drawOffer, List<String> hiddenBy, long changedAt) {
    static final Codec<Match> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(Match::id),
            GameKind.CODEC.fieldOf("game").forGetter(Match::game),
            Codec.STRING.fieldOf("first").forGetter(Match::first),
            Codec.STRING.fieldOf("second").forGetter(Match::second),
            Codec.BOOL.fieldOf("accepted").forGetter(Match::accepted),
            Codec.INT.listOf().fieldOf("moves").forGetter(Match::moves),
            Codec.STRING.xmap(Ending::valueOf, Ending::name).fieldOf("ending").forGetter(Match::ending),
            Codec.INT.fieldOf("winner").forGetter(Match::winner),
            Codec.STRING.fieldOf("draw_offer").forGetter(Match::drawOffer),
            Codec.STRING.listOf().fieldOf("hidden_by").forGetter(Match::hiddenBy),
            Codec.LONG.fieldOf("changed_at").forGetter(Match::changedAt)
    ).apply(instance, Match::new));

    public static Match invite(GameKind game, String from, String to) {
        return new Match(UUID.randomUUID(), game, from, to, false, List.of(), Ending.NONE, -1, "", List.of(), System.currentTimeMillis());
    }

    public boolean isOver() {
        return ending != Ending.NONE;
    }

    public boolean isBetween(String number, String peer) {
        return first.equals(number) && second.equals(peer) || first.equals(peer) && second.equals(number);
    }

    public boolean has(String number) {
        return first.equals(number) || second.equals(number);
    }

    public int side(String number) {
        return first.equals(number) ? 0 : 1;
    }

    public String peer(String number) {
        return first.equals(number) ? second : first;
    }

    /** Starts the game. Who begins is up to chance. */
    public Match accept(boolean swap) {
        return new Match(id, game, swap ? second : first, swap ? first : second, true, moves, ending, winner, "", hiddenBy, System.currentTimeMillis());
    }

    /** With one more move, which has to be allowed. That turns down a draw that the other side offered. */
    public Match play(Board board, int move) {
        List<Integer> all = new ArrayList<>(moves);
        all.add(move);
        Board.Outcome outcome = board.after(move).outcome();
        return new Match(id, game, first, second, true, List.copyOf(all), outcome.ending(), outcome.winner(),
                drawOffer.equals(board.turn() == 0 ? first : second) ? drawOffer : "", hiddenBy, System.currentTimeMillis());
    }

    public Match end(Ending how, int whoWon) {
        return new Match(id, game, first, second, true, moves, how, whoWon, "", hiddenBy, System.currentTimeMillis());
    }

    public Match offerDraw(String number) {
        return new Match(id, game, first, second, true, moves, ending, winner, number, hiddenBy, changedAt);
    }

    Match hide(String number) {
        List<String> hidden = new ArrayList<>(hiddenBy);
        hidden.add(number);
        return new Match(id, game, first, second, accepted, moves, ending, winner, drawOffer, List.copyOf(hidden), changedAt);
    }
}
