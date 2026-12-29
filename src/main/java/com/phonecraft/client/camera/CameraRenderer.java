package com.phonecraft.client.camera;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.phonecraft.PhoneCraft;
import com.phonecraft.camera.CameraBlock;
import com.phonecraft.camera.CameraBlockEntity;
import com.phonecraft.camera.CameraLook;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.model.data.ModelData;

/**
 * A camera: the foot that stays, and the head that turns, with a light that is on while someone watches. In camouflage it
 * has no light, because that would give it away.
 */
public final class CameraRenderer implements BlockEntityRenderer<CameraBlockEntity> {
    private static final ModelLayerLocation LAYER = new ModelLayerLocation(PhoneCraft.id("security_camera"), "main");
    private static final ResourceLocation TEXTURE = PhoneCraft.id("textures/entity/security_camera.png");
    private static final int LIGHT_ON = 0xFFFF3B3B;
    private static final int LIGHT_OFF = 0xFF4A1A1E;

    private final ModelPart head;
    private final ModelPart lens;
    private final ModelPart lamp;
    private final BlockRenderDispatcher blocks;

    private CameraRenderer(BlockEntityRendererProvider.Context context) {
        ModelPart root = context.bakeLayer(LAYER);
        head = root.getChild("head");
        lens = root.getChild("lens");
        lamp = root.getChild("lamp");
        blocks = context.getBlockRenderDispatcher();
    }

    public static void register(IEventBus modBus) {
        modBus.addListener((EntityRenderersEvent.RegisterLayerDefinitions event) -> event.registerLayerDefinition(LAYER, CameraRenderer::shape));
        modBus.addListener((EntityRenderersEvent.RegisterRenderers event) ->
                event.registerBlockEntityRenderer(PhoneCraft.CAMERA_ENTITY.get(), CameraRenderer::new));
    }

    /** It looks towards positive z, and positive y is up. */
    private static LayerDefinition shape() {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("head", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-2, -2, -4, 4, 4, 7)
                .texOffs(0, 11).addBox(-2.5F, 2, -4, 5, 1, 9), PartPose.ZERO);
        mesh.getRoot().addOrReplaceChild("lens", CubeListBuilder.create()
                .texOffs(22, 0).addBox(-1.5F, -1.5F, 3, 3, 3, 1), PartPose.ZERO);
        mesh.getRoot().addOrReplaceChild("lamp", CubeListBuilder.create()
                .texOffs(28, 26).addBox(1.1F, 1.1F, 2.6F, 0.6F, 0.6F, 0.6F), PartPose.ZERO);
        return LayerDefinition.create(mesh, 32, 32);
    }

    @Override
    public void render(CameraBlockEntity camera, float partialTick, PoseStack poses, MultiBufferSource buffers, int light, int overlay) {
        CameraLook look = camera.look();
        boolean plain = look.block().isEmpty() && !look.colors().on();
        if (plain) {
            BlockState state = camera.getBlockState();
            blocks.getModelRenderer().renderModel(poses.last(), buffers.getBuffer(RenderType.cutout()), state, blocks.getBlockModel(state), 1, 1, 1,
                    light, overlay, ModelData.EMPTY, RenderType.cutout());
        } else {
            CameraShape.of(look, camera).foot(poses, buffers.getBuffer(RenderType.cutout()), camera.getBlockState().getValue(CameraBlock.FACING), light);
        }
        poses.pushPose();
        poses.translate(0.5F, 0.5F, 0.5F);
        poses.mulPose(Axis.YP.rotationDegrees(-camera.shownYaw(partialTick)));
        poses.mulPose(Axis.XP.rotationDegrees(camera.shownPitch(partialTick)));
        if (!plain) {
            CameraShape.of(look, camera).head(poses, buffers.getBuffer(RenderType.cutout()), light);
        }
        VertexConsumer buffer = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        if (plain) {
            head.render(poses, buffer, light, overlay);
        }
        lens.render(poses, buffer, light, overlay);
        if (look.block().isEmpty()) {
            lamp.render(poses, buffer, camera.isWatched() ? LightTexture.FULL_BRIGHT : light, overlay, camera.isWatched() ? LIGHT_ON : LIGHT_OFF);
        }
        poses.popPose();
    }
}
