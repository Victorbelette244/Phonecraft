package com.phonecraft.client.map;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.phonecraft.client.ClientConfig;
import com.phonecraft.client.Theme;
import com.phonecraft.map.Land;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Shows the route in the world: arrows that float over the ground and move along it, and a pin over its end. */
public final class RouteTrail {
    private static final RenderType TYPE = RenderType.entitySolid(ResourceLocation.withDefaultNamespace("textures/misc/white.png"));

    private static final PixelSolid ARROW = new PixelSolid(2.4f, "#o",
            "....o....",
            "...o#o...",
            "..o###o..",
            ".o#####o.",
            "o###.###o",
            "o##...##o",
            "o#.....#o");
    private static final PixelSolid PIN = new PixelSolid(3, "#ow",
            "..ooooo..",
            ".o#####o.",
            "o##www##o",
            "o#wwwww#o",
            "o#wwwww#o",
            "o#wwwww#o",
            "o##www##o",
            ".o#####o.",
            "..o###o..",
            "..o###o..",
            "...o#o...",
            "...o#o...",
            "....o....");
    private static final PixelSolid RING = new PixelSolid(1, "#",
            "....#####....",
            "..##.....##..",
            ".#.........#.",
            ".#.........#.",
            "#...........#",
            "#...........#",
            "#...........#",
            "#...........#",
            "#...........#",
            ".#.........#.",
            ".#.........#.",
            "..##.....##..",
            "....#####....");

    private static final float ARROW_PIXEL = 1 / 11f;
    private static final float PIN_PIXEL = 1 / 9f;
    private static final float RING_PIXEL = 1 / 8f;
    /** In blocks. */
    private static final double SPACING = 1.75;
    private static final double LENGTH = 26;
    private static final double GROW_LENGTH = 2.5;
    private static final double SHRINK_LENGTH = 6;
    private static final double HOVER = 0.4;
    private static final double SPEED_PER_TICK = 0.09;
    /** From this distance on the pin grows, so that it looks as big as it does here. */
    private static final double PIN_DISTANCE = 14;
    private static final float MAX_PIN_SCALE = 7;

    /** The way that the lengths are of. */
    private static long[] path = {};
    /** How far each place is from the start, in blocks. */
    private static double[] lengths = {};
    /** How far along the player is. It follows the progress smoothly. */
    private static double walked;

    private RouteTrail() {}

    public static void render(RenderLevelStageEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || !Navigator.isGuiding() || !ClientConfig.ROUTE_ARROWS.get()
                || minecraft.options.hideGui) {
            return;
        }
        Vec3 camera = event.getCamera().getPosition();
        double time = minecraft.level.getGameTime() + (double) event.getPartialTick().getGameTimeDeltaPartialTick(false);
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        VertexConsumer out = buffers.getBuffer(TYPE);
        PoseStack poses = event.getPoseStack();
        poses.pushPose();
        poses.translate(-camera.x, -camera.y, -camera.z);
        arrows(poses, out, time);
        pin(poses, out, time, camera, minecraft.options.getEffectiveRenderDistance() * 16);
        poses.popPose();
        buffers.endBatch(TYPE);
    }

    private static void arrows(PoseStack poses, VertexConsumer out, double time) {
        if (path != Navigator.path()) {
            measure(Navigator.path());
        }
        if (path.length < 2) {
            return;
        }
        double progress = lengths[Math.min(Navigator.progress(), path.length - 1)];
        double frame = Minecraft.getInstance().getTimer().getRealtimeDeltaTicks();
        walked = Math.abs(progress - walked) > 8 ? progress : Mth.lerp(1 - Math.exp(-0.25 * frame), walked, progress);
        int color = Navigator.color();
        int light = Theme.mix(color, 0xFFFFFFFF, 0.45);
        int edge = Theme.mix(color, 0xFF000000, 0.35);
        double end = Math.min(walked + LENGTH, lengths[lengths.length - 1]);
        double first = (Math.ceil((walked - time * SPEED_PER_TICK) / SPACING)) * SPACING + time * SPEED_PER_TICK;
        for (double at = first; at < end; at += SPACING) {
            double scale = Math.min(smooth((at - walked) / GROW_LENGTH), smooth((walked + LENGTH - at) / SHRINK_LENGTH));
            scale = Math.min(scale, smooth((lengths[lengths.length - 1] - at) / GROW_LENGTH));
            if (scale < 0.02) {
                continue;
            }
            Vec3 place = pointAt(at);
            Vec3 ahead = pointAt(at + 0.5).subtract(pointAt(at - 0.5));
            poses.pushPose();
            poses.translate(place.x, place.y + HOVER + 0.07 * Math.sin(at * 1.1 - time * 0.12), place.z);
            poses.mulPose(Axis.YP.rotation((float) Math.atan2(-ahead.x, -ahead.z)));
            poses.mulPose(Axis.XP.rotation((float) Math.atan2(ahead.y, ahead.horizontalDistance())));
            float size = (float) scale * ARROW_PIXEL;
            poses.scale(size, size, size);
            ARROW.draw(poses, out, color, light, edge);
            poses.popPose();
        }
    }

    private static void pin(PoseStack poses, VertexConsumer out, double time, Vec3 camera, double farthest) {
        int land = ExploredMap.landAt(Navigator.targetX(), Navigator.targetZ());
        if (Land.kind(land) == Land.UNKNOWN) {
            return;
        }
        Vec3 ground = new Vec3(Navigator.targetX() + 0.5, Land.height(land) / 2.0, Navigator.targetZ() + 0.5);
        double distance = camera.distanceTo(ground);
        if (distance > farthest) {
            return;
        }
        int color = Navigator.color();
        int light = Theme.mix(color, 0xFFFFFFFF, 0.45);
        int edge = Theme.mix(color, 0xFF000000, 0.35);

        poses.pushPose();
        poses.translate(ground.x, ground.y + 0.08, ground.z);
        float ring = RING_PIXEL * (0.8f + 0.2f * Mth.sin((float) (time * 0.12 % Mth.TWO_PI)));
        poses.scale(ring, RING_PIXEL, ring);
        RING.draw(poses, out, light, color);
        poses.popPose();

        float scale = PIN_PIXEL * (float) Math.clamp(distance / PIN_DISTANCE, 1, MAX_PIN_SCALE);
        poses.pushPose();
        // Its tip, which is half its length below its middle, stays over the ground.
        poses.translate(ground.x, ground.y + 0.6 + 0.12 * Math.sin(time * 0.1) + 6.5 * scale, ground.z);
        poses.mulPose(Axis.YP.rotationDegrees((float) (time * 3 % 360)));
        poses.mulPose(Axis.XP.rotationDegrees(90));
        poses.scale(scale, scale, scale);
        PIN.draw(poses, out, color, light, 0xFFFFFFFF, edge);
        poses.popPose();
    }

    private static double smooth(double value) {
        double part = Math.clamp(value, 0, 1);
        return part * part * (3 - 2 * part);
    }

    private static void measure(long[] places) {
        path = places;
        lengths = new double[places.length];
        for (int i = 1; i < places.length; i++) {
            lengths[i] = lengths[i - 1] + Math.hypot(ChunkPos.getX(places[i]) - ChunkPos.getX(places[i - 1]),
                    ChunkPos.getZ(places[i]) - ChunkPos.getZ(places[i - 1]));
        }
    }

    /** The point of the way that is this far from its start. */
    private static Vec3 pointAt(double length) {
        int found = Arrays.binarySearch(lengths, Math.clamp(length, 0, lengths[lengths.length - 1]));
        int next = Math.clamp(found >= 0 ? found : -found - 1, 1, path.length - 1);
        return corner(next - 1).lerp(corner(next), Math.clamp((length - lengths[next - 1]) / (lengths[next] - lengths[next - 1]), 0, 1));
    }

    /** A place on the way, moved a little to make bends round, and high enough for the steps around it. */
    private static Vec3 corner(int index) {
        double x = 0;
        double z = 0;
        double y = 0;
        for (int i = index - 2; i <= index + 2; i++) {
            long place = place(i);
            x += ChunkPos.getX(place) + 0.5;
            z += ChunkPos.getZ(place) + 0.5;
        }
        for (int i = index - 1; i <= index + 1; i++) {
            y += Math.max(height(i - 1), Math.max(height(i), height(i + 1)));
        }
        return new Vec3(x / 5, y / 3, z / 5);
    }

    private static long place(int index) {
        return path[Math.clamp(index, 0, path.length - 1)];
    }

    private static double height(int index) {
        long place = place(index);
        return Land.height(ExploredMap.landAt(ChunkPos.getX(place), ChunkPos.getZ(place))) / 2.0;
    }
}
