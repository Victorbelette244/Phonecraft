package com.phonecraft.data;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;

/** Photos on the server's disk, one compressed file each, inside the world folder. */
public final class PhotoFiles {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final LevelResource FOLDER = new LevelResource("phonecraft/photos");

    private PhotoFiles() {}

    public static boolean write(MinecraftServer server, UUID id, byte[] photo) {
        Path file = file(server, id);
        try {
            Files.createDirectories(file.getParent());
            try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(file))) {
                out.write(photo);
            }
            return true;
        } catch (IOException e) {
            LOGGER.error("Could not save photo {}", file, e);
            return false;
        }
    }

    public static Optional<byte[]> read(MinecraftServer server, UUID id) {
        Path file = file(server, id);
        if (!Files.exists(file)) {
            return Optional.empty();
        }
        try (InputStream in = new GZIPInputStream(Files.newInputStream(file))) {
            byte[] photo = in.readNBytes(Photo.MAX_BYTES + 1);
            return Photo.isValid(photo) ? Optional.of(photo) : Optional.empty();
        } catch (IOException e) {
            LOGGER.error("Could not read photo {}", file, e);
            return Optional.empty();
        }
    }

    /** When a photo was stored, in milliseconds of real time. */
    public static long savedAt(MinecraftServer server, UUID id) {
        return file(server, id).toFile().lastModified();
    }

    public static void delete(MinecraftServer server, UUID id) {
        try {
            Files.deleteIfExists(file(server, id));
        } catch (IOException e) {
            LOGGER.error("Could not delete photo {}", id, e);
        }
    }

    private static Path file(MinecraftServer server, UUID id) {
        return server.getWorldPath(FOLDER).resolve(id + ".photo");
    }
}
