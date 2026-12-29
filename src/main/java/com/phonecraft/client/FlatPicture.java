package com.phonecraft.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.util.function.BiConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.neoforge.client.ClientHooks;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.lwjgl.opengl.GL11;

/** Draws the interface of a device on a texture, to be shown on something that is not flat on the screen. */
public final class FlatPicture {
    private FlatPicture() {}

    /**
     * Must be called while no other drawing is going on. The target has to be as large as the interface, with the given
     * number of pixels per unit.
     */
    public static void draw(RenderTarget target, int scale, BiConsumer<GuiGraphics, PhoneUi.Clip> content) {
        draw(target, scale, false, content);
    }

    /** What is see-through can stay so. The colors on the target are then already darker by as much as they are see-through. */
    static void draw(RenderTarget target, int scale, boolean seeThrough, BiConsumer<GuiGraphics, PhoneUi.Clip> content) {
        Minecraft minecraft = Minecraft.getInstance();
        int width = target.width / scale;
        int height = target.height / scale;
        target.clear(Minecraft.ON_OSX);
        target.bindWrite(true);
        RenderSystem.backupProjectionMatrix();
        float far = ClientHooks.getGuiFarPlane();
        RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, width, height, 0, 1000, far), VertexSorting.ORTHOGRAPHIC_Z);
        Matrix4fStack view = RenderSystem.getModelViewStack();
        view.pushMatrix();
        view.translation(0, 0, 10000 - far);
        RenderSystem.applyModelViewMatrix();
        GuiGraphics graphics = new GuiGraphics(minecraft, minecraft.renderBuffers().bufferSource());
        content.accept(graphics, new PhoneUi.Clip(0, PhoneUi.STATUS_BAR * scale, scale, height * scale));
        graphics.flush();
        if (!seeThrough) {
            // Something see-through on the picture must not make a hole in the device.
            RenderSystem.colorMask(false, false, false, true);
            RenderSystem.clearColor(0, 0, 0, 1);
            RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT, Minecraft.ON_OSX);
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.clearColor(0, 0, 0, 0);
        }
        view.popMatrix();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.restoreProjectionMatrix();
        minecraft.getMainRenderTarget().bindWrite(true);
    }
}
