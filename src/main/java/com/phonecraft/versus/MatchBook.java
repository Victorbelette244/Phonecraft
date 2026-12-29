package com.phonecraft.versus;

import com.mojang.serialization.Codec;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** Every game between two phones, and the invitations to one. */
public final class MatchBook extends SavedData {
    /** How many a number can have. Finished games make room for new ones. */
    public static final int MAX_MATCHES = 20;

    private static final String FILE = "phonecraft_versus";
    private static final Codec<List<Match>> CODEC = Match.CODEC.listOf();

    private final Map<UUID, Match> matches = new LinkedHashMap<>();
    /** So that a move does not need a replay of all those before it. */
    private final Map<UUID, Board> boards = new HashMap<>();

    public static MatchBook get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(MatchBook::new, MatchBook::load), FILE);
    }

    public Match find(UUID id) {
        return matches.get(id);
    }

    /** What a number sees, the last changed first. */
    public List<Match> of(String number) {
        return matches.values().stream().filter(match -> match.has(number) && !match.hiddenBy().contains(number))
                .sorted(Comparator.comparingLong(Match::changedAt).reversed()).toList();
    }

    public Board board(Match match) {
        return boards.computeIfAbsent(match.id(), id -> match.game().replay(match.moves()));
    }

    public void put(Match match) {
        matches.put(match.id(), match);
        boards.remove(match.id());
        setDirty();
    }

    /** Plays a move that is allowed and returns the match after it. */
    public Match play(Match match, int move) {
        Board board = board(match);
        Match next = match.play(board, move);
        put(next);
        boards.put(match.id(), board.after(move));
        return next;
    }

    public void remove(Match match) {
        matches.remove(match.id());
        boards.remove(match.id());
        setDirty();
    }

    /** Takes a match off one phone. It is gone once neither has it. */
    public void hide(Match match, String number) {
        Match hidden = match.hide(number);
        if (hidden.hiddenBy().contains(match.first()) && hidden.hiddenBy().contains(match.second())) {
            remove(match);
        } else {
            put(hidden);
        }
    }

    /** Takes the oldest finished game off a phone that is full. Returns false if there is none. */
    public boolean makeRoom(String number) {
        List<Match> own = of(number);
        if (own.size() < MAX_MATCHES) {
            return true;
        }
        for (Match match : own.reversed()) {
            if (match.isOver()) {
                hide(match, number);
                return true;
            }
        }
        return false;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("matches", CODEC.encodeStart(NbtOps.INSTANCE, List.copyOf(matches.values())).getOrThrow());
        return tag;
    }

    public static MatchBook load(CompoundTag tag, HolderLookup.Provider registries) {
        MatchBook book = new MatchBook();
        CODEC.parse(NbtOps.INSTANCE, tag.get("matches")).getOrThrow().forEach(match -> book.matches.put(match.id(), match));
        return book;
    }
}
