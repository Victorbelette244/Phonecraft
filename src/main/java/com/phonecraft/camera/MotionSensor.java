package com.phonecraft.camera;

import com.phonecraft.tv.MovingStructures;
import java.util.Comparator;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Finds the players that a camera has in view, and points a photo at one of them. */
public final class MotionSensor {
    /** Half of how much a camera sees from top to bottom when it is not zoomed in, in degrees. The same as in its picture. */
    private static final float HALF_VIEW = 35;
    /** How much wider than high its view is, about as on a phone on its side. */
    private static final float WIDER = 4 / 3F;
    /** How far it notices anyone when it is not zoomed in. */
    private static final double RANGE = 24;
    private static final double MAX_RANGE = 64;
    /** How many blocks a photo shows from top to bottom at the place of the player. */
    private static final double PHOTO_HEIGHT = 4.5;

    private MotionSensor() {}

    /** The players in view with nothing in between, the nearest first. */
    public static List<ServerPlayer> inView(Viewpoint.Place place) {
        return place.level().players().stream().filter(player -> notices(place, player))
                .sorted(Comparator.comparingDouble(player -> distance(place, player))).toList();
    }

    public static boolean notices(Viewpoint.Place place, ServerPlayer player) {
        return !player.isSpectator() && !player.isInvisible() && player.isAlive()
                && distance(place, player) < Math.min(RANGE * place.zoom(), MAX_RANGE) && sees(place, player);
    }

    private static Vec3 middle(ServerPlayer player) {
        return MovingStructures.toWorld(player.level(), player.getBoundingBox().getCenter());
    }

    private static double distance(Viewpoint.Place place, ServerPlayer player) {
        return middle(player).distanceTo(place.eye());
    }

    private static boolean sees(Viewpoint.Place place, ServerPlayer player) {
        ServerLevel level = place.level();
        return List.of(player.getEyePosition(), player.getBoundingBox().getCenter(), player.position().add(0, 0.2, 0)).stream()
                .map(point -> MovingStructures.toWorld(level, point)).anyMatch(point -> isInView(place, point) && isClear(place, point, player));
    }

    /** Whether a point is in the picture of the camera, if nothing is in front of it. */
    public static boolean isInView(Viewpoint.Place place, Vec3 point) {
        Vector3f seen = rotation(place).conjugate().transform(point.subtract(place.eye()).toVector3f());
        float edge = -seen.z * (float) Math.tan(Math.toRadians(HALF_VIEW / place.zoom()));
        return seen.z < 0 && Math.abs(seen.y) <= edge && Math.abs(seen.x) <= edge * WIDER;
    }

    /** How the view is turned. Without that it looks north. */
    static Quaternionf rotation(Viewpoint.Place place) {
        return new Quaternionf(place.turned()).rotateYXZ(Mth.PI - place.yaw() * Mth.DEG_TO_RAD, -place.pitch() * Mth.DEG_TO_RAD, 0);
    }

    private static boolean isClear(Viewpoint.Place place, Vec3 point, ServerPlayer player) {
        // Towards the camera, because a line that starts within its block would end there.
        BlockHitResult hit = place.level().clip(new ClipContext(point, place.eye(), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(place.hiddenBlock());
    }

    /** The same place, but looking at a player from head to foot. */
    public static Viewpoint.Place lookingAt(Viewpoint.Place place, ServerPlayer player) {
        Vec3 way = middle(player).subtract(place.eye());
        Vector3f local = new Quaternionf(place.turned()).conjugate().transform(way.toVector3f());
        float yaw = (float) Math.toDegrees(Math.atan2(-local.x, local.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(local.y, Math.hypot(local.x, local.z)));
        double needed = Math.toDegrees(Math.atan(PHOTO_HEIGHT / 2 / Math.max(way.length(), 0.1)));
        float zoom = CameraBlockEntity.limitZoom((float) (HALF_VIEW / needed));
        return new Viewpoint.Place(place.level(), place.hiddenBlock(), place.hidden(), place.eye(), place.turned(), place.facing(), yaw, pitch, zoom);
    }
}
