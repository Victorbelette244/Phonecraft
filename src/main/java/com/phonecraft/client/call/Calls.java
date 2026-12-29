package com.phonecraft.client.call;

import com.phonecraft.PhoneItem;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.Device;
import com.phonecraft.client.PhoneScreen;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.tv.TvClient;
import com.phonecraft.data.CallLog;
import com.phonecraft.network.Packets;
import com.phonecraft.network.Packets.CallState.Stage;
import com.phonecraft.network.Packets.UseCall.Action;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** The calls of the phones that this player has and of the televisions that this game runs, and the sounds around them. */
public final class Calls {
    /** Answers a call, and mutes the microphone during one. */
    static final KeyMapping ANSWER = new KeyMapping("key.phonecraft.answer", GLFW.GLFW_KEY_J, "key.categories.phonecraft");
    static final KeyMapping HANG_UP = new KeyMapping("key.phonecraft.hang_up", GLFW.GLFW_KEY_K, "key.categories.phonecraft");

    /** How long to show how a call ended. */
    private static final long OVER_MILLIS = 2500;
    private static final int RINGBACK_TICKS = 50;
    private static final int RINGBACK_NOTE = 10;
    /** A microphone test stops by itself soon after the settings are closed. */
    private static final int TEST_TICKS = 5;

    /** A call as the server last told it. */
    static final class Call {
        Packets.CallState state;
        long toldAt;
        /** Whether it was placed from here. */
        final boolean outgoing;

        Call(Packets.CallState state) {
            outgoing = state.stage() == Stage.DIALING || state.stage().isOver();
            update(state);
        }

        void update(Packets.CallState newState) {
            state = newState;
            toldAt = Util.getMillis();
        }

        /** Whether this player is the one who speaks. */
        boolean isMine() {
            return Minecraft.getInstance().player != null && state.own().player().filter(Minecraft.getInstance().player.getUUID()::equals).isPresent();
        }

        Component name() {
            return Component.literal(state.name().isEmpty() ? PhoneItem.format(state.peer()) : state.name());
        }

        /** What goes on: how long it has lasted, or that it rings, or how it ended. */
        Component status() {
            if (state.stage() != Stage.ACTIVE) {
                String key = state.stage().name().toLowerCase(Locale.ROOT);
                return Component.translatable("phonecraft.call." + (state.stage() == Stage.INCOMING && state.video() ? "incoming_video" : key));
            }
            return time(state.seconds() + (int) ((Util.getMillis() - toldAt) / 1000));
        }
    }

    private static final Map<String, Call> CALLS = new HashMap<>();
    private static final Map<String, List<CallLog.Entry>> LOGS = new HashMap<>();
    /** The call that rings now, or null. */
    private static UUID ringing;
    private static int ticks;
    private static int testTicks;

    private Calls() {}

    public static void register(IEventBus modBus, IEventBus bus) {
        modBus.addListener((RegisterKeyMappingsEvent event) -> {
            event.register(ANSWER);
            event.register(HANG_UP);
        });
        bus.addListener((RenderGuiEvent.Post event) -> CallBar.renderOnScreen(event.getGuiGraphics()));
    }

    /** Minutes and seconds, and hours if there are any. */
    public static Component time(int seconds) {
        return Component.literal(seconds >= 3600 ? String.format("%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
                : String.format("%d:%02d", seconds / 60, seconds % 60));
    }

    /** The call that the device in use is in, or null. */
    static Call current() {
        return CALLS.get(Device.current().numberInUse());
    }

    // From the server

    public static void receive(Packets.CallState packet) {
        String number = packet.number();
        if (packet.stage() == Stage.GONE) {
            CALLS.remove(number);
            return;
        }
        Call known = CALLS.get(number);
        if (known == null || !known.state.call().equals(packet.call())) {
            known = new Call(packet);
            CALLS.put(number, known);
        } else {
            known.update(packet);
        }
        if (packet.stage().isOver() && known.isMine()) {
            device(number).run(() -> RingtonePlayer.note("bit", 5));
        }
    }

    public static void receive(Packets.CallLogEntries packet) {
        LOGS.put(packet.number(), packet.calls());
    }

    static List<CallLog.Entry> log() {
        return LOGS.getOrDefault(Device.current().numberInUse(), List.of());
    }

    /** How many calls the owner of the device in use has missed and not seen yet. */
    public static int missed() {
        return (int) log().stream().filter(entry -> !entry.seen()).count();
    }

    // To the server

    /** Calls a number from the device in use. The server answers with the call, which then shows. */
    public static void place(String peer, boolean video) {
        boolean byOther = Device.current().isUsedByOther();
        ClientPhone.send(number -> new Packets.PlaceCall(number, byOther, peer, video));
    }

    static void use(Action action) {
        boolean byOther = Device.current().isUsedByOther();
        ClientPhone.send(number -> new Packets.UseCall(number, byOther, action));
    }

    private static void use(Call call, Action action) {
        PacketDistributor.sendToServer(new Packets.UseCall(call.state.number(), false, action));
    }

    /** Whether this player is talking to someone, on any device. Voice messages wait until that is over. */
    public static boolean isInCall() {
        return CALLS.values().stream().anyMatch(call -> call.state.stage() == Stage.ACTIVE && call.isMine());
    }

    /** Follows the mute button of a voice chat. */
    static void mute(boolean muted) {
        CALLS.values().stream().filter(call -> call.isMine() && call.state.own().muted() != muted).forEach(call -> use(call, muted ? Action.MUTE : Action.UNMUTE));
    }

    // Every tick

    public static void tick() {
        CALLS.values().removeIf(call -> call.state.stage().isOver() && Util.getMillis() - call.toldAt > OVER_MILLIS);
        ring();
        boolean speaking = CALLS.values().stream().anyMatch(call -> call.state.stage() == Stage.ACTIVE && call.isMine() && !call.state.own().muted());
        testTicks = Math.max(0, testTicks - 1);
        boolean inCall = isInCall();
        boolean recording = VoiceRecorder.tick(inCall);
        Microphone.set(speaking ? Microphone.Use.CALL : recording ? Microphone.Use.RECORDING : testTicks > 0 ? Microphone.Use.TEST : Microphone.Use.OFF);
        VoicePlayer.tick(inCall);
        Speaker.tick(inCall);
        while (ANSWER.consumeClick()) {
            Call call = onScreen();
            if (call != null && call.state.stage() == Stage.INCOMING) {
                use(call, Action.ANSWER);
            } else if (call != null && call.isMine()) {
                use(call, call.state.own().muted() ? Action.UNMUTE : Action.MUTE);
            }
        }
        while (HANG_UP.consumeClick()) {
            Call call = onScreen();
            if (call != null) {
                use(call, Action.HANG_UP);
            }
        }
    }

    private static void ring() {
        ticks++;
        Call incoming = CALLS.values().stream().filter(call -> call.state.stage() == Stage.INCOMING).findFirst().orElse(null);
        UUID now = incoming == null ? null : incoming.state.call();
        if (ringing != null && !ringing.equals(now)) {
            RingtonePlayer.stop();
        }
        if (incoming != null && (!now.equals(ringing) || !RingtonePlayer.isPlaying())) {
            String number = incoming.state.number();
            device(number).run(() -> RingtonePlayer.play(TvClient.runs(number) ? Device.current().settings() : PhoneItem.settings(ClientPhone.carried(number))));
        }
        ringing = now;
        if (ticks % RINGBACK_TICKS == 0) {
            CALLS.values().stream().filter(call -> call.state.stage() == Stage.DIALING).forEach(call ->
                    device(call.state.number()).run(() -> RingtonePlayer.note("flute", RINGBACK_NOTE)));
        }
    }

    private static Device device(String number) {
        Device tv = TvClient.device(number);
        return tv == null ? Device.current() : tv;
    }

    /** Keeps the microphone on for a test, for as long as this is called every tick. */
    public static void testMicrophone() {
        testTicks = TEST_TICKS;
    }

    /** Changes to the next microphone of this computer. */
    public static void chooseMicrophone() {
        Microphone.chooseNext();
    }

    /** How loud this player speaks, from 0 to 1. */
    public static float microphoneLevel() {
        return Microphone.level();
    }

    /** What is wrong with the microphone, or null. */
    public static Component microphoneProblem() {
        return switch (Microphone.problem()) {
            case NONE -> null;
            case NOT_FOUND -> Component.translatable("phonecraft.call.no_microphone");
            case SILENT -> Component.translatable("phonecraft.call.silent_microphone");
        };
    }

    /** The call to show on the player's own screen, because the phone it is on is not in front of them. Null if there is none. */
    static Call onScreen() {
        return CALLS.values().stream().filter(call -> !TvClient.runs(call.state.number()) && !isPhoneOpen(call.state.number())).findFirst()
                .or(() -> CALLS.values().stream().filter(call -> call.isMine() && !isPhoneOpen(call.state.number())).findFirst()).orElse(null);
    }

    private static boolean isPhoneOpen(String number) {
        return Minecraft.getInstance().screen instanceof PhoneScreen && ClientPhone.isInHand(number);
    }

    public static void clear() {
        CALLS.clear();
        LOGS.clear();
        ringing = null;
        testTicks = 0;
        VoiceRecorder.clear();
        VoicePlayer.clear();
        Microphone.set(Microphone.Use.OFF);
    }
}
