package com.phonecraft.network;

import com.phonecraft.PhoneItem;
import com.phonecraft.camera.BlockViewpoint;
import com.phonecraft.camera.CameraRegistry;
import com.phonecraft.camera.CameraWatch;
import com.phonecraft.camera.MotionSensor;
import com.phonecraft.camera.Viewpoint;
import com.phonecraft.data.MotionAlerts;
import com.phonecraft.data.PhoneStorage;
import com.phonecraft.data.Photo;
import com.phonecraft.data.PhotoFiles;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;

/**
 * Tells players when someone walks by a camera, with a photo. A server cannot draw, so the game of the player who is told
 * takes the photo: it gets what was around the camera at that moment, draws that out of sight, and sends the photo back.
 */
public final class AlertService {
    private static final int LOOK_INTERVAL = 5;
    /** Someone who was out of view for this long counts as walking by again. */
    private static final int AWAY_TICKS = 400;
    /** The least time between two alerts of one camera. Whoever comes in between is told about after it, if they are still there. */
    private static final int PAUSE_TICKS = 200;
    /** After this long without a photo, the alert goes without one. */
    private static final int PHOTO_TICKS = 300;
    private static final int MAX_NAMES = 3;

    private record Watcher(UUID camera, UUID player) {}

    /** What a camera saw, as far as one player was told. */
    private static final class Seen {
        final Map<UUID, Integer> people = new HashMap<>();
        int toldAt = -PAUSE_TICKS;
    }

    /** An alert that waits for its photo. The watch is null once everything for it was sent. */
    private static final class Waiting {
        final MotionAlerts.Alert alert;
        final int since;
        CameraWatch watch;

        Waiting(MotionAlerts.Alert alert, int since, CameraWatch watch) {
            this.alert = alert;
            this.since = since;
            this.watch = watch;
        }
    }

    private static final Map<Watcher, Seen> SEEN = new HashMap<>();
    /** By player. Each has one at a time. */
    private static final Map<UUID, Waiting> WAITING = new HashMap<>();

    private AlertService() {}

    static void tick(MinecraftServer server) {
        int now = server.getTickCount();
        for (Map.Entry<UUID, Waiting> entry : List.copyOf(WAITING.entrySet())) {
            Waiting waiting = entry.getValue();
            if (now - waiting.since > PHOTO_TICKS || server.getPlayerList().getPlayer(entry.getKey()) == null) {
                WAITING.remove(entry.getKey());
                finish(server, entry.getKey(), waiting.alert);
            } else if (waiting.watch != null && !waiting.watch.tick()) {
                waiting.watch = null;
            }
        }
        if (now % LOOK_INTERVAL == 0) {
            MotionAlerts.get(server).watched().forEach((camera, players) -> look(server, camera, players, now));
        }
    }

    private static void look(MinecraftServer server, UUID id, List<UUID> players, int now) {
        CameraRegistry.Camera camera = CameraRegistry.get(server).find(id);
        Viewpoint.Place place = camera == null ? null : BlockViewpoint.placeIfLoaded(server, camera);
        if (place == null) {
            return;
        }
        List<ServerPlayer> inView = MotionSensor.inView(place);
        for (UUID player : players) {
            Watcher watcher = new Watcher(id, player);
            if (!camera.isFor(player)) {
                MotionAlerts.get(server).set(player, id, false);
                SEEN.remove(watcher);
                continue;
            }
            Seen seen = SEEN.computeIfAbsent(watcher, key -> new Seen());
            seen.people.values().removeIf(last -> now - last > AWAY_TICKS);
            inView.forEach(person -> seen.people.computeIfPresent(person.getUUID(), (key, last) -> now));
            // Nobody needs to be told about themselves.
            List<ServerPlayer> fresh = inView.stream().filter(person -> !person.getUUID().equals(player) && !seen.people.containsKey(person.getUUID())).toList();
            if (!fresh.isEmpty() && now - seen.toldAt >= PAUSE_TICKS && !WAITING.containsKey(player)) {
                seen.toldAt = now;
                fresh.forEach(person -> seen.people.put(person.getUUID(), now));
                start(server, player, camera, MotionSensor.lookingAt(place, fresh.getFirst()), fresh, now);
            }
        }
    }

    /** Such as "Alex, Bea, Cody +2". */
    static String names(List<String> names) {
        String shown = String.join(", ", names.subList(0, Math.min(names.size(), MAX_NAMES)));
        return names.size() > MAX_NAMES ? shown + " +" + (names.size() - MAX_NAMES) : shown;
    }

    private static void start(MinecraftServer server, UUID to, CameraRegistry.Camera camera, Viewpoint.Place place, List<ServerPlayer> people, int now) {
        String who = names(people.stream().map(person -> person.getGameProfile().getName()).toList());
        MotionAlerts.Alert alert = new MotionAlerts.Alert(UUID.randomUUID(), camera.name(), who, System.currentTimeMillis(), false);
        ServerPlayer player = server.getPlayerList().getPlayer(to);
        if (player == null) {
            finish(server, to, alert);
            return;
        }
        PhoneService.send(player, new Packets.TakeStill(alert.id()));
        WAITING.put(to, new Waiting(alert, now, CameraWatch.still(player, alert.id(), place)));
    }

    /** The photo that was asked for. */
    static void receive(ServerPlayer player, Packets.StillPhoto packet) {
        Waiting waiting = WAITING.get(player.getUUID());
        if (waiting == null || !waiting.alert.id().equals(packet.alert()) || !Photo.isValid(packet.photo())) {
            return;
        }
        WAITING.remove(player.getUUID());
        MotionAlerts.Alert alert = waiting.alert;
        boolean saved = PhotoFiles.write(player.server, alert.id(), packet.photo());
        finish(player.server, player.getUUID(), new MotionAlerts.Alert(alert.id(), alert.camera(), alert.who(), alert.at(), saved));
    }

    private static void finish(MinecraftServer server, UUID to, MotionAlerts.Alert alert) {
        PhoneService.deleteFiles(server, MotionAlerts.get(server).add(to, alert));
        ServerPlayer player = server.getPlayerList().getPlayer(to);
        if (player != null) {
            phone(player).ifPresent(number -> PhoneService.send(player, new Packets.MotionAlert(number, alert)));
        }
    }

    /** The phone that tells its player: the first one they carry that has the Cameras app. */
    private static Optional<String> phone(ServerPlayer player) {
        PhoneStorage storage = PhoneStorage.get(player.server);
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            Optional<String> number = PhoneItem.number(inventory.getItem(slot));
            if (number.isPresent() && storage.apps(number.get()).stream().anyMatch(app -> app.hash().equals(StoreService.CAMERAS_HASH))) {
                return number;
            }
        }
        return Optional.empty();
    }

    static void clear() {
        SEEN.clear();
        WAITING.clear();
    }
}
