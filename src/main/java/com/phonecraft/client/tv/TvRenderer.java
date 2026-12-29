package com.phonecraft.client.tv;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import com.phonecraft.PhoneCraft;
import com.phonecraft.data.PhoneCase;
import com.phonecraft.tv.ScreenBlock;
import com.phonecraft.tv.ScreenBlockEntity;
import com.phonecraft.tv.TabletBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.FaceInfo;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;

/** Draws the picture of a television over all of its blocks at once. */
final class TvRenderer implements BlockEntityRenderer<ScreenBlockEntity> {
    /** How far the picture is in front of the glass. From far away that has to be more, or the two flicker. */
    private static final float IN_FRONT = 0.006F;
    private static final double FAR = 48;
    /** Half the sides of a case around a tablet, how wide its edge is, and what is missing at the corners, in sixteenths of a block. */
    private static final float CASE_LONG = 8.3F;
    private static final float CASE_SHORT = 6.3F;
    private static final float CASE_EDGE = 0.75F;
    private static final float CASE_CORNER = 0.4F;
    private static final float CASE_FRONT = -6.6F;
    private static final ResourceLocation WHITE = PhoneCraft.id("textures/item/white.png");
    /** Further than any television is shown, measured from its bottom left block. */
    private static final int VIEW_DISTANCE = 160;

    @Override
    public void render(ScreenBlockEntity screen, float partialTick, PoseStack poses, MultiBufferSource buffers, int light, int overlay) {
        PhoneCase phoneCase = screen.settings().phoneCase();
        if (phoneCase.on() && screen.getBlockState().getBlock() instanceof TabletBlock) {
            renderCase(screen.getBlockState(), phoneCase.color(), poses, buffers, light, overlay);
        }
        TvPicture picture = screen.isOrigin() && screen.isOn() ? TvClient.picture(screen) : null;
        if (picture == null) {
            return;
        }
        if (screen.isLaptop()) {
            renderLaptop(screen, picture, poses, buffers);
            return;
        }
        Direction right = ScreenBlock.right(screen.getBlockState());
        Direction front = screen.getBlockState().getValue(ScreenBlock.FACING);
        double away = screen.distance(Minecraft.getInstance().player) / FAR;
        float depth = screen.depth() / 16F - 0.5F + IN_FRONT * (float) Math.max(1, away * away);
        float middle = (screen.columns() - 1) / 2F;
        float middleX = 0.5F + front.getStepX() * depth + right.getStepX() * middle;
        float middleY = screen.rows() / 2F;
        float middleZ = 0.5F + front.getStepZ() * depth + right.getStepZ() * middle;
        float unit = (float) (1 / screen.scale() / 16);
        float halfWidth = picture.width * unit / 2;
        float halfHeight = picture.height * unit / 2;
        float left = halfWidth * right.getStepX();
        float leftZ = halfWidth * right.getStepZ();
        float top = picture.top();
        Matrix4f pose = poses.last().pose();
        VertexConsumer buffer = buffers.getBuffer(RenderType.text(picture.texture));
        corner(buffer, pose, middleX - left, middleY - halfHeight, middleZ - leftZ, 0, 1 - top);
        corner(buffer, pose, middleX + left, middleY - halfHeight, middleZ + leftZ, 1, 1 - top);
        corner(buffer, pose, middleX + left, middleY + halfHeight, middleZ + leftZ, 1, top);
        corner(buffer, pose, middleX - left, middleY + halfHeight, middleZ - leftZ, 0, top);
    }

    /** The picture on the lid, which leans back. */
    private static void renderLaptop(ScreenBlockEntity laptop, TvPicture picture, PoseStack poses, MultiBufferSource buffers) {
        double away = laptop.distance(Minecraft.getInstance().player) / FAR;
        float unit = (float) (1 / laptop.scale() / 16);
        float x = picture.width * unit / 2;
        float y = picture.height * unit / 2;
        float z = IN_FRONT * (float) Math.max(1, away * away * 2);
        float top = picture.top();
        poses.pushPose();
        poses.translate(0.5F, 0, 0.5F);
        poses.mulPose(Axis.YP.rotationDegrees(-laptop.getBlockState().getValue(ScreenBlock.FACING).toYRot()));
        poses.translate(0, LaptopModel.HINGE_Y / 16, (8 - LaptopModel.HINGE_Z) / 16);
        poses.mulPose(Axis.XP.rotationDegrees(-LaptopModel.LEAN));
        poses.translate(0, LaptopModel.DISPLAY_MIDDLE / 16, 0);
        Matrix4f pose = poses.last().pose();
        VertexConsumer buffer = buffers.getBuffer(RenderType.text(picture.texture));
        corner(buffer, pose, -x, -y, z, 0, 1 - top);
        corner(buffer, pose, x, -y, z, 1, 1 - top);
        corner(buffer, pose, x, y, z, 1, top);
        corner(buffer, pose, -x, y, z, 0, top);
        poses.popPose();
    }

    /** The edge of the case around a tablet on a wall. Its back cannot be seen there. */
    private static void renderCase(BlockState state, int color, PoseStack poses, MultiBufferSource buffers, int light, int overlay) {
        boolean upright = state.getValue(TabletBlock.UPRIGHT);
        float halfWidth = upright ? CASE_SHORT : CASE_LONG;
        float halfHeight = upright ? CASE_LONG : CASE_SHORT;
        poses.pushPose();
        poses.translate(0.5F, 0.5F, 0.5F);
        poses.mulPose(Axis.YP.rotationDegrees(-state.getValue(ScreenBlock.FACING).toYRot()));
        poses.scale(1 / 16F, 1 / 16F, 1 / 16F);
        VertexConsumer buffer = buffers.getBuffer(RenderType.entitySolid(WHITE));
        for (int side = -1; side <= 1; side += 2) {
            box(buffer, poses.last(), color, light, overlay, side * (halfWidth - CASE_EDGE / 2), 0, CASE_EDGE / 2, halfHeight - CASE_CORNER);
            box(buffer, poses.last(), color, light, overlay, 0, side * (halfHeight - CASE_EDGE / 2), halfWidth - CASE_CORNER, CASE_EDGE / 2);
        }
        poses.popPose();
    }

    /** A box on the wall, from its middle and half its size. The front looks south. */
    private static void box(VertexConsumer buffer, PoseStack.Pose pose, int color, int light, int overlay, float x, float y, float halfWidth, float halfHeight) {
        float[] ends = new float[6];
        ends[FaceInfo.Constants.MIN_X] = x - halfWidth;
        ends[FaceInfo.Constants.MIN_Y] = y - halfHeight;
        ends[FaceInfo.Constants.MIN_Z] = -8;
        ends[FaceInfo.Constants.MAX_X] = x + halfWidth;
        ends[FaceInfo.Constants.MAX_Y] = y + halfHeight;
        ends[FaceInfo.Constants.MAX_Z] = CASE_FRONT;
        for (Direction side : Direction.values()) {
            for (int i = 0; i < 4; i++) {
                FaceInfo.VertexInfo corner = FaceInfo.fromFacing(side).getVertexInfo(i);
                buffer.addVertex(pose, ends[corner.xFace], ends[corner.yFace], ends[corner.zFace]).setColor(0xFF000000 | color).setUv(0.5F, 0.5F)
                        .setOverlay(overlay).setLight(light).setNormal(pose, side.getStepX(), side.getStepY(), side.getStepZ());
            }
        }
    }

    private static void corner(VertexConsumer buffer, Matrix4f pose, float x, float y, float z, float u, float v) {
        buffer.addVertex(pose, x, y, z).setColor(0xFFFFFFFF).setUv(u, v).setLight(LightTexture.FULL_BRIGHT);
    }

    /** Draws a picture at the origin of the player's own screen, with a unit per unit. */
    static void drawFlat(GuiGraphics graphics, TvPicture picture) {
        graphics.flush();
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, picture.texture);
        Matrix4f pose = graphics.pose().last().pose();
        float top = picture.top();
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        buffer.addVertex(pose, 0, 0, 0).setUv(0, top);
        buffer.addVertex(pose, 0, picture.height, 0).setUv(0, 1 - top);
        buffer.addVertex(pose, picture.width, picture.height, 0).setUv(1, 1 - top);
        buffer.addVertex(pose, picture.width, 0, 0).setUv(1, top);
        BufferUploader.drawWithShader(buffer.buildOrThrow());
    }

    /** The bottom left block can be out of sight while the rest is not. */
    @Override
    public boolean shouldRenderOffScreen(ScreenBlockEntity screen) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return VIEW_DISTANCE;
    }

    @Override
    public AABB getRenderBoundingBox(ScreenBlockEntity screen) {
        return screen.isOrigin() ? screen.box() : new AABB(screen.getBlockPos());
    }
}
