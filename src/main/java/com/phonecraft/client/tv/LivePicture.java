package com.phonecraft.client.tv;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.phonecraft.client.DeviceUi;
import com.phonecraft.client.FlatPicture;
import com.phonecraft.network.Packets;
import com.phonecraft.tv.TvTiles;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.FastColor;
import net.neoforged.neoforge.network.PacketDistributor;

/** The picture of a television that this game runs. It is drawn here, and sent to the others who see it. */
final class LivePicture extends TvPicture {
    /** Real pixels per unit, for the finer parts such as maps and websites. */
    private static final int SCALE = 2;

    private final String number;
    private final TextureTarget target;
    private TvTiles.Encoder encoder;

    LivePicture(String number, int width, int height) {
        super(number, "live", width, height);
        this.number = number;
        target = new TextureTarget(width * SCALE, height * SCALE, true, Minecraft.ON_OSX);
        Minecraft.getInstance().getTextureManager().register(texture, new Borrowed(target::getColorTextureId));
    }

    /** Must be called while no other drawing is going on. */
    void draw(DeviceUi ui, int mouseX, int mouseY, float partialTick) {
        FlatPicture.draw(target, SCALE, (graphics, clip) -> ui.render(graphics, mouseX, mouseY, partialTick, clip));
    }

    /** Makes the next picture go out as a whole. */
    void sendAll() {
        encoder = null;
    }

    void send(BlockPos pos) {
        if (encoder == null) {
            encoder = new TvTiles.Encoder(width, height);
        }
        byte[] tiles = encoder.encode(read());
        if (tiles != null) {
            PacketDistributor.sendToServer(new Packets.TvFrame(number, pos, width, height, tiles));
        }
    }

    /** The picture with one pixel per unit, the average of those it really has. */
    private short[] read() {
        int fullWidth = width * SCALE;
        int[] full;
        try (NativeImage image = new NativeImage(fullWidth, height * SCALE, false)) {
            RenderSystem.bindTexture(target.getColorTextureId());
            image.downloadTexture(0, false);
            full = image.getPixelsRGBA();
        }
        short[] picture = new short[width * height];
        for (int y = 0; y < height; y++) {
            int from = (height - 1 - y) * SCALE * fullWidth;
            for (int x = 0; x < width; x++) {
                int red = 0;
                int green = 0;
                int blue = 0;
                for (int i = 0; i < SCALE * SCALE; i++) {
                    int pixel = full[from + i / SCALE * fullWidth + x * SCALE + i % SCALE];
                    red += FastColor.ABGR32.red(pixel);
                    green += FastColor.ABGR32.green(pixel);
                    blue += FastColor.ABGR32.blue(pixel);
                }
                int count = SCALE * SCALE;
                picture[y * width + x] = (short) (red / count >> 3 << 11 | green / count >> 2 << 5 | blue / count >> 3);
            }
        }
        return picture;
    }

    @Override
    float top() {
        return 1;
    }

    @Override
    void close() {
        super.close();
        target.destroyBuffers();
    }
}
