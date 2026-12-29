package com.phonecraft.network;

import com.phonecraft.camera.PlayerViewpoint;
import com.phonecraft.camera.Viewpoint;
import com.phonecraft.data.CallLog;
import com.phonecraft.data.PhoneDirectory;
import com.phonecraft.data.PhoneStorage;
import com.phonecraft.network.Packets.CallSide;
import com.phonecraft.network.Packets.CallState.Stage;
import com.phonecraft.network.Packets.Filming;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Calls between two numbers. A phone rings for whoever carries it, and a television for whoever is near. The player who
 * answers it, or placed the call, is the one who speaks. Everyone near a television hears the other side.
 */
public final class CallService {
    private static final int TICKS_TO_RING = 600;
    private static final int TICKS_BETWEEN_CALLS = 10;
    /** How long a phone may be gone, such as while its player moves it to another slot or respawns. */
    private static final int TICKS_WITHOUT_PHONE = 40;
    private static final int TICKS_BETWEEN_CHECKS = 10;
    /** A bit more than what a microphone gives. */
    private static final int MAX_FRAMES_PER_SECOND = 40;

    private static final class Side {
        final String number;
        final UUID picture = UUID.randomUUID();
        /** Those who know about the call from this number. */
        final Set<UUID> told = new HashSet<>();
        UUID player;
        boolean muted;
        Filming filming = Filming.OFF;
        int missingTicks;

        Side(String number) {
            this.number = number;
        }

        CallSide describe() {
            return new CallSide(Optional.ofNullable(player), muted, filming, picture);
        }
    }

    private static final class Call {
        final UUID id = UUID.randomUUID();
        final Side caller;
        final Side callee;
        final boolean video;
        final int placedAt;
        int answeredAt = -1;

        Call(Side caller, Side callee, boolean video, int placedAt) {
            this.caller = caller;
            this.callee = callee;
            this.video = video;
            this.placedAt = placedAt;
        }

        boolean isActive() {
            return answeredAt >= 0;
        }

        Side side(String number) {
            return caller.number.equals(number) ? caller : callee;
        }

        Side other(Side side) {
            return side == caller ? callee : caller;
        }

        List<Side> sides() {
            return List.of(caller, callee);
        }

        int seconds(MinecraftServer server) {
            return isActive() ? (server.getTickCount() - answeredAt) / 20 : 0;
        }
    }

    /** Who hears a player, and how loud. Voices pass by without waiting for the next tick, so other threads read this. */
    private record Route(Map<ServerPlayer, Float> listeners, AtomicInteger frames) {}

    /** By both numbers. */
    private static final Map<String, Call> CALLS = new HashMap<>();
    private static final Map<UUID, Route> ROUTES = new ConcurrentHashMap<>();

    private CallService() {}

    // Who has which phone

    private static boolean carries(ServerPlayer player, String number) {
        return player.getInventory().contains(stack -> PhoneService.isPhone(stack, number)) || PhoneService.isPhone(player.containerMenu.getCarried(), number);
    }

    /** Who carries a phone, or runs it as a television. */
    static List<ServerPlayer> holders(MinecraftServer server, String number) {
        return server.getPlayerList().getPlayers().stream().filter(player -> TvService.isHost(player, number) || carries(player, number)).toList();
    }

    /** The player who just did something on a device, or null if nobody did. */
    private static ServerPlayer tapper(ServerPlayer player, String number, boolean byOther) {
        if (!byOther || carries(player, number)) {
            return player;
        }
        UUID user = TvService.lastUser(number);
        return user == null ? null : player.server.getPlayerList().getPlayer(user);
    }

    private static boolean isTalking(UUID player) {
        return CALLS.values().stream().flatMap(call -> call.sides().stream()).anyMatch(side -> player.equals(side.player));
    }

    // What players do

    static void place(ServerPlayer player, Packets.PlaceCall packet) {
        MinecraftServer server = player.server;
        String number = packet.number();
        String peer = packet.peer();
        ServerPlayer speaker = tapper(player, number, packet.byOther());
        if (speaker == null || CALLS.containsKey(number)) {
            return;
        }
        if (peer.equals(number)) {
            PhoneService.notice(player, "phonecraft.notice.own_number");
        } else if (!PhoneDirectory.get(server).isIssued(peer)) {
            PhoneService.notice(player, "phonecraft.notice.unknown_number");
        } else if (isTalking(speaker.getUUID())) {
            PhoneService.notice(player, "phonecraft.notice.already_calling");
        } else if (!PhoneService.tooSoon(player, TICKS_BETWEEN_CALLS)) {
            Side caller = new Side(number);
            caller.player = speaker.getUUID();
            caller.filming = packet.video() ? Filming.FRONT : Filming.OFF;
            Call call = new Call(caller, new Side(peer), packet.video(), server.getTickCount());
            caller.told.add(player.getUUID());
            List<ServerPlayer> holders = holders(server, peer);
            if (CALLS.containsKey(peer) || !holders.isEmpty() && TvService.hostOf(peer) == null && holders.stream().allMatch(holder -> isTalking(holder.getUUID()))) {
                end(server, call, Stage.BUSY);
            } else if (TvService.hostOf(peer) == null && holders.stream().allMatch(holder -> holder == speaker)) {
                end(server, call, Stage.UNAVAILABLE);
            } else {
                CALLS.put(number, call);
                CALLS.put(peer, call);
                holders.forEach(holder -> call.callee.told.add(holder.getUUID()));
                tell(server, call);
            }
        }
    }

    static void use(ServerPlayer player, Packets.UseCall packet) {
        String number = packet.number();
        Call call = CALLS.get(number);
        if (call == null || !carries(player, number) && !TvService.isHost(player, number)) {
            return;
        }
        MinecraftServer server = player.server;
        Side side = call.side(number);
        switch (packet.action()) {
            case ANSWER -> {
                ServerPlayer speaker = tapper(player, number, packet.byOther());
                if (call.isActive() || side != call.callee || speaker == null) {
                    return;
                }
                if (isTalking(speaker.getUUID())) {
                    PhoneService.notice(player, "phonecraft.notice.already_calling");
                    return;
                }
                side.player = speaker.getUUID();
                side.filming = call.video ? Filming.FRONT : Filming.OFF;
                call.answeredAt = server.getTickCount();
            }
            case HANG_UP -> {
                end(server, call, call.isActive() || side == call.caller ? Stage.ENDED : Stage.DECLINED);
                return;
            }
            case MUTE -> side.muted = true;
            case UNMUTE -> side.muted = false;
            case CAMERA_OFF -> side.filming = Filming.OFF;
            case CAMERA_FRONT -> side.filming = Filming.FRONT;
            case CAMERA_BACK -> side.filming = Filming.BACK;
        }
        tell(server, call);
        route(server);
    }

    static void openLog(ServerPlayer player, Packets.OpenCallLog packet) {
        CallLog log = CallLog.get(player.server);
        if (packet.clear()) {
            log.clear(packet.number());
        } else {
            log.markSeen(packet.number());
        }
        sendLog(player, packet.number());
    }

    static void sendLog(ServerPlayer player, String number) {
        PhoneService.send(player, new Packets.CallLogEntries(number, CallLog.get(player.server).calls(number)));
    }

    // What becomes of a call

    private static Packets.CallState state(MinecraftServer server, Call call, Side side, Stage stage) {
        Side other = call.other(side);
        return new Packets.CallState(side.number, call.id, stage, other.number, PhoneStorage.get(server).contactName(side.number, other.number), call.video,
                call.seconds(server), side.describe(), other.describe());
    }

    private static Stage stage(Call call, Side side) {
        return call.isActive() ? Stage.ACTIVE : side == call.caller ? Stage.DIALING : Stage.INCOMING;
    }

    private static void tell(MinecraftServer server, Call call) {
        call.sides().forEach(side -> send(server, side, state(server, call, side, stage(call, side))));
    }

    private static void send(MinecraftServer server, Side side, Packets.CallState state) {
        for (UUID id : side.told) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) {
                PhoneService.send(player, state);
            }
        }
    }

    private static void end(MinecraftServer server, Call call, Stage stage) {
        CALLS.values().removeIf(other -> other == call);
        for (Side side : call.sides()) {
            boolean incoming = side == call.callee;
            // A call that lasted less than a second was still answered.
            int seconds = call.isActive() ? Math.max(1, call.seconds(server)) : 0;
            CallLog.get(server).add(side.number, new CallLog.Entry(call.other(side).number, incoming, call.video, seconds,
                    server.overworld().getDayTime(), !incoming || seconds > 0 || stage == Stage.DECLINED));
            send(server, side, state(server, call, side, stage));
            holders(server, side.number).forEach(holder -> sendLog(holder, side.number));
        }
        route(server);
    }

    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (CALLS.isEmpty() || server.getTickCount() % TICKS_BETWEEN_CHECKS != 0) {
            return;
        }
        for (Call call : new HashSet<>(CALLS.values())) {
            if (!call.isActive() && server.getTickCount() - call.placedAt >= TICKS_TO_RING) {
                end(server, call, Stage.NO_ANSWER);
            } else if (call.sides().stream().anyMatch(side -> isLost(server, call, side))) {
                end(server, call, Stage.LOST);
            } else {
                call.sides().forEach(side -> follow(server, call, side));
            }
        }
        route(server);
    }

    /** Whether the player who speaks has been without their phone, or away from the television, for too long. */
    private static boolean isLost(MinecraftServer server, Call call, Side side) {
        if (side.player == null) {
            return false;
        }
        ServerPlayer player = server.getPlayerList().getPlayer(side.player);
        if (player == null) {
            return true;
        }
        side.missingTicks = carries(player, side.number) || TvService.isNear(player, side.number) ? 0 : side.missingTicks + TICKS_BETWEEN_CHECKS;
        return side.missingTicks > TICKS_WITHOUT_PHONE;
    }

    /** Tells those who have the phone now, and those who had it before. */
    private static void follow(MinecraftServer server, Call call, Side side) {
        Set<UUID> now = new HashSet<>();
        for (ServerPlayer holder : holders(server, side.number)) {
            now.add(holder.getUUID());
            if (side.told.add(holder.getUUID())) {
                PhoneService.send(holder, state(server, call, side, stage(call, side)));
            }
        }
        for (UUID id : new ArrayList<>(side.told)) {
            if (!now.contains(id) && !id.equals(side.player)) {
                side.told.remove(id);
                ServerPlayer player = server.getPlayerList().getPlayer(id);
                if (player != null) {
                    PhoneService.send(player, state(server, call, side, Stage.GONE));
                }
            }
        }
    }

    // Voices

    /** Works out again who hears whom. */
    private static void route(MinecraftServer server) {
        Map<UUID, Route> routes = new HashMap<>();
        for (Call call : new HashSet<>(CALLS.values())) {
            for (Side side : call.sides()) {
                Side other = call.other(side);
                if (!call.isActive() || side.muted) {
                    continue;
                }
                Map<UUID, Float> hearing = new HashMap<>(TvService.listeners(other.number));
                hearing.put(other.player, 1F);
                hearing.remove(side.player); // Nobody wants to hear themselves.
                Map<ServerPlayer, Float> listeners = new HashMap<>();
                hearing.forEach((id, volume) -> {
                    ServerPlayer listener = server.getPlayerList().getPlayer(id);
                    if (listener != null) {
                        listeners.put(listener, volume);
                    }
                });
                routes.put(side.player, new Route(Map.copyOf(listeners), new AtomicInteger()));
            }
        }
        ROUTES.keySet().retainAll(routes.keySet());
        ROUTES.putAll(routes);
    }

    /** Called on a thread of the network. */
    static void speak(ServerPlayer player, Packets.Speak packet) {
        Route route = ROUTES.get(player.getUUID());
        // The routes are made anew twice a second.
        if (route != null && route.frames.incrementAndGet() <= MAX_FRAMES_PER_SECOND) {
            Packets.Hear heard = new Packets.Hear(player.getUUID(), 1, packet.voice());
            route.listeners.forEach((listener, volume) -> PhoneService.send(listener,
                    volume == 1 ? heard : new Packets.Hear(player.getUUID(), volume, packet.voice())));
        }
    }

    // Pictures

    /** What the other side films, if this number is in a call in which that is the picture with this id. Null if it is not. */
    static Viewpoint viewpoint(ServerPlayer watcher, String number, UUID picture) {
        Call call = CALLS.get(number);
        if (call == null || filmed(call, number, picture) == null) {
            return null;
        }
        MinecraftServer server = watcher.server;
        return new PlayerViewpoint(() -> {
            Side side = CALLS.get(number) == call ? filmed(call, number, picture) : null;
            return side == null ? null : server.getPlayerList().getPlayer(side.player);
        }, () -> call.other(call.side(number)).filming == Filming.FRONT);
    }

    private static Side filmed(Call call, String number, UUID picture) {
        Side other = call.other(call.side(number));
        return call.isActive() && other.picture.equals(picture) && other.filming != Filming.OFF ? other : null;
    }

    /** So that they are in the log. */
    public static void onServerStopping(ServerStoppingEvent event) {
        new HashSet<>(CALLS.values()).forEach(call -> end(event.getServer(), call, Stage.LOST));
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        CALLS.clear();
        ROUTES.clear();
    }
}
