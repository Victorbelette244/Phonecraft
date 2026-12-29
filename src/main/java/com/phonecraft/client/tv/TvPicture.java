package com.phonecraft.client.tv;

import com.mojang.blaze3d.platform.GlStateManager;
import com.phonecraft.PhoneCraft;
import java.util.function.IntSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.lwjgl.opengl.GL11;

/** What a television shows, as a texture that can be drawn in the world and on the screen. */
abstract class TvPicture {
    final ResourceLocation texture;
    /** In units of the interface. The texture can have more pixels. */
    final int width;
    final int height;

    TvPicture(String number, String kind, int width, int height) {
        texture = PhoneCraft.id("tv/" + number + "/" + kind);
        this.width = width;
        this.height = height;
    }

    /** Where the top of the picture is in the texture: at 0 or, for something drawn by the graphics card, at 1. */
    abstract float top();

    void close() {
        Minecraft.getInstance().getTextureManager().release(texture);
    }

    /** Sharp pixels from close by, without a flicker from far away. */
    private static void filter() {
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
    }

    /** A texture that something else owns. */
    static final class Borrowed extends AbstractTexture {
        private final IntSupplier owner;

        Borrowed(IntSupplier owner) {
            this.owner = owner;
        }

        @Override
        public int getId() {
            return owner.getAsInt();
        }

        @Override
        public void setFilter(boolean blur, boolean mipmap) {
            bind();
            filter();
        }

        @Override
        public void releaseId() {}

        @Override
        public void load(ResourceManager resources) {}
    }
}
