package com.phonecraft.client.tv;

import com.phonecraft.PhoneCraft;
import com.phonecraft.network.Packets.TvEvent;
import com.phonecraft.network.Packets.TvEvent.Kind;
import com.phonecraft.network.TvService;
import com.phonecraft.tv.ScreenBlock;
import com.phonecraft.tv.ScreenBlockEntity;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec2;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.InputEvent;
import org.lwjgl.glfw.GLFW;

/**
 * Uses a television in the world by looking at it, without opening anything. Where the player looks is the mouse, the
 * use button is its button, and the wheel and the arrow keys work as well.
 */
final class TvPointer {
    /** A television that is on, and the point of its picture that the player looks at. */
    record Target(ScreenBlockEntity screen, Vec2 place) {}

    /** From further away than this, only an empty hand uses a television, so that a big one leaves items and the hotbar alone. */
    private static final double ITEM_DISTANCE = 16;

    /** The television on which the button is held down, or null, and where the pointer last was on it. */
    private static Tv pressed;
    private static Vec2 pressedPlace;
    /** The television that was last told where the pointer is, or null. */
    private static Tv pointed;
    private static Vec2 pointedPlace;
    /** The arrow keys that are held down, with the television that they went to. */
    private static final Map<Integer, Tv> KEYS = new HashMap<>();

    private TvPointer() {}

    static void register(IEventBus bus) {
        bus.addListener(TvPointer::click);
        bus.addListener(TvPointer::scroll);
        bus.addListener(TvPointer::key);
    }

    /** What the player looks at, or null if that is not a television that is on. */
    static Target target(float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.screen != null || player.isSpectator()
                || minecraft.hitResult != null && minecraft.hitResult.getType() == HitResult.Type.ENTITY) {
            return null;
        }
        return player.pick(TvService.MAX_REACH, partialTick, false) instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && player.level().getBlockEntity(hit.getBlockPos()) instanceof ScreenBlockEntity screen && screen.isOn() && !screen.isLaptop()
                && screen.distance(player) <= (player.getMainHandItem().isEmpty() ? screen.reach() : ITEM_DISTANCE)
                && hit.getDirection() == screen.getBlockState().getValue(ScreenBlock.FACING)
                ? new Target(screen, Tv.place(screen, hit.getLocation())) : null;
    }

    /** Another screen in the hand is placed beside the television, and food or a bow is still used from a distance. */
    private static boolean usesItem(LocalPlayer player) {
        ItemStack stack = player.getMainHandItem();
        boolean far = Minecraft.getInstance().hitResult == null || Minecraft.getInstance().hitResult.getType() == HitResult.Type.MISS;
        return stack.is(PhoneCraft.SCREEN_ITEM.get()) || far && stack.getUseDuration(player) > 0;
    }

    private static void click(InputEvent.InteractionKeyMappingTriggered event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (!event.isUseItem() || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        if (pressed != null) {
            // The game repeats the click while the button is down.
            event.setSwingHand(false);
            event.setCanceled(true);
            return;
        }
        Target target = usesItem(player) ? null : target(1);
        if (target == null) {
            return;
        }
        event.setCanceled(true);
        if (player.isSecondaryUseActive()) {
            TvClient.showUpClose(target.screen());
        } else {
            pressed = TvClient.tv(target.screen());
            pressedPlace = target.place();
            send(pressed, Kind.PRESS, pressedPlace, 0);
        }
    }

    /** Sneaking leaves the wheel to the hotbar. */
    private static void scroll(InputEvent.MouseScrollingEvent event) {
        Target target = event.getScrollDeltaY() == 0 ? null : target(1);
        if (target != null && !Minecraft.getInstance().player.isSecondaryUseActive()) {
            event.setCanceled(true);
            send(TvClient.tv(target.screen()), Kind.SCROLL, target.place(), (int) Math.signum(event.getScrollDeltaY()));
        }
    }

    private static void key(InputEvent.Key event) {
        int key = event.getKey();
        if (key < GLFW.GLFW_KEY_RIGHT || key > GLFW.GLFW_KEY_UP) {
            return;
        }
        if (event.getAction() == GLFW.GLFW_RELEASE) {
            Tv tv = KEYS.remove(key);
            if (tv != null) {
                tv.use(new TvEvent(Kind.KEY_UP, 0, 0, key, event.getScanCode(), event.getModifiers()));
            }
            return;
        }
        Target target = target(1);
        if (target != null) {
            Tv tv = TvClient.tv(target.screen());
            KEYS.put(key, tv);
            tv.use(new TvEvent(Kind.KEY_DOWN, 0, 0, key, event.getScanCode(), event.getModifiers()));
        }
    }

    /** Moves the pointer along with where the player looks, and lets go when the button does. */
    static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        Target target = target(1);
        Tv tv = target == null ? null : TvClient.tv(target.screen());
        if (target != null && (tv != pointed || !target.place().equals(pointedPlace))) {
            send(tv, Kind.MOVE, target.place(), 0);
            pointedPlace = target.place();
        }
        pointed = tv;
        if (pressed != null) {
            if (tv == pressed && !target.place().equals(pressedPlace)) {
                send(tv, Kind.DRAG, new Vec2(target.place().x - pressedPlace.x, target.place().y - pressedPlace.y), 0);
                pressedPlace = target.place();
            }
            if (!minecraft.options.keyUse.isDown() || minecraft.screen != null) {
                send(pressed, Kind.RELEASE, pressedPlace, 0);
                pressed = null;
            }
        }
        if (minecraft.screen != null || target == null) {
            KEYS.forEach((key, held) -> held.use(new TvEvent(Kind.KEY_UP, 0, 0, key, 0, 0)));
            KEYS.clear();
        }
    }

    /** Forgets everything, because the player went to another world. */
    static void reset() {
        pressed = null;
        pointed = null;
        KEYS.clear();
    }

    private static void send(Tv tv, Kind kind, Vec2 place, int key) {
        tv.use(new TvEvent(kind, place.x, place.y, key, 0, 0));
    }
}
