package com.phonecraft.client.tv;

import com.phonecraft.PhoneCraft;
import com.phonecraft.client.Device;
import com.phonecraft.network.Packets;
import com.phonecraft.tv.ScreenBlockEntity;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** The televisions around the player that are on. */
public final class TvClient {
    private static final int STARTING_TICKS = 60;
    private static final Map<String, Tv> TVS = new HashMap<>();
    private static Level level;
    /** The laptop that the player opened and that is still starting, or null, and how long that may still take. */
    private static BlockPos starting;
    private static int startingTicks;

    private TvClient() {}

    public static void register(IEventBus modBus, IEventBus bus) {
        modBus.addListener((EntityRenderersEvent.RegisterRenderers event) ->
                event.registerBlockEntityRenderer(PhoneCraft.SCREEN_ENTITY.get(), context -> new TvRenderer()));
        // The outline of a single block would go right through the picture.
        bus.addListener((RenderHighlightEvent.Block event) -> {
            if (level != null && level.getBlockEntity(event.getTarget().getBlockPos()) instanceof ScreenBlockEntity screen && screen.isOn() && !screen.isLaptop()) {
                event.setCanceled(true);
            }
        });
        TvPointer.register(bus);
        // Before the frame, because the televisions are drawn by themselves and are then part of the world.
        bus.addListener((RenderFrameEvent.Pre event) ->
                TVS.values().forEach(tv -> tv.draw(event.getPartialTick().getGameTimeDeltaPartialTick(false))));
    }

    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != level) {
            close();
            level = minecraft.level;
        }
        if (level != null && !minecraft.isPaused()) {
            TVS.values().removeIf(tv -> {
                boolean gone = !tv.tick();
                if (gone) {
                    tv.close();
                }
                return gone;
            });
            TvPointer.tick();
            showStarted();
        }
    }

    public static void close() {
        TVS.values().forEach(Tv::close);
        TVS.clear();
        TvPointer.reset();
        starting = null;
    }

    /** The picture of a television in sight, or null while it still has to arrive. */
    static TvPicture picture(ScreenBlockEntity origin) {
        return tv(origin.number(), origin.getBlockPos()).picture();
    }

    /** What the apps of a television run on, or null if they do not run in this game. */
    public static Device device(String number) {
        Tv tv = TVS.get(number);
        return tv == null ? null : tv.device();
    }

    public static boolean runs(String number) {
        return device(number) != null;
    }

    // Packets from the server

    public static void receive(Packets.TvRole packet) {
        if (packet.run() || TVS.containsKey(packet.number())) {
            tv(packet.number(), packet.pos()).receive(packet);
        }
    }

    public static void receive(Packets.TvInput packet) {
        Tv tv = TVS.get(packet.number());
        if (tv != null) {
            tv.handle(packet.event(), true);
        }
    }

    public static void receive(Packets.TvFrame packet) {
        tv(packet.number(), packet.pos()).receive(packet);
    }

    static Tv tv(ScreenBlockEntity part) {
        return tv(part.number(), part.origin());
    }

    private static Tv tv(String number, BlockPos pos) {
        return TVS.computeIfAbsent(number, key -> new Tv(key, pos));
    }

    // What the player does

    /** A click on a television that is off. While it is on, {@link TvPointer} deals with it. */
    public static void turnOn(ScreenBlockEntity screen) {
        if (!screen.isOn()) {
            PacketDistributor.sendToServer(new Packets.TvPower(screen.getBlockPos(), true));
            showHint();
        }
    }

    /** Tells how to use a television or a tablet on a wall. */
    public static void showHint() {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.gui.setOverlayMessage(Component.translatable("phonecraft.tv.hint", minecraft.options.keyShift.getTranslatedKeyMessage(),
                minecraft.options.keyUse.getTranslatedKeyMessage()), false);
    }

    /** Shows a laptop up close, and switches it on first if it is closed. */
    public static void openLaptop(ScreenBlockEntity laptop) {
        if (!laptop.isOn()) {
            starting = laptop.getBlockPos();
            startingTicks = STARTING_TICKS;
        }
        showUpClose(laptop);
    }

    private static void showStarted() {
        if (starting == null) {
            return;
        }
        if (Minecraft.getInstance().screen == null && level.getBlockEntity(starting) instanceof ScreenBlockEntity laptop && laptop.isOn() && !laptop.number().isEmpty()) {
            starting = null;
            showUpClose(laptop);
        } else if (--startingTicks <= 0) {
            starting = null;
        }
    }

    public static void showUpClose(ScreenBlockEntity screen) {
        if (screen.isOn()) {
            Minecraft.getInstance().setScreen(new TvView(tv(screen)));
        } else {
            PacketDistributor.sendToServer(new Packets.TvPower(screen.getBlockPos(), true));
        }
    }
}
