package com.phonecraft.game.party;

import java.util.function.IntFunction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ByIdMap;

/** The games that players can be in together. */
public enum PartyGame {
    /** Everyone visits the world of the host, so it ends when the host leaves. */
    SKYLOTS("Skylots", true),
    /** The city is the same for everyone, and stays when the host leaves. */
    VOLT_BAY("Volt Bay", false);

    private static final IntFunction<PartyGame> BY_ID = ByIdMap.continuous(PartyGame::ordinal, values(), ByIdMap.OutOfBoundsStrategy.ZERO);
    public static final StreamCodec<io.netty.buffer.ByteBuf, PartyGame> STREAM_CODEC = ByteBufCodecs.idMapper(BY_ID, PartyGame::ordinal);

    public final String title;
    public final boolean needsHost;

    PartyGame(String title, boolean needsHost) {
        this.title = title;
        this.needsHost = needsHost;
    }
}
