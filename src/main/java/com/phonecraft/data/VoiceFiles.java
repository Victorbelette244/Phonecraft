package com.phonecraft.data;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;

/** The sounds of voice messages on the server's disk, one file each, inside the world folder. */
public final class VoiceFiles {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final LevelResource FOLDER = new LevelResource("phonecraft/voices");

    private VoiceFiles() {}

    public static boolean write(MinecraftServer server, UUID id, byte[] sound) {
        Path file = file(server, id);
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, sound);
            return true;
        } catch (IOException e) {
            LOGGER.error("Could not save voice message {}", file, e);
            return false;
        }
    }

    /** Returns nothing at all if the file is gone or not as it was written. */
    public static byte[] read(MinecraftServer server, UUID id) {
        Path file = file(server, id);
        try {
            if (Files.exists(file) && Files.size(file) <= VoiceNote.MAX_BYTES) {
                return Files.readAllBytes(file);
            }
        } catch (IOException e) {
            LOGGER.error("Could not read voice message {}", file, e);
        }
        return new byte[0];
    }

    public static void delete(MinecraftServer server, UUID id) {
        try {
            Files.deleteIfExists(file(server, id));
        } catch (IOException e) {
            LOGGER.error("Could not delete voice message {}", id, e);
        }
    }

    private static Path file(MinecraftServer server, UUID id) {
        return server.getWorldPath(FOLDER).resolve(id + ".voice");
    }
}
