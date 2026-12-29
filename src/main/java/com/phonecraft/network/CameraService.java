package com.phonecraft.network;

import com.phonecraft.camera.BlockViewpoint;
import com.phonecraft.camera.CameraRegistry;
import com.phonecraft.camera.CameraWatch;
import com.phonecraft.camera.Viewpoint;
import com.phonecraft.data.MotionAlerts;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringUtil;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Cameras on the server. A phone shows those of the player who holds it. A television shows those of the player who opened
 * them there, and then everyone at that television can watch and turn them, but only their owner can change who else may.
 */
public final class CameraService {
    /** How many cameras one player can watch at once, on televisions that their game runs for example. */
    private static final int MAX_WATCHED = 4;

    private record Viewer(UUID player, UUID camera) {}

    /** Counts the wrong codes of a player, so that nobody can find a camera by trying them all. */
    private static final class Guesses {
        private static final int MAX = 10;
        private static final long FORGET_MILLIS = 60_000;

        private int wrong;
        private long since;

        boolean mayTry() {
            if (System.currentTimeMillis() - since > FORGET_MILLIS) {
                wrong = 0;
            }
            return wrong < MAX;
        }

        void failed() {
            if (wrong++ == 0) {
                since = System.currentTimeMillis();
            }
        }
    }

    private static final Map<UUID, Guesses> GUESSES = new HashMap<>();
    private static final Map<Viewer, CameraWatch> WATCHES = new HashMap<>();

    private CameraService() {}

    /** The player whose cameras a device shows, or null if it shows none. */
    private static UUID user(ServerPlayer player, String number) {
        return PhoneService.heldPhone(player, number).isEmpty() ? TvService.cameraUser(number) : player.getUUID();
    }

    /** The player who just did something on a device, or null if nobody did. */
    private static UUID tapper(ServerPlayer player, String number, boolean byOther) {
        return byOther && PhoneService.heldPhone(player, number).isEmpty() ? TvService.lastUser(number) : player.getUUID();
    }

    /** The camera if this device shows it, or else null. */
    private static CameraRegistry.Camera shown(ServerPlayer player, String number, UUID id) {
        UUID user = user(player, number);
        CameraRegistry.Camera camera = CameraRegistry.get(player.server).find(id);
        return camera != null && user != null && camera.isFor(user) ? camera : null;
    }

    static void use(ServerPlayer player, Packets.UseCameras packet) {
        String number = packet.number();
        switch (packet.action()) {
            case OPEN -> TvService.setCameraUser(number, tapper(player, number, packet.byOther()));
            case REFRESH -> {}
            case LINK -> link(player, packet);
            case UNLINK -> packet.camera().map(CameraRegistry.get(player.server)::find).ifPresent(camera -> {
                UUID user = tapper(player, number, packet.byOther());
                if (user != null && user.equals(user(player, number))) {
                    CameraRegistry.get(player.server).unlink(camera, user);
                } else {
                    PhoneService.notice(player, "phonecraft.notice.not_your_list");
                }
            });
            case ALERTS_ON, ALERTS_OFF, OPEN_ALERTS, CLEAR_ALERTS -> {
                UUID user = tapper(player, number, packet.byOther());
                if (user != null && user.equals(user(player, number))) {
                    useAlerts(player, user, packet);
                } else {
                    PhoneService.notice(player, "phonecraft.notice.not_your_list");
                }
            }
            default -> packet.camera().map(CameraRegistry.get(player.server)::find).ifPresent(camera -> {
                if (camera.owner().equals(tapper(player, number, packet.byOther()))) {
                    change(player, camera, packet);
                } else {
                    PhoneService.notice(player, "phonecraft.notice.not_your_camera");
                }
            });
        }
        send(player, number);
    }

    private static void useAlerts(ServerPlayer player, UUID user, Packets.UseCameras packet) {
        MotionAlerts alerts = MotionAlerts.get(player.server);
        switch (packet.action()) {
            case ALERTS_ON, ALERTS_OFF -> packet.camera().map(id -> shown(player, packet.number(), id))
                    .ifPresent(camera -> alerts.set(user, camera.id(), packet.action() == Packets.UseCameras.Action.ALERTS_ON));
            case CLEAR_ALERTS -> PhoneService.deleteFiles(player.server, alerts.clear(user));
            default -> alerts.markSeen(user);
        }
        if (packet.action() == Packets.UseCameras.Action.OPEN_ALERTS || packet.action() == Packets.UseCameras.Action.CLEAR_ALERTS) {
            PhoneService.send(player, new Packets.AlertList(packet.number(), alerts.alerts(user)));
        }
    }

    /** Whether a photo belongs to an alert of the player whose cameras this device shows. */
    static boolean showsAlert(ServerPlayer player, String number, UUID photo) {
        UUID user = user(player, number);
        return user != null && MotionAlerts.get(player.server).hasPhoto(user, photo);
    }

    /** Links the camera with the typed code to the player who typed it. A television then shows the cameras of that player. */
    private static void link(ServerPlayer player, Packets.UseCameras packet) {
        UUID id = tapper(player, packet.number(), packet.byOther());
        ServerPlayer user = id == null ? null : player.server.getPlayerList().getPlayer(id);
        if (user == null) {
            return;
        }
        if (!GUESSES.computeIfAbsent(id, key -> new Guesses()).mayTry()) {
            PhoneService.notice(player, "phonecraft.notice.too_many_codes");
            return;
        }
        CameraRegistry registry = CameraRegistry.get(player.server);
        CameraRegistry.Camera camera = registry.findByCode(packet.text());
        if (camera == null) {
            GUESSES.get(id).failed();
            PhoneService.notice(player, "phonecraft.notice.no_such_camera");
        } else if (!registry.link(camera, id, user.getGameProfile().getName())) {
            PhoneService.notice(player, "phonecraft.notice.camera_full");
        } else {
            TvService.setCameraUser(packet.number(), id);
            PhoneService.notice(player, "phonecraft.notice.camera_linked");
        }
    }

    private static void change(ServerPlayer player, CameraRegistry.Camera camera, Packets.UseCameras packet) {
        CameraRegistry registry = CameraRegistry.get(player.server);
        Map<UUID, String> shared = new HashMap<>(camera.shared());
        switch (packet.action()) {
            case RENAME -> {
                String name = StringUtil.filterText(packet.text()).strip();
                if (!name.isEmpty()) {
                    registry.update(camera.named(name));
                }
            }
            case EVERYONE_ON -> registry.update(camera.shared(true, shared));
            case EVERYONE_OFF -> registry.update(camera.shared(false, shared));
            case SHARE -> {
                ServerPlayer friend = packet.player().map(player.server.getPlayerList()::getPlayer).orElse(null);
                if (friend != null && shared.size() < CameraRegistry.MAX_SHARED && !friend.getUUID().equals(camera.owner())) {
                    shared.put(friend.getUUID(), friend.getGameProfile().getName());
                    registry.update(camera.shared(camera.everyone(), shared));
                }
            }
            case UNSHARE -> {
                packet.player().ifPresent(shared::remove);
                registry.update(camera.shared(camera.everyone(), shared));
            }
            case FORGET -> registry.remove(camera.id());
            case MATCH_WALL -> {
                if (!registry.matchWall(player.server, camera)) {
                    PhoneService.notice(player, "phonecraft.notice.no_wall");
                }
            }
            case NEW_CODE -> registry.renewCode(camera);
            case OPEN, REFRESH, LINK, UNLINK, ALERTS_ON, ALERTS_OFF, OPEN_ALERTS, CLEAR_ALERTS -> throw new IllegalStateException();
        }
    }

    static void style(ServerPlayer player, Packets.StyleCamera packet) {
        CameraRegistry registry = CameraRegistry.get(player.server);
        CameraRegistry.Camera camera = registry.find(packet.camera());
        if (camera == null || !camera.owner().equals(tapper(player, packet.number(), packet.byOther()))) {
            PhoneService.notice(player, "phonecraft.notice.not_your_camera");
        } else if (!registry.setLook(player.server, camera, look -> packet.look())) {
            PhoneService.notice(player, "phonecraft.notice.camera_lost");
        }
        send(player, packet.number());
    }

    static void send(ServerPlayer player, String number) {
        UUID user = user(player, number);
        ServerPlayer known = user == null ? null : player.server.getPlayerList().getPlayer(user);
        boolean onPhone = !PhoneService.heldPhone(player, number).isEmpty();
        List<Packets.CameraInfo> cameras = known == null ? List.of() : CameraRegistry.get(player.server).visibleTo(user).stream().map(camera -> {
            boolean own = camera.owner().equals(user);
            return new Packets.CameraInfo(camera.id(), camera.name(), camera.ownerName(), own, own && onPhone ? camera.code() : "",
                    own || camera.shared().containsKey(user), own && camera.everyone(),
                    own ? camera.shared() : Map.of(), camera.dimension().location(), BlockPos.containing(camera.place()), camera.look(),
                    MotionAlerts.get(player.server).isOn(user, camera.id()));
        }).toList();
        PhoneService.send(player, new Packets.CameraList(number, known == null ? "" : known.getGameProfile().getName(), cameras,
                known == null ? 0 : MotionAlerts.get(player.server).unseen(user)));
    }

    static void watch(ServerPlayer player, Packets.WatchCamera packet) {
        Viewer viewer = new Viewer(player.getUUID(), packet.camera());
        Viewpoint viewpoint = shown(player, packet.number(), packet.camera()) != null ? new BlockViewpoint(player.server, packet.camera())
                : CallService.viewpoint(player, packet.number(), packet.camera());
        if (viewpoint == null) {
            // It may still be shown by another device of the same player. If not, the watch ends by itself.
            if (!WATCHES.containsKey(viewer)) {
                PhoneService.send(player, new Packets.CameraFeed(packet.camera(), Packets.CameraFeed.Kind.LOST, new byte[0]));
            }
            return;
        }
        CameraWatch watch = WATCHES.get(viewer);
        if (watch == null || packet.fresh()) {
            if (watch == null && WATCHES.keySet().stream().filter(other -> other.player.equals(player.getUUID())).count() >= MAX_WATCHED) {
                return;
            }
            watch = new CameraWatch(player, packet.camera(), viewpoint);
            WATCHES.put(viewer, watch);
        }
        watch.keep();
    }

    static void turn(ServerPlayer player, Packets.TurnCamera packet) {
        CameraWatch watch = WATCHES.get(new Viewer(player.getUUID(), packet.camera()));
        if (watch != null && shown(player, packet.number(), packet.camera()) != null) {
            watch.turn(packet.yaw(), packet.pitch(), packet.zoom());
        }
    }

    public static void onServerTick(ServerTickEvent.Post event) {
        WATCHES.values().removeIf(watch -> !watch.tick());
        AlertService.tick(event.getServer());
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        WATCHES.clear();
        GUESSES.clear();
        AlertService.clear();
    }
}
