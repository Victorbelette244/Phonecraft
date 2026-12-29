package com.phonecraft.client.tv;

import com.mojang.blaze3d.platform.NativeImage;
import com.phonecraft.network.Packets;
import com.phonecraft.tv.TvTiles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;

/** The picture of a television that someone else runs, put together from what they send. */
final class SentPicture extends TvPicture {
    private final DynamicTexture content;
    private boolean complete;

    SentPicture(String number, int width, int height) {
        super(number, "sent", width, height);
        content = new DynamicTexture(new NativeImage(width, height, true));
        Minecraft.getInstance().getTextureManager().register(texture, new Borrowed(content::getId));
    }

    /** Whether every part has arrived. */
    boolean isComplete() {
        NativeImage pixels = content.getPixels();
        for (int y = 0; y < height && !complete; y++) {
            for (int x = 0; x < width; x++) {
                if (pixels.getPixelRGBA(x, y) == 0) {
                    return false;
                }
            }
        }
        complete = true;
        return true;
    }

    void receive(Packets.TvFrame packet) {
        NativeImage pixels = content.getPixels();
        TvTiles.decode(packet.tiles(), width, height, (x, y, color) -> {
            int red = (color >> 11 & 31) * 255 / 31;
            int green = (color >> 5 & 63) * 255 / 63;
            int blue = (color & 31) * 255 / 31;
            pixels.setPixelRGBA(x, y, 0xFF000000 | blue << 16 | green << 8 | red);
        });
        content.upload();
    }

    @Override
    float top() {
        return 0;
    }

    @Override
    void close() {
        super.close();
        content.close();
    }
}
