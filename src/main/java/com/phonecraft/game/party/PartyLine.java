package com.phonecraft.game.party;

/**
 * How a game reaches the others of its party. The server passes everything on in one order, which is the same for all.
 * Who is who is a number from 0 to {@link #MAX_PLAYERS} - 1.
 */
public interface PartyLine {
    int MAX_PLAYERS = 8;
    /** The longest message there can be. */
    int MAX_BYTES = 24_000;
    /** For everyone but the one who speaks. */
    int OTHERS = -1;
    /** Also for the one who speaks, who learns in this way when it was in the order of things. */
    int ALL = -2;

    int self();

    int host();

    void say(int to, byte[] data);

    default boolean isHost() {
        return self() == host();
    }
}
