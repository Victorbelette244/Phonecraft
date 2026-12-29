package com.phonecraft.data;

import com.mojang.logging.LogUtils;
import com.phonecraft.music.Track;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;

/** The files of the songs that players added, on the server's disk inside the world folder. Their names are their hashes. */
public final class MusicFiles {
    /** How much of a file goes in one packet. Packets to the server have a limit just above this. */
    public static final int PART = 30_000;

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final LevelResource FOLDER = new LevelResource("phonecraft/music");

    private MusicFiles() {}

    public static String hash(byte[] file) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(file));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // Every Java has it.
        }
    }

    public static int parts(int size) {
        return (size + PART - 1) / PART;
    }

    /** Where the file of a song is, which must have the id of one. */
    public static Path file(MinecraftServer server, String id) {
        if (!Track.isHash(id)) {
            throw new IllegalArgumentException("Not a song: " + id);
        }
        return server.getWorldPath(FOLDER).resolve(id + ".song");
    }

    /** Writes a file so that nobody ever finds half of it. Can be called on any thread. */
    public static boolean write(Path file, byte[] data) {
        try {
            Files.createDirectories(file.getParent());
            Path part = Files.createTempFile(file.getParent(), "new", ".part");
            try {
                Files.write(part, data);
                Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(part);
            }
            return true;
        } catch (IOException e) {
            LOGGER.error("Could not save song {}", file, e);
            return false;
        }
    }

    /** The size of a song's file in bytes, or 0 if it is not there. */
    public static int size(MinecraftServer server, String id) {
        try {
            Path file = file(server, id);
            return Files.exists(file) ? (int) Files.size(file) : 0;
        } catch (IOException e) {
            return 0;
        }
    }

    /** One part of a file, or nothing at all if it is gone. */
    public static byte[] read(MinecraftServer server, String id, int part) {
        Path path = file(server, id);
        if (!Files.exists(path)) {
            return new byte[0];
        }
        try (RandomAccessFile file = new RandomAccessFile(path.toFile(), "r")) {
            long start = (long) part * PART;
            if (start < 0 || start >= file.length()) {
                return new byte[0];
            }
            byte[] data = new byte[(int) Math.min(file.length() - start, PART)];
            file.seek(start);
            file.readFully(data);
            return data;
        } catch (IOException e) {
            LOGGER.error("Could not read song {}", path, e);
            return new byte[0];
        }
    }

    public static void delete(MinecraftServer server, String id) {
        try {
            Files.deleteIfExists(file(server, id));
        } catch (IOException e) {
            LOGGER.error("Could not delete song {}", id, e);
        }
    }
}
