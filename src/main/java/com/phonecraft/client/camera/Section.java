package com.phonecraft.client.camera;

import com.mojang.blaze3d.vertex.VertexBuffer;
import com.phonecraft.camera.CameraWatch;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunkSection;

/** What the server sent about 16 blocks each way near a camera, and what is drawn of it. The blocks do not change once they are here. */
final class Section {
    private static final int SIZE = 16;

    final SectionPos position;
    final LevelChunkSection blocks;
    private final DataLayer[] light = new DataLayer[LightLayer.values().length];
    /** The block entities that something draws. */
    final List<BlockEntity> blockEntities = new ArrayList<>();
    /** Taken over from the section that was here before, so that nothing disappears while the new one is built. */
    Map<RenderType, VertexBuffer> meshes = Map.of();

    Section(SectionPos position, RegistryFriendlyByteBuf data, ClientLevel level) {
        this.position = position;
        blocks = new LevelChunkSection(level.registryAccess().registryOrThrow(Registries.BIOME));
        blocks.read(data);
        for (int i = 0; i < light.length; i++) {
            int value = data.readByte();
            if (value == CameraWatch.DETAILED) {
                byte[] values = new byte[DataLayer.SIZE];
                data.readBytes(values);
                light[i] = new DataLayer(values);
            } else {
                light[i] = new DataLayer(value);
            }
        }
        Map<BlockPos, CompoundTag> tags = new HashMap<>();
        while (data.readBoolean()) {
            tags.put(data.readBlockPos(), data.readNbt());
        }
        if (blocks.maybeHas(BlockState::hasBlockEntity)) {
            createBlockEntities(tags, level);
        }
    }

    private void createBlockEntities(Map<BlockPos, CompoundTag> tags, ClientLevel level) {
        var renderers = Minecraft.getInstance().getBlockEntityRenderDispatcher();
        for (int i = 0; i < SIZE * SIZE * SIZE; i++) {
            BlockState state = blocks.getBlockState(i & 15, i >> 8, i >> 4 & 15);
            if (!(state.getBlock() instanceof EntityBlock block)) {
                continue;
            }
            BlockPos pos = position.origin().offset(i & 15, i >> 8, i >> 4 & 15);
            try {
                BlockEntity blockEntity = block.newBlockEntity(pos, state);
                if (blockEntity != null && renderers.getRenderer(blockEntity) != null) {
                    blockEntity.setLevel(level);
                    if (tags.containsKey(pos)) {
                        blockEntity.loadWithComponents(tags.get(pos), level.registryAccess());
                    }
                    blockEntities.add(blockEntity);
                }
            } catch (RuntimeException e) {
                // One from another mod that needs to be in the world. The rest can still be shown.
            }
        }
    }

    BlockState block(BlockPos pos) {
        return blocks.getBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
    }

    int light(LightLayer layer, BlockPos pos) {
        return light[layer.ordinal()].get(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
    }

    void close() {
        meshes.values().forEach(VertexBuffer::close);
        meshes = Map.of();
    }
}
