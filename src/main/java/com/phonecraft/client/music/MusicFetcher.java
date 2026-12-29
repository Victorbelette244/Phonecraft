package com.phonecraft.client.music;

import com.mojang.logging.LogUtils;
import com.phonecraft.data.MusicFiles;
import com.phonecraft.music.Track;
import com.phonecraft.network.MusicPackets;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.JukeboxSong;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

/**
 * Gets the files of what is played. Discs come from the game itself. Songs that players added come from the server, and are kept
 * on this computer so that they need not come again.
 */
public final class MusicFetcher {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int PARTS_AT_ONCE = 8;
    /** How much to keep at hand, and on the disk. */
    private static final long MAX_MEMORY = 80_000_000;
    private static final long MAX_DISK = 2_000_000_000;

    /** The files at hand, the last used at the end. */
    private static final LinkedHashMap<String, byte[]> FILES = new LinkedHashMap<>(16, 0.75F, true);
    private static final Set<String> GONE = new HashSet<>();
    private static final Set<String> READING = new HashSet<>();
    private static final Map<String, Download> DOWNLOADS = new HashMap<>();
    /** Grows with every world, so that what was asked for in the last one is not mixed up with this one. */
    private static int world;

    private static final class Download {
        byte[] file;
        int received;
        int asked = 1;
    }

    private MusicFetcher() {}

    static Path folder() {
        return FMLPaths.GAMEDIR.get().resolve("phonecraft").resolve("cache").resolve("music");
    }

    /** The file of a track, or null while it loads or if it is gone. */
    static byte[] get(Track track) {
        String id = track.id();
        byte[] file = FILES.get(id);
        if (file == null && !GONE.contains(id) && !DOWNLOADS.containsKey(id) && READING.add(id)) {
            int asked = world;
            Path kept = folder().resolve(id.replace(':', '_'));
            ResourceLocation disc = track.isDisc() ? discFile(id) : null;
            CompletableFuture.supplyAsync(() -> track.isDisc() ? readDisc(disc) : readKept(kept, id), Util.ioPool()).thenAcceptAsync(read -> {
                if (asked != world) {
                    return;
                }
                READING.remove(id);
                if (read != null) {
                    keep(id, read);
                } else if (track.isDisc() || !Track.isHash(id)) {
                    GONE.add(id);
                } else {
                    DOWNLOADS.put(id, new Download());
                    PacketDistributor.sendToServer(new MusicPackets.LoadSong(id, 0));
                }
            }, Minecraft.getInstance());
        }
        return file;
    }

    /** Whether a track cannot be played. */
    static boolean isGone(Track track) {
        return GONE.contains(track.id());
    }

    static void markGone(String id) {
        GONE.add(id);
        FILES.remove(id);
    }

    /** Which part of a track is here, from 0 to 1. */
    public static float progress(Track track) {
        Download download = DOWNLOADS.get(track.id());
        return download == null || download.file == null ? FILES.containsKey(track.id()) ? 1 : 0
                : Math.min(1, (float) download.received * MusicFiles.PART / download.file.length);
    }

    private static void keep(String id, byte[] file) {
        FILES.put(id, file);
        while (FILES.size() > 1 && FILES.values().stream().mapToLong(other -> other.length).sum() > MAX_MEMORY) {
            FILES.pollFirstEntry();
        }
    }

    private static ResourceLocation discFile(String id) {
        Minecraft minecraft = Minecraft.getInstance();
        JukeboxSong song = minecraft.level.registryAccess().registryOrThrow(Registries.JUKEBOX_SONG).get(ResourceLocation.tryParse(id));
        WeighedSoundEvents sounds = song == null ? null : minecraft.getSoundManager().getSoundEvent(song.soundEvent().value().getLocation());
        Sound sound = sounds == null ? null : sounds.getSound(RandomSource.create());
        return sound == null ? null : sound.getPath();
    }

    private static byte[] readDisc(ResourceLocation path) {
        if (path == null) {
            return null;
        }
        try (InputStream in = Minecraft.getInstance().getResourceManager().open(path)) {
            return in.readAllBytes();
        } catch (IOException e) {
            LOGGER.warn("Could not read the sound {}", path, e);
            return null;
        }
    }

    private static byte[] readKept(Path path, String id) {
        try {
            if (Files.exists(path)) {
                byte[] file = Files.readAllBytes(path);
                if (MusicFiles.hash(file).equals(id)) {
                    Files.setLastModifiedTime(path, FileTime.fromMillis(System.currentTimeMillis()));
                    return file;
                }
            }
        } catch (IOException e) {
            LOGGER.warn("Could not read the song {}", path, e);
        }
        return null;
    }

    /** Keeps a file on the disk, and makes room for it. Called on another thread. */
    static void store(String id, byte[] file) {
        MusicFiles.write(folder().resolve(id), file);
        try (Stream<Path> files = Files.list(folder())) {
            List<Path> oldest = files.sorted(Comparator.comparingLong(path -> path.toFile().lastModified())).toList();
            long total = oldest.stream().mapToLong(path -> path.toFile().length()).sum();
            for (Path path : oldest) {
                if (total <= MAX_DISK) {
                    break;
                }
                total -= path.toFile().length();
                Files.deleteIfExists(path);
            }
        } catch (IOException e) {
            LOGGER.warn("Could not clean up {}", folder(), e);
        }
    }

    public static void receive(MusicPackets.SongPart packet) {
        String id = packet.id();
        Download download = DOWNLOADS.get(id);
        if (download == null) {
            return;
        }
        if (download.file == null && packet.size() > 0) {
            download.file = new byte[packet.size()];
        }
        int start = packet.part() * MusicFiles.PART;
        if (download.file == null || packet.size() != download.file.length || packet.part() != download.received
                || packet.data().length != Math.min(MusicFiles.PART, download.file.length - start)) {
            DOWNLOADS.remove(id);
            GONE.add(id);
            return;
        }
        System.arraycopy(packet.data(), 0, download.file, start, packet.data().length);
        download.received++;
        int parts = MusicFiles.parts(download.file.length);
        for (; download.asked < Math.min(parts, download.received + PARTS_AT_ONCE); download.asked++) {
            PacketDistributor.sendToServer(new MusicPackets.LoadSong(id, download.asked));
        }
        if (download.received < parts) {
            return;
        }
        int asked = world;
        CompletableFuture.supplyAsync(() -> {
            boolean right = MusicFiles.hash(download.file).equals(id);
            if (right) {
                store(id, download.file);
            }
            return right;
        }, Util.ioPool()).thenAcceptAsync(right -> {
            if (asked != world) {
                return;
            }
            DOWNLOADS.remove(id);
            if (right) {
                keep(id, download.file);
            } else {
                GONE.add(id);
            }
        }, Minecraft.getInstance());
    }

    static void clear() {
        world++;
        FILES.clear();
        GONE.clear();
        READING.clear();
        DOWNLOADS.clear();
    }
}
