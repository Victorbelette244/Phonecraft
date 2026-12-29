package com.phonecraft.client.app.lua;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import com.phonecraft.lua.DrawCommand;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

/** Draws the slime of the game on the flat screen of an app: its own model, with the texture of the player's resource pack. */
final class SlimePicture {
    private static final ResourceLocation TEXTURE = ResourceLocation.withDefaultNamespace("textures/entity/slime/slime.png");
    /** How wide and tall the slime is in blocks, and the height of the ground in models, where up is negative. */
    private static final float MODEL_SIZE = 0.5F;
    private static final float MODEL_GROUND = 1.5F;
    /** It is seen a little from above. */
    private static final float TILT = 18;

    private ModelPart inside;
    private ModelPart outside;

    void draw(GuiGraphics graphics, DrawCommand.Slime slime) {
        if (inside == null) {
            EntityModelSet models = Minecraft.getInstance().getEntityModels();
            inside = models.bakeLayer(ModelLayers.SLIME);
            outside = models.bakeLayer(ModelLayers.SLIME_OUTER);
        }
        graphics.flush();
        PoseStack poses = graphics.pose();
        poses.pushPose();
        poses.translate(slime.x(), slime.y(), 0);
        Matrix4f flat = new Matrix4f(poses.last().pose());

        // In front of everything that was drawn before. The light must not depend on how large the phone is.
        poses.translate(0, 0, slime.size() * 2F);
        poses.last().normal().identity();
        poses.mulPose(Axis.XP.rotationDegrees(-TILT));
        poses.mulPose(Axis.YP.rotationDegrees(slime.turn()));
        float unit = slime.size() / MODEL_SIZE;
        float thin = 1 / (float) Math.sqrt(slime.stretch());
        poses.scale(unit * thin, unit * slime.stretch(), -unit * thin);
        poses.translate(0, -MODEL_GROUND, 0);
        Lighting.setupForEntityInInventory();
        inside.render(poses, graphics.bufferSource().getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        graphics.flush();
        outside.render(poses, graphics.bufferSource().getBuffer(RenderType.entityTranslucent(TEXTURE)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        graphics.flush();
        Lighting.setupFor3DItems();
        poses.popPose();
        flatten(flat, slime.size() * 2 * Math.max(1, slime.stretch()));
    }

    /** Makes the drawing count as flat again, so that what comes after it is not hidden behind it. */
    private static void flatten(Matrix4f pose, float reach) {
        RenderSystem.colorMask(false, false, false, false);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_ALWAYS);
        RenderSystem.depthMask(true);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        buffer.addVertex(pose, -reach, -reach, 0).setColor(-1);
        buffer.addVertex(pose, -reach, reach, 0).setColor(-1);
        buffer.addVertex(pose, reach, reach, 0).setColor(-1);
        buffer.addVertex(pose, reach, -reach, 0).setColor(-1);
        BufferUploader.drawWithShader(buffer.buildOrThrow());
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.colorMask(true, true, true, true);
    }
}
