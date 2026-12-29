package com.phonecraft.client.game;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.phonecraft.client.AppArea;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/** Draws the world of a game as large as the app area, in the middle of drawing an interface. */
final class ScenePainter implements AutoCloseable {
    private static final int MAX_PIXELS = 1600;

    interface World {
        void draw(Matrix4f view, Matrix4f projection);
    }

    private TextureTarget target;

    /** The view turns the world to the camera and moves it there. The angle is how much one sees from top to bottom. */
    void draw(GuiGraphics graphics, Matrix4f view, float angle, float near, float far, World world) {
        graphics.flush();
        int framebuffer = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int[] viewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
        boolean clipped = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        if (clipped) {
            GlStateManager._disableScissorTest();
        }
        // How many real pixels a unit takes on what is drawn on now.
        Matrix4f pose = graphics.pose().last().pose();
        double scale = Math.abs(pose.m00() * RenderSystem.getProjectionMatrix().m00()) * viewport[2] / 2;
        scale = Math.min(Math.max(1, scale), (double) MAX_PIXELS / Math.max(AppArea.width(), AppArea.height()));
        int width = (int) (AppArea.width() * scale);
        int height = (int) (AppArea.height() * scale);
        if (target == null) {
            target = new TextureTarget(width, height, true, Minecraft.ON_OSX);
        } else if (target.width != width || target.height != height) {
            target.resize(width, height, Minecraft.ON_OSX);
        }
        target.setClearColor(0, 0, 0, 1);
        target.clear(Minecraft.ON_OSX);
        target.bindWrite(true);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(true);
        RenderSystem.disableCull();
        RenderSystem.disableBlend();
        world.draw(view, new Matrix4f().setPerspective((float) Math.toRadians(angle), (float) width / height, near, far));
        Mesh.light(1, 1, 1);
        RenderSystem.depthMask(true);
        // The picture as a whole must not be see-through.
        RenderSystem.colorMask(false, false, false, true);
        RenderSystem.clearColor(0, 0, 0, 1);
        RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT, Minecraft.ON_OSX);
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.clearColor(0, 0, 0, 0);
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
        RenderSystem.viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
        if (clipped) {
            GlStateManager._enableScissorTest();
        }
        show(pose);
    }

    private void show(Matrix4f pose) {
        RenderSystem.disableBlend();
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, target.getColorTextureId());
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        buffer.addVertex(pose, 0, 0, 0).setUv(0, 1);
        buffer.addVertex(pose, 0, AppArea.height(), 0).setUv(0, 0);
        buffer.addVertex(pose, AppArea.width(), AppArea.height(), 0).setUv(1, 0);
        buffer.addVertex(pose, AppArea.width(), 0, 0).setUv(1, 1);
        BufferUploader.drawWithShader(buffer.buildOrThrow());
        RenderSystem.enableBlend();
    }

    /** What is drawn next only adds light to what is there. */
    static void addLight(boolean on) {
        if (on) {
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        } else {
            RenderSystem.disableBlend();
        }
        RenderSystem.depthMask(!on);
    }

    @Override
    public void close() {
        if (target != null) {
            target.destroyBuffers();
            target = null;
        }
    }
}
