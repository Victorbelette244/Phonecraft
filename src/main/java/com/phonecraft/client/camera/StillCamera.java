package com.phonecraft.client.camera;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.phonecraft.client.PhotoEncoder;
import com.phonecraft.client.PhotoTextures;
import com.phonecraft.data.Photo;
import com.phonecraft.network.Packets;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.network.PacketDistributor;

/** Takes the photo for an alert of a camera, out of sight of the player. */
public final class StillCamera {
    private static final int HEIGHT = Photo.MAX_PIXELS_HIGH;
    private static final int WIDTH = HEIGHT * 4 / 3;
    /** After this long, the photo is taken with what is there by then. */
    private static final long PATIENCE_MILLIS = 8000;

    /** The alert that the photo is for, or null. */
    private static UUID alert;
    private static long since;

    private StillCamera() {}

    public static void receive(Packets.TakeStill packet) {
        if (alert != null) {
            Scenes.forget(alert);
        }
        alert = packet.alert();
        since = System.currentTimeMillis();
        Scenes.watch(alert).keep();
    }

    /** Called before each frame, after what is around the cameras was drawn. */
    static void tick() {
        if (alert == null) {
            return;
        }
        Scene scene = Scenes.watch(alert);
        scene.keep();
        boolean late = System.currentTimeMillis() - since > PATIENCE_MILLIS;
        if (scene.state() != Scene.State.LIVE || !scene.isBuilt() && !late) {
            if (late) {
                clear();
            }
            return;
        }
        TextureTarget picture = scene.picture("", WIDTH, HEIGHT);
        if (picture != null) { // It is drawn in the frame after the one that first asks for it.
            send(alert, picture);
            clear();
        }
    }

    private static void send(UUID id, TextureTarget picture) {
        NativeImage image = image(picture);
        CompletableFuture.supplyAsync(() -> {
            try (image) {
                return PhotoEncoder.encode(image);
            }
        }, Util.backgroundExecutor()).thenAcceptAsync(photo -> {
            if (Minecraft.getInstance().getConnection() != null) {
                PhotoTextures.receive(id, photo); // So that it is there when the alert comes.
                PacketDistributor.sendToServer(new Packets.StillPhoto(id, photo));
            }
        }, Minecraft.getInstance());
    }

    static NativeImage image(TextureTarget picture) {
        NativeImage image = new NativeImage(picture.width, picture.height, false);
        RenderSystem.bindTexture(picture.getColorTextureId());
        image.downloadTexture(0, true);
        image.flipY();
        return image;
    }

    static void clear() {
        if (alert != null) {
            UUID done = alert;
            alert = null;
            Scenes.forget(done);
        }
    }
}
