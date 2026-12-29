package com.phonecraft.data;

import com.google.common.hash.Hashing;
import com.mojang.logging.LogUtils;
import com.phonecraft.lua.AppManifest;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;

/** The source text of installed apps, in the world folder, and how it is packed to travel to the server. */
public final class AppFiles {
    /** What fits in one packet to the server. */
    public static final int MAX_PACKED = 30_000;
    public static final int MAX_REQUEST = 400;

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final LevelResource FOLDER = new LevelResource("phonecraft/apps");

    private AppFiles() {}

    public static String hash(String source) {
        return Hashing.sha256().hashString(source, StandardCharsets.UTF_8).toString();
    }

    public static byte[] pack(String source) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DeflaterOutputStream out = new DeflaterOutputStream(bytes)) {
            out.write(source.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return bytes.toByteArray();
    }

    /** Empty when the data is broken or unpacks to more than an app may have. */
    public static Optional<String> unpack(byte[] packed) {
        try (InflaterInputStream in = new InflaterInputStream(new ByteArrayInputStream(packed))) {
            byte[] source = in.readNBytes(AppManifest.MAX_SOURCE + 1);
            return source.length > AppManifest.MAX_SOURCE ? Optional.empty()
                    : Optional.of(new String(source, StandardCharsets.UTF_8));
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    public static boolean write(MinecraftServer server, String source) {
        Path file = file(server, hash(source));
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, source);
            return true;
        } catch (IOException e) {
            LOGGER.error("Could not save app {}", file, e);
            return false;
        }
    }

    public static Optional<String> read(MinecraftServer server, String hash) {
        try {
            return Optional.of(Files.readString(file(server, hash)));
        } catch (IOException e) {
            LOGGER.error("Could not read app {}", hash, e);
            return Optional.empty();
        }
    }

    public static void delete(MinecraftServer server, String hash) {
        try {
            Files.deleteIfExists(file(server, hash));
        } catch (IOException e) {
            LOGGER.error("Could not delete app {}", hash, e);
        }
    }

    private static Path file(MinecraftServer server, String hash) {
        return server.getWorldPath(FOLDER).resolve(hash + ".lua");
    }
}
