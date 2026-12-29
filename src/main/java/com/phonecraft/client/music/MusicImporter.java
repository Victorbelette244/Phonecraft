package com.phonecraft.client.music;

import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.Device;
import com.phonecraft.data.MusicFiles;
import com.phonecraft.music.Track;
import com.phonecraft.network.MusicPackets;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

/** Adds songs from the player's computer to their library, one after the other. It goes on when the phone is put away. */
public final class MusicImporter {
    private static final List<String> EXTENSIONS = List.of(".mp3", ".ogg", ".oga", ".wav");
    /** Files with music that cannot be played, to say so instead of taking them for something else. */
    private static final List<String> OTHER_MUSIC = List.of(".m4a", ".aac", ".flac", ".wma", ".opus", ".aiff", ".aif", ".mid", ".midi");
    /** Nothing bigger is even read. The server has its own limit. */
    private static final long MAX_BYTES = 200L << 20;

    private static final class Import {
        final Path path;
        final Device device;
        Track track;
        byte[] file;
        int sent;

        Import(Path path, Device device) {
            this.path = path;
            this.device = device;
        }
    }

    private static final Deque<Import> QUEUE = new ArrayDeque<>();
    /** The one that is read or sent now, or null. */
    private static Import current;
    private static boolean choosing;
    /** What to say about the last file that went wrong, or null. */
    private static Component failure;

    private MusicImporter() {}

    /** The folder to put songs in, which is made if it is not there. */
    public static Path folder() {
        Path folder = FMLPaths.GAMEDIR.get().resolve("phonecraft").resolve("music");
        try {
            Files.createDirectories(folder);
        } catch (IOException e) {
            return folder; // It then shows as empty.
        }
        return folder;
    }

    public static List<Path> files() {
        try (Stream<Path> files = Files.list(folder())) {
            return files.filter(file -> hasExtension(file, EXTENSIONS)).sorted().toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    /** Whether a file is music, also if it is of a kind that cannot be played. */
    public static boolean isMusic(Path file) {
        return hasExtension(file, EXTENSIONS) || hasExtension(file, OTHER_MUSIC);
    }

    private static boolean hasExtension(Path file, List<String> extensions) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        return extensions.stream().anyMatch(name::endsWith);
    }

    /** Whether the player can add songs with the device in use. Files come from the computer of the player whose game runs it. */
    public static boolean refuse() {
        if (Device.current().isUsedByOther()) {
            ClientPhone.showNotice(Component.translatable("phonecraft.music.on_your_phone"));
            return true;
        }
        return false;
    }

    public static void add(List<Path> files) {
        for (Path file : files) {
            if (hasExtension(file, OTHER_MUSIC)) {
                ClientPhone.showNotice(Component.translatable("phonecraft.music.problem.kind"));
            } else {
                QUEUE.add(new Import(file, Device.current()));
            }
        }
        next();
    }

    /** Lets the player pick files in a window of their system, which must not hold up the game. */
    public static void choose() {
        if (choosing) {
            return;
        }
        choosing = true;
        Device device = Device.current();
        String title = Component.translatable("phonecraft.music.choose_title").getString().replaceAll("[\"'`$\\\\]", "");
        String folder = Path.of(System.getProperty("user.home")).toString() + File.separator;
        Thread thread = new Thread(() -> {
            String chosen = null;
            try {
                chosen = TinyFileDialogs.tinyfd_openFileDialog(title, folder, null, null, true);
            } finally {
                String paths = chosen;
                Minecraft.getInstance().execute(() -> {
                    choosing = false;
                    if (paths != null && Minecraft.getInstance().level != null) {
                        List<Path> files = Arrays.stream(paths.split("\\|")).map(Path::of).toList();
                        device.run(() -> {
                            List<Path> music = files.stream().filter(MusicImporter::isMusic).toList();
                            if (music.size() < files.size()) {
                                ClientPhone.showNotice(Component.translatable("phonecraft.music.problem.kind"));
                            }
                            add(music);
                        });
                    }
                });
            }
        }, "PhoneCraft file chooser");
        thread.setDaemon(true);
        thread.start();
    }

    /** What is being added, such as "Song.mp3 40%", or null. */
    public static Component status() {
        if (current == null) {
            return null;
        }
        String name = current.track == null ? current.path.getFileName().toString() : current.track.title();
        int percent = current.file == null ? 0 : (int) Math.min(100, 100L * current.sent * MusicFiles.PART / current.file.length);
        return Component.translatable(QUEUE.isEmpty() ? "phonecraft.music.adding" : "phonecraft.music.adding_more", name, percent, QUEUE.size());
    }

    private static void next() {
        if (current != null || QUEUE.isEmpty()) {
            return;
        }
        Import reading = QUEUE.poll();
        current = reading;
        CompletableFuture.supplyAsync(() -> read(reading), Util.ioPool()).thenAcceptAsync(problem -> {
            if (current != reading) {
                return; // Another world was opened since.
            }
            if (problem.isEmpty()) {
                PacketDistributor.sendToServer(new MusicPackets.AddSong(reading.track, reading.file.length));
            } else {
                finish(problem);
            }
        }, Minecraft.getInstance());
    }

    /** Reads all that the server wants to know. Returns what is wrong, or an empty text. */
    private static String read(Import reading) {
        try {
            if (Files.size(reading.path) > MAX_BYTES) {
                return "phonecraft.music.problem.too_big";
            }
            byte[] file = Files.readAllBytes(reading.path);
            SongStream stream = SongStream.open(file);
            long millis = stream.length() * 1000 / stream.rate();
            stream.seek(stream.length() / 2);
            if (stream.read() == null || millis < Track.MIN_MILLIS || millis > Track.MAX_MILLIS) {
                return "phonecraft.music.problem.broken";
            }
            SongTags tags = SongTags.of(file, stream, reading.path.getFileName().toString());
            Track track = new Track(MusicFiles.hash(file), tags.title(), tags.artist(), (int) millis);
            MusicFetcher.store(track.id(), file);
            reading.track = track;
            reading.file = file;
            return "";
        } catch (IOException e) {
            return "phonecraft.music.problem.broken";
        }
    }

    private static void finish(String problem) {
        Import done = current;
        current = null;
        done.device.run(() -> {
            if (!problem.isEmpty()) {
                failure = Component.translatable(problem, done.path.getFileName().toString());
            }
            // A problem would be missed if the next song hid it.
            if (QUEUE.isEmpty()) {
                ClientPhone.showNotice(failure == null ? Component.translatable("phonecraft.music.added", done.track.title()) : failure);
                failure = null;
            }
        });
        next();
    }

    public static void receive(MusicPackets.WantSong packet) {
        Import sending = current;
        if (sending == null || sending.track == null || !sending.track.id().equals(packet.id())) {
            return;
        }
        if (packet.before() == 0) {
            finish(packet.problem());
            return;
        }
        int parts = MusicFiles.parts(sending.file.length);
        for (; sending.sent < Math.min(parts, packet.before()); sending.sent++) {
            int start = sending.sent * MusicFiles.PART;
            PacketDistributor.sendToServer(new MusicPackets.SongPart(packet.id(), sending.sent, sending.file.length,
                    Arrays.copyOfRange(sending.file, start, Math.min(sending.file.length, start + MusicFiles.PART))));
        }
    }

    static void clear() {
        QUEUE.clear();
        current = null;
        failure = null;
    }
}
