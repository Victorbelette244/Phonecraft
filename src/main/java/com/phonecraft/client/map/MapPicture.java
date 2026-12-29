package com.phonecraft.client.map;

import com.mojang.blaze3d.platform.NativeImage;
import com.phonecraft.PhoneCraft;
import com.phonecraft.lua.DrawCommand;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.MapColor;

/** A piece of the explored map as a texture, for an app that shows one. */
public final class MapPicture {
    private static final ResourceLocation ID = PhoneCraft.id("app_map");
    private static final int UNKNOWN = 0xFF30241E;
    private static final int UNKNOWN_DOTS = 0xFF3A2C25;
    private static final long REFRESH_MILLIS = 500;

    private DrawCommand.Map shown;
    private DynamicTexture texture;
    private long drawnAt;

    public void draw(GuiGraphics graphics, DrawCommand.Map map) {
        long now = System.currentTimeMillis();
        if (!map.equals(shown) || now - drawnAt > REFRESH_MILLIS) {
            if (texture == null || shown == null || shown.width() != map.width() || shown.height() != map.height()) {
                texture = new DynamicTexture(map.width(), map.height(), false);
                Minecraft.getInstance().getTextureManager().register(ID, texture); // This also frees the old one.
            }
            paint(texture.getPixels(), map);
            texture.upload();
            shown = map;
            drawnAt = now;
        }
        graphics.blit(ID, map.x(), map.y(), 0, 0, map.width(), map.height(), map.width(), map.height());
    }

    private static void paint(NativeImage image, DrawCommand.Map map) {
        for (int y = 0; y < map.height(); y++) {
            int z = (int) Math.floor(map.centerZ() + (y - map.height() / 2) * map.blocksPerPixel());
            for (int x = 0; x < map.width(); x++) {
                byte color = ExploredMap.colorAt((int) Math.floor(map.centerX() + (x - map.width() / 2) * map.blocksPerPixel()), z);
                image.setPixelRGBA(x, y, color != 0 ? MapColor.getColorFromPackedId(color)
                        : (x / 2 + y / 2) % 4 == 0 ? UNKNOWN_DOTS : UNKNOWN);
            }
        }
    }

    public void close() {
        if (texture != null) {
            Minecraft.getInstance().getTextureManager().release(ID);
            texture = null;
            shown = null;
        }
    }
}
