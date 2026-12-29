package com.phonecraft.client.camera;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.phonecraft.client.AppArea;
import com.phonecraft.client.Device;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** What is seen from elsewhere, as large as the app area of the device in use. */
public final class ScenePicture {
    private static final int MAX_PIXELS = 1600;
    private static final int TV_PIXELS_PER_UNIT = 2;

    private ScenePicture() {}

    /** Must be called every tick to keep the picture with this id coming. */
    public static void tick(UUID id) {
        Scenes.watch(id).tick();
    }

    /** Returns false, and draws nothing, while there is no picture yet. */
    public static boolean draw(GuiGraphics graphics, UUID id) {
        TextureTarget picture = of(graphics, Scenes.watch(id));
        if (picture != null) {
            draw(graphics, picture);
        }
        return picture != null;
    }

    static TextureTarget of(GuiGraphics graphics, Scene scene) {
        double scale = Device.current().isTv() ? TV_PIXELS_PER_UNIT
                : graphics.pose().last().pose().getScale(new Vector3f()).x * Minecraft.getInstance().getWindow().getGuiScale();
        scale = Math.min(Math.max(1, scale), (double) MAX_PIXELS / Math.max(AppArea.width(), AppArea.height()));
        return scene.picture(Device.current().numberInUse(), (int) (AppArea.width() * scale), (int) (AppArea.height() * scale));
    }

    static void draw(GuiGraphics graphics, TextureTarget picture) {
        graphics.flush();
        RenderSystem.disableBlend();
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, picture.getColorTextureId());
        Matrix4f pose = graphics.pose().last().pose();
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        buffer.addVertex(pose, 0, 0, 0).setUv(0, 1);
        buffer.addVertex(pose, 0, AppArea.height(), 0).setUv(0, 0);
        buffer.addVertex(pose, AppArea.width(), AppArea.height(), 0).setUv(1, 0);
        buffer.addVertex(pose, AppArea.width(), 0, 0).setUv(1, 1);
        BufferUploader.drawWithShader(buffer.buildOrThrow());
        RenderSystem.enableBlend();
    }
}
