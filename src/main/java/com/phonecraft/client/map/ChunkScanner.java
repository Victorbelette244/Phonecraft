package com.phonecraft.client.map;

import com.phonecraft.map.Land;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Reads the outside of a chunk: every block that can be seen from above or from one of the four sides. */
final class ChunkScanner {
    /** How far down the side of a tower or a cliff is kept. */
    private static final int MAX_DEPTH = 120;
    /** Below a roof that sticks out this far, the wall is still found. */
    private static final int OVERHANG = 3;
    private static final int LAVA = 0xE8681A;

    private final ClientLevel level;
    private final LevelChunk chunk;
    private final int startUnderRoof;
    private final BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();

    private ChunkScanner(ClientLevel level, LevelChunk chunk, int startUnderRoof) {
        this.level = level;
        this.chunk = chunk;
        this.startUnderRoof = startUnderRoof;
    }

    static ChunkModel scan(ClientLevel level, LevelChunk chunk, int startUnderRoof) {
        return new ChunkScanner(level, chunk, startUnderRoof).scan();
    }

    private ChunkModel scan() {
        int left = chunk.getPos().getMinBlockX();
        int back = chunk.getPos().getMinBlockZ();
        int size = 16 + 2 * OVERHANG;
        int[] lands = new int[size * size];
        for (int i = 0; i < lands.length; i++) {
            lands[i] = land(left + i % size - OVERHANG, back + i / size - OVERHANG);
        }
        ChunkModel.Builder builder = new ChunkModel.Builder();
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                int land = lands[(z + OVERHANG) * size + x + OVERHANG];
                int lowest = Land.kind(land) == Land.UNKNOWN ? 2 * level.getMaxBuildHeight() : Land.height(land);
                for (int nearZ = z; nearZ <= z + 2 * OVERHANG; nearZ++) {
                    for (int nearX = x; nearX <= x + 2 * OVERHANG; nearX++) {
                        int near = lands[nearZ * size + nearX];
                        if (Land.kind(near) != Land.UNKNOWN) {
                            lowest = Math.min(lowest, Land.height(near));
                        }
                    }
                }
                column(builder, left + x, back + z, land, Math.floorDiv(lowest, 2) - 1);
                builder.end();
            }
        }
        return builder.build();
    }

    // The surface to walk on

    /** Below trees and plants, but on top of roofs. */
    private int land(int x, int z) {
        LevelChunk chunk = x >> 4 == this.chunk.getPos().x && z >> 4 == this.chunk.getPos().z ? this.chunk
                : level.getChunkSource().getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false);
        if (chunk == null) {
            return Land.UNKNOWN;
        }
        ExploredMap.moveToTop(level, chunk, position.set(x, 0, z), startUnderRoof);
        int highestLeaf = Integer.MIN_VALUE;
        int lowestLeaf = 0;
        int lowestLog = Integer.MIN_VALUE;
        for (; position.getY() >= level.getMinBuildHeight(); position.move(0, -1, 0)) {
            int y = position.getY();
            BlockState state = chunk.getBlockState(position);
            if (state.isAir()) {
                continue;
            }
            if (state.is(BlockTags.LEAVES)) {
                highestLeaf = Math.max(highestLeaf, y);
                lowestLeaf = y;
                continue;
            }
            if (highestLeaf != Integer.MIN_VALUE && state.is(BlockTags.LOGS)) {
                lowestLog = y;
                continue;
            }
            VoxelShape shape = state.getCollisionShape(level, position);
            boolean passable = shape.isEmpty() || state.getBlock() instanceof FenceGateBlock || state.getBlock() instanceof DoorBlock;
            boolean water = passable && state.getFluidState().is(FluidTags.WATER);
            boolean danger = isDanger(state);
            if (passable && !water && !danger) {
                continue;
            }
            int height = 2 * y + (passable ? 2 : (int) Math.round(2 * shape.max(Direction.Axis.Y)));
            if (danger) {
                return Land.pack(Land.DANGER, height);
            }
            if (lowestLog == y + 1) {
                return Land.pack(Land.TREE, height);
            }
            if (highestLeaf != Integer.MIN_VALUE && 2 * lowestLeaf - height < 4) {
                return Land.pack(Land.GROUND, 2 * highestLeaf + 2); // A hedge: no room to walk below it.
            }
            return Land.pack(water ? Land.WATER : Land.GROUND, height);
        }
        return Land.UNKNOWN;
    }

    private static boolean isDanger(BlockState state) {
        return state.getFluidState().is(FluidTags.LAVA) || state.getBlock() instanceof BaseFireBlock
                || state.getBlock() instanceof CampfireBlock || state.is(Blocks.CACTUS) || state.is(Blocks.MAGMA_BLOCK)
                || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.WITHER_ROSE) || state.is(Blocks.POWDER_SNOW)
                || state.is(Blocks.COBWEB);
    }

    // What it looks like

    private void column(ChunkModel.Builder builder, int x, int z, int land, int lowest) {
        ExploredMap.moveToTop(level, chunk, position.set(x, 0, z), startUnderRoof);
        while (position.getY() > lowest && !isBlock(chunk.getBlockState(position))) {
            position.move(0, -1, 0);
        }
        int top = position.getY();
        // What lies flat on the top block or grows on it only gives it a color.
        int cover = 0;
        BlockState above = chunk.getBlockState(position.move(0, 1, 0));
        if (!above.isAir() && !above.canBeReplaced()) {
            cover = 0xFF000000 | BlockLooks.color(level, above, position, true);
        }
        builder.begin(land, top + 1);
        boolean belowAir = true;
        for (int y = top; y >= Math.max(Math.max(lowest, top - MAX_DEPTH), level.getMinBuildHeight()); y--) {
            BlockState state = chunk.getBlockState(position.setY(y));
            if (!isBlock(state)) {
                builder.air();
                belowAir = true;
                continue;
            }
            int side = color(state, y, false);
            if (belowAir) {
                builder.top(cover != 0 && y == top ? cover & 0xFFFFFF : color(state, y, true));
                belowAir = false;
            }
            builder.block(side);
        }
    }

    private boolean isBlock(BlockState state) {
        if (state.isAir() || state.is(BlockTags.LEAVES) || !state.getFluidState().isEmpty()) {
            return !state.isAir();
        }
        if (state.canBeReplaced() || state.getBlock() instanceof BushBlock) {
            return false;
        }
        VoxelShape shape = state.getShape(level, position);
        return !shape.isEmpty() && shape.max(Direction.Axis.Y) - shape.min(Direction.Axis.Y) > 0.3
                && Math.max(shape.max(Direction.Axis.X) - shape.min(Direction.Axis.X), shape.max(Direction.Axis.Z) - shape.min(Direction.Axis.Z)) > 0.2;
    }

    private int color(BlockState state, int y, boolean top) {
        if (state.getFluidState().is(FluidTags.LAVA)) {
            return LAVA;
        }
        if (state.getFluidState().is(FluidTags.WATER) && !state.isCollisionShapeFullBlock(level, position)) {
            return waterColor(y);
        }
        return BlockLooks.color(level, state, position, top);
    }

    /** The ground shows through shallow water. */
    private int waterColor(int y) {
        int water = level.getBiome(position).value().getWaterColor();
        int depth = 0;
        BlockState state = chunk.getBlockState(position);
        while (depth < 8 && position.getY() > level.getMinBuildHeight() && state.getFluidState().is(FluidTags.WATER)) {
            depth++;
            state = chunk.getBlockState(position.move(0, -1, 0));
        }
        int floor = BlockLooks.color(level, state, position, true);
        position.setY(y);
        return WorldPicture.mix(WorldPicture.mix(floor, water, 0.55 + depth * 0.05), 0x10206A, depth * 0.045);
    }
}
