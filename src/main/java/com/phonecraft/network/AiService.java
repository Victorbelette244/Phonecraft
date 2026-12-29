package com.phonecraft.network;

import com.phonecraft.ai.BuiltInAi;
import java.util.function.Consumer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Lets operators choose whether the server has the built-in AI. In single player, that is the player. */
public final class AiService {
    private static final int OPERATOR = 2;

    private AiService() {}

    private static boolean mayChange(ServerPlayer player) {
        return player.hasPermissions(OPERATOR) || player.server.isSingleplayerOwner(player.getGameProfile());
    }

    public static void onServerStarted(ServerStartedEvent event) {
        BuiltInAi.downloadIfOn(tellOperators(event.getServer()));
    }

    /** Asks on every join until there is an answer. */
    public static void onJoin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && mayChange(player) && BuiltInAi.mustAsk()) {
            sendStatus(player, true);
        }
    }

    static void openStatus(ServerPlayer player, Packets.OpenAiStatus packet) {
        sendStatus(player, false);
    }

    static void setBuiltIn(ServerPlayer player, Packets.SetBuiltInAi packet) {
        if (mayChange(player)) {
            BuiltInAi.set(packet.on(), tellOperators(player.server));
            sendStatus(player, false);
        }
    }

    private static void sendStatus(ServerPlayer player, boolean ask) {
        BuiltInAi.Status status = BuiltInAi.status();
        PhoneService.send(player, new Packets.AiStatus(ask, mayChange(player), status.on(), status.ready(), status.percent()));
    }

    private static Consumer<String> tellOperators(MinecraftServer server) {
        return text -> server.execute(() -> server.getPlayerList().getPlayers().stream().filter(AiService::mayChange)
                .forEach(player -> PhoneService.notice(player, text)));
    }
}
