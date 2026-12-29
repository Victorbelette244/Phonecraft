package com.phonecraft.camera;

import com.phonecraft.tv.MovingStructures;
import java.util.Comparator;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import org.joml.Quaternionf;

/** The view of a camera block. The chunks around it stay loaded while someone watches. */
public final class BlockViewpoint implements Viewpoint {
    private static final TicketType<ChunkPos> TICKET = TicketType.create("phonecraft_camera", Comparator.comparingLong(ChunkPos::toLong), 60);
    private static final int TICKET_INTERVAL = 20;
    private static final int LAMP_INTERVAL = 10;

    private final MinecraftServer server;
    private final UUID id;
    private int age;
    private CameraBlockEntity block;

    public BlockViewpoint(MinecraftServer server, UUID id) {
        this.server = server;
        this.id = id;
    }

    @Override
    public boolean isGone() {
        return CameraRegistry.get(server).find(id) == null;
    }

    @Override
    public Place place() {
        CameraRegistry.Camera camera = CameraRegistry.get(server).find(id);
        ServerLevel level = camera == null ? null : server.getLevel(camera.dimension());
        if (level != null && age % TICKET_INTERVAL == 0) {
            ChunkPos chunk = new ChunkPos(BlockPos.containing(camera.place()));
            level.getChunkSource().addRegionTicket(TICKET, chunk, CameraWatch.RADIUS + 1, chunk);
        }
        block = level == null ? null : find(level, camera);
        if (block != null && age % LAMP_INTERVAL == 0) {
            block.watch();
        }
        age++;
        return block == null ? null : placeOf(level, block);
    }

    /** The view of a camera whose chunk is loaded anyway, or null. */
    public static Place placeIfLoaded(MinecraftServer server, CameraRegistry.Camera camera) {
        ServerLevel level = server.getLevel(camera.dimension());
        CameraBlockEntity found = level == null ? null : find(level, camera);
        return found == null ? null : placeOf(level, found);
    }

    private static CameraBlockEntity find(ServerLevel level, CameraRegistry.Camera camera) {
        return level.isLoaded(camera.block()) && level.getBlockEntity(camera.block()) instanceof CameraBlockEntity found
                && camera.id().equals(found.id()) ? found : null;
    }

    private static Place placeOf(ServerLevel level, CameraBlockEntity block) {
        MovingStructures.Structure on = MovingStructures.at(level, block.getBlockPos().getCenter());
        return new Place(level, block.getBlockPos(), null, MovingStructures.toWorld(level, block.getBlockPos().getCenter()),
                on == null ? new Quaternionf() : on.rotation(), block.getBlockState().getValue(CameraBlock.FACING), block.yaw(), block.pitch(), block.zoom());
    }

    @Override
    public void aim(float yaw, float pitch, float zoom) {
        if (block != null && !block.isRemoved()) {
            block.aim(yaw, pitch, zoom);
        }
    }
}
