package com.phonecraft.camera;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/** Something to watch the world through from elsewhere: the block of a camera, or a player in a video call. */
public interface Viewpoint {
    /**
     * Where it is and where it looks. The hidden block and creature are what it is itself, and can be null. The turned is how
     * the structure is turned that it is on, and the facing is the side of that where it hangs.
     */
    record Place(ServerLevel level, BlockPos hiddenBlock, Entity hidden, Vec3 eye, Quaternionf turned, Direction facing, float yaw, float pitch, float zoom) {}

    /** Whether it is gone for good. */
    boolean isGone();

    /** Null while its chunk is not loaded, for example. This is asked once per tick. */
    Place place();

    /** Points it elsewhere, if that is possible from afar. */
    default void aim(float yaw, float pitch, float zoom) {}
}
