package com.phonecraft.client.camera;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.pipeline.VertexConsumerWrapper;

/** The triangles of one section, built on another thread and then handed to the graphics card. */
public final class SectionMesh {
    private static final int START_SIZE = 16_384;

    private final Map<RenderType, ByteBufferBuilder> memory = new HashMap<>();
    private final Map<RenderType, MeshData> meshes = new HashMap<>();
    private final List<ByteBufferBuilder> extra = new ArrayList<>();

    private SectionMesh() {}

    /** The sorting is for see-through blocks, from where the camera is in the section. */
    public static SectionMesh build(BlockAndTintGetter world, SectionPos section, VertexSorting sorting) {
        SectionMesh mesh = new SectionMesh();
        try {
            mesh.fill(world, section, sorting);
            return mesh;
        } catch (Throwable e) {
            mesh.close();
            throw e;
        }
    }

    private void fill(BlockAndTintGetter world, SectionPos section, VertexSorting sorting) {
        BlockRenderDispatcher renderer = Minecraft.getInstance().getBlockRenderer();
        Map<RenderType, BufferBuilder> builders = new HashMap<>();
        PoseStack poses = new PoseStack();
        RandomSource random = RandomSource.create();
        ModelBlockRenderer.enableCaching();
        try {
            for (BlockPos pos : BlockPos.betweenClosed(section.origin(), section.origin().offset(15, 15, 15))) {
                BlockState state = world.getBlockState(pos);
                if (state.isAir()) {
                    continue;
                }
                FluidState fluid = state.getFluidState();
                if (!fluid.isEmpty()) {
                    renderer.renderLiquid(pos, world, writer(builders, ItemBlockRenderTypes.getRenderLayer(fluid)), state, fluid);
                }
                if (state.getRenderShape() == RenderShape.MODEL) {
                    BakedModel model = renderer.getBlockModel(state);
                    ModelData data = model.getModelData(world, pos, state, world.getModelData(pos));
                    random.setSeed(state.getSeed(pos));
                    for (RenderType type : model.getRenderTypes(state, random, data)) {
                        poses.pushPose();
                        poses.translate(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
                        renderer.renderBatched(state, pos, world, poses, writer(builders, type), true, random, data, type);
                        poses.popPose();
                    }
                }
            }
        } finally {
            ModelBlockRenderer.clearCache();
        }
        builders.forEach((type, builder) -> {
            MeshData data = builder.build();
            if (data != null) {
                meshes.put(type, data);
                if (type == RenderType.translucent()) {
                    ByteBufferBuilder order = new ByteBufferBuilder(START_SIZE);
                    extra.add(order);
                    data.sortQuads(order, sorting);
                }
            }
        });
    }

    /** Hides the builder from Iris, which leaves the shade of corners and sides out of blocks that go straight into one, for its shaders to add. */
    private VertexConsumer writer(Map<RenderType, BufferBuilder> builders, RenderType type) {
        return new VertexConsumerWrapper(builder(builders, type)) {};
    }

    private BufferBuilder builder(Map<RenderType, BufferBuilder> builders, RenderType type) {
        return builders.computeIfAbsent(type, key -> new BufferBuilder(
                memory.computeIfAbsent(key, unused -> new ByteBufferBuilder(START_SIZE)), VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK));
    }

    /** Must be called on the thread that draws. Closes this. */
    public Map<RenderType, VertexBuffer> upload() {
        Map<RenderType, VertexBuffer> buffers = new HashMap<>();
        meshes.forEach((type, data) -> {
            VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
            buffer.bind();
            buffer.upload(data);
            buffers.put(type, buffer);
        });
        meshes.clear();
        VertexBuffer.unbind();
        close();
        return buffers;
    }

    public void close() {
        meshes.values().forEach(MeshData::close);
        meshes.clear();
        memory.values().forEach(ByteBufferBuilder::close);
        memory.clear();
        extra.forEach(ByteBufferBuilder::close);
        extra.clear();
    }
}
