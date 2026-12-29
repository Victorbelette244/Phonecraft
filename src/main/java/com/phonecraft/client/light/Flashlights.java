package com.phonecraft.client.light;

import com.phonecraft.PhoneCraft;
import com.phonecraft.PhoneItem;
import com.phonecraft.TabletItem;
import com.phonecraft.client.ClientConfig;
import com.phonecraft.network.Packets;
import com.phonecraft.tv.MovingStructures;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** The flashlights of phones and tablets in the hands of players. The light is only for the eyes: it does not keep monsters away. */
public final class Flashlights {
    public static final ResourceLocation APP = PhoneCraft.id("flashlight");
    public static final KeyMapping TOGGLE = new KeyMapping("key.phonecraft.flashlight", GLFW.GLFW_KEY_J, "key.categories.phonecraft");
    /** From further away, the light of others is not worth its cost. */
    private static final double SEEN_FROM = 96;
    /** The light meets the middle of the view at this distance. */
    private static final double AIM = 14;
    /** How much room there is between the lamp and a wall. */
    private static final double GAP = 0.12;

    private Flashlights() {}

    public static void register(IEventBus modBus, IEventBus bus) {
        modBus.addListener((RegisterKeyMappingsEvent event) -> event.register(TOGGLE));
        modBus.addListener(BeamRenderer::registerShaders);
        bus.addListener(BeamRenderer::onNameTag);
        bus.addListener((RenderLevelStageEvent event) -> {
            if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
                float part = event.getPartialTick().getGameTimeDeltaPartialTick(true);
                BeamRenderer.render(beams(event.getCamera().getPosition(), part), event.getCamera(), event.getModelViewMatrix(), event.getProjectionMatrix(), part);
            }
        });
    }

    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        while (TOGGLE.consumeClick()) {
            if (minecraft.player != null) {
                toggleHeld(minecraft.player);
            }
        }
        if (minecraft.level != null) {
            LitBlocks.INSTANCE.tick(minecraft.level, beams(minecraft.gameRenderer.getMainCamera().getPosition(), 1));
        }
    }

    public static void clear() {
        LitBlocks.INSTANCE.clear();
        BeamRenderer.close();
    }

    private static void toggleHeld(LocalPlayer player) {
        // One that shines goes off first, so that one press is enough to be in the dark.
        ItemStack main = player.getMainHandItem();
        ItemStack other = player.getOffhandItem();
        ItemStack stack = PhoneItem.isLit(other) && !PhoneItem.isLit(main) || !PhoneItem.is(main) ? other : main;
        if (PhoneItem.is(stack)) {
            toggle(stack);
        } else {
            player.displayClientMessage(Component.translatable("phonecraft.flashlight.hold"), true);
        }
    }

    /** Switches the light of a phone or tablet in the player's hand. Nothing happens in the first moment of a new one, which has no number yet. */
    public static void toggle(ItemStack stack) {
        PhoneItem.number(stack).ifPresent(number -> {
            boolean on = !PhoneItem.isLit(stack);
            PhoneItem.setLit(stack, on);
            PacketDistributor.sendToServer(new Packets.SetFlashlight(number, on));
        });
    }

    /** The lights to draw, the nearest first. */
    private static List<Beam> beams(Vec3 camera, float part) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        int most = ClientConfig.FLASHLIGHTS.get();
        if (level == null || most == 0) {
            return List.of();
        }
        List<Beam> beams = new ArrayList<>();
        for (AbstractClientPlayer player : level.players()) {
            InteractionHand hand = PhoneItem.isLit(player.getMainHandItem()) ? InteractionHand.MAIN_HAND
                    : PhoneItem.isLit(player.getOffhandItem()) ? InteractionHand.OFF_HAND : null;
            if (hand == null || player.isSpectator() || !player.isAlive()) {
                continue;
            }
            Beam beam = beam(player, hand, part);
            if (beam.from().distanceToSqr(camera) < SEEN_FROM * SEEN_FROM) {
                beams.add(beam);
            }
        }
        beams.sort(Comparator.comparingDouble(beam -> beam.from().distanceToSqr(camera)));
        return beams.size() > most ? beams.subList(0, most) : beams;
    }

    private static Beam beam(Player player, InteractionHand hand, float part) {
        Vec3 eyes = MovingStructures.eyes(player, part);
        Vec3 look = MovingStructures.look(player, part).normalize();
        // Looking straight up or down there is no right, but the body still has one.
        Vec3 right = Vec3.directionFromRotation(0, MovingStructures.yaw(player) + 90);
        Vec3 up = right.cross(look).normalize();
        boolean rightArm = player.getMainArm() == HumanoidArm.RIGHT == (hand == InteractionHand.MAIN_HAND);
        boolean ownEyes = player == Minecraft.getInstance().getCameraEntity() && Minecraft.getInstance().options.getCameraType().isFirstPerson();
        Vec3 lamp = eyes.add(right.scale(rightArm ? 0.3 : -0.3)).add(up.scale(ownEyes ? -0.22 : -0.35)).add(look.scale(ownEyes ? 0.25 : 0.6));
        // With the hand against a wall, the lamp must not be inside of it.
        BlockHitResult hit = player.level().clip(new ClipContext(eyes, lamp, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player));
        if (hit.getType() != HitResult.Type.MISS) {
            Vec3 way = lamp.subtract(eyes);
            lamp = eyes.add(way.normalize().scale(Math.max(0, hit.getLocation().distanceTo(eyes) - GAP)));
        }
        Vec3 direction = eyes.add(look.scale(AIM)).subtract(lamp).normalize();
        boolean tablet = player.getItemInHand(hand).getItem() instanceof TabletItem;
        return new Beam(player, lamp, direction, tablet ? 20 : 15, tablet ? 42 : 34);
    }
}
