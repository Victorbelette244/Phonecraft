package com.phonecraft.versus;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ByIdMap;
import net.minecraft.util.StringRepresentable;

/** The games that two phones can play. */
public enum GameKind implements StringRepresentable {
    CHESS("chess", ChessBoard::start), DRAUGHTS("draughts", DraughtsBoard::start), GEM_DROP("gem_drop", GemDropBoard::start);

    public static final Codec<GameKind> CODEC = StringRepresentable.fromEnum(GameKind::values);
    public static final StreamCodec<ByteBuf, GameKind> STREAM_CODEC = ByteBufCodecs.idMapper(
            ByIdMap.continuous(GameKind::ordinal, values(), ByIdMap.OutOfBoundsStrategy.ZERO), GameKind::ordinal);

    private final String id;
    private final Supplier<Board> start;

    GameKind(String id, Supplier<Board> start) {
        this.id = id;
        this.start = start;
    }

    @Override
    public String getSerializedName() {
        return id;
    }

    public Board start() {
        return start.get();
    }

    /** The position after moves that are known to be allowed. */
    public Board replay(List<Integer> moves) {
        Board board = start();
        for (int move : moves) {
            board = board.after(move);
        }
        return board;
    }
}
