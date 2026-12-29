package com.phonecraft.tv;

import dev.ryanhcode.sable.companion.ClientSubLevelAccess;
import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import org.joml.Quaternionf;
import org.joml.Vector3d;

/**
 * Structures that move, from the Sable mod. Their blocks are stored somewhere far away in the same world, and only appear to
 * be where the structure is. So a position in the world has to be converted before it is compared with that of a block.
 * Without Sable, both are the same.
 */
public final class MovingStructures {
    private static final boolean PRESENT = ModList.get().isLoaded("sable");

    private MovingStructures() {}

    /** Where a point in the world, such as the eyes of a player, is among the stored blocks of the structure that has this block. */
    public static Vec3 toBlocks(Level level, BlockPos block, Vec3 point) {
        return PRESENT ? Sable.toBlocks(level, block, point) : point;
    }

    /** Where a point among stored blocks appears in the world. */
    public static Vec3 toWorld(Level level, Vec3 point) {
        return PRESENT ? Sable.toWorld(level, point) : point;
    }

    /**
     * Where a structure is: its blocks turn around the pivot, which appears at the position. The box is around those of
     * its blocks that are stored.
     */
    public record Structure(UUID id, Vector3d position, Vector3d pivot, Quaternionf rotation, float scale, AABB blocks) {}

    /** The structure that a stored block belongs to, or null. */
    public static Structure at(Level level, Vec3 stored) {
        return PRESENT ? Sable.at(level, stored) : null;
    }

    /** The structures that appear in a part of the world. */
    public static List<Structure> in(Level level, AABB area) {
        return PRESENT ? Sable.in(level, area) : List.of();
    }

    /** The same, but where they are drawn in this frame. Only for the client. */
    public static List<Structure> drawnIn(Level level, AABB area, float part) {
        return PRESENT ? Sable.drawnIn(level, area, part) : List.of();
    }

    /** Where the eyes of someone are in the world while a frame is drawn. */
    public static Vec3 eyes(Player player, float part) {
        return PRESENT ? Sable.eyes(player, part) : player.getEyePosition(part);
    }

    /** Which way someone looks in the world while a frame is drawn. */
    public static Vec3 look(Player player, float part) {
        return PRESENT ? Sable.look(player, part) : player.getViewVector(part);
    }

    /** Which way someone faces in the world, in degrees. In a seat on a structure, their own rotation is relative to the structure. */
    public static float yaw(Player player) {
        return PRESENT ? Sable.yaw(player) : player.getYRot();
    }

    /** Only loaded when Sable is there. */
    private static final class Sable {
        static Vec3 toBlocks(Level level, BlockPos block, Vec3 point) {
            SubLevelAccess structure = SableCompanion.INSTANCE.getContaining(level, block);
            // Someone who sits on a structure can be stored among its blocks as well.
            Vec3 inWorld = toWorld(level, point);
            return structure == null ? inWorld : structure.logicalPose().transformPositionInverse(inWorld);
        }

        static Vec3 toWorld(Level level, Vec3 point) {
            return SableCompanion.INSTANCE.projectOutOfSubLevel(level, point);
        }

        static Structure at(Level level, Vec3 stored) {
            SubLevelAccess structure = SableCompanion.INSTANCE.getContaining(level, stored);
            return structure == null ? null : describe(structure);
        }

        static List<Structure> drawnIn(Level level, AABB area, float part) {
            List<Structure> found = new ArrayList<>();
            SableCompanion.INSTANCE.getAllIntersecting(level, new BoundingBox3d(area)).forEach(structure -> found.add(
                    describe(structure, structure instanceof ClientSubLevelAccess client ? client.renderPose(part) : structure.logicalPose())));
            return found;
        }

        static List<Structure> in(Level level, AABB area) {
            List<Structure> found = new ArrayList<>();
            SableCompanion.INSTANCE.getAllIntersecting(level, new BoundingBox3d(area)).forEach(structure -> found.add(describe(structure)));
            return found;
        }

        private static Structure describe(SubLevelAccess structure) {
            return describe(structure, structure.logicalPose());
        }

        private static Structure describe(SubLevelAccess structure, Pose3dc pose) {
            return new Structure(structure.getUniqueId(), new Vector3d(pose.position()), new Vector3d(pose.rotationPoint()),
                    new Quaternionf(pose.orientation()), (float) pose.scale().x(),
                    structure.boundingBox().transformInverse(pose, new BoundingBox3d()).toMojang());
        }

        static Vec3 eyes(Player player, float part) {
            return toWorld(player.level(), SableCompanion.INSTANCE.getEyePositionInterpolated(player, part));
        }

        static Vec3 look(Player player, float part) {
            SubLevelAccess structure = SableCompanion.INSTANCE.getVehicleSubLevel(player);
            Vec3 look = player.getViewVector(part);
            return structure == null ? look : structure.logicalPose().transformNormal(look);
        }

        static float yaw(Player player) {
            SubLevelAccess structure = SableCompanion.INSTANCE.getVehicleSubLevel(player);
            if (structure == null) {
                return player.getYRot();
            }
            Vec3 facing = structure.logicalPose().transformNormal(Vec3.directionFromRotation(0, player.getYRot()));
            return (float) Math.toDegrees(Math.atan2(-facing.x, facing.z));
        }
    }
}
