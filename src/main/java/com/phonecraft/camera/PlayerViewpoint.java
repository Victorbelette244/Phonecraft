package com.phonecraft.camera;

import com.phonecraft.tv.MovingStructures;
import java.util.function.Supplier;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/** What the phone of a player films in a video call: the player from the front, or what they look at. */
public final class PlayerViewpoint implements Viewpoint {
    private static final double SELFIE_DISTANCE = 1.7;
    private static final double SELFIE_HEIGHT = 0.1;
    /** Space between the phone and a wall behind it. */
    private static final double WALL_GAP = 0.2;
    /** Closer than this shows nothing but the face. From within a block, the block itself does not show. */
    private static final double CLOSEST = 1.1;
    /** The phone is not held right above the head or below the feet, however far up or down the player looks. */
    private static final float SELFIE_PITCH = 20;

    private final Supplier<ServerPlayer> player;
    private final Supplier<Boolean> selfie;

    /** The supplier gives null once the player no longer films. */
    public PlayerViewpoint(Supplier<ServerPlayer> player, Supplier<Boolean> selfie) {
        this.player = player;
        this.selfie = selfie;
    }

    @Override
    public boolean isGone() {
        return player.get() == null;
    }

    @Override
    public Place place() {
        ServerPlayer filming = player.get();
        if (filming == null || filming.isRemoved()) {
            return null;
        }
        Vec3 eye = MovingStructures.toWorld(filming.level(), filming.getEyePosition());
        if (!selfie.get()) {
            return new Place(filming.serverLevel(), null, filming, eye, new Quaternionf(), Direction.NORTH, filming.getYHeadRot(), filming.getXRot(), 1);
        }
        float pitch = Mth.clamp(filming.getXRot(), -SELFIE_PITCH, SELFIE_PITCH);
        Vec3 away = Vec3.directionFromRotation(pitch, filming.getYHeadRot());
        HitResult hit = filming.level().clip(new ClipContext(eye, eye.add(away.scale(SELFIE_DISTANCE + WALL_GAP)), ClipContext.Block.VISUAL,
                ClipContext.Fluid.NONE, filming));
        double free = hit.getType() == HitResult.Type.MISS ? SELFIE_DISTANCE : hit.getLocation().distanceTo(eye) - WALL_GAP;
        Vec3 phone = eye.add(away.scale(Math.max(free, CLOSEST))).add(0, SELFIE_HEIGHT, 0);
        return new Place(filming.serverLevel(), null, null, phone, new Quaternionf(), Direction.NORTH, filming.getYHeadRot() + 180, -pitch, 1);
    }
}
