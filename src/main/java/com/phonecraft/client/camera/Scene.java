package com.phonecraft.client.camera;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.phonecraft.camera.CameraBlockEntity;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.network.Packets;
import io.netty.buffer.Unpooled;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.util.Mth;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.connection.ConnectionType;
import org.joml.Quaternionf;
import org.joml.Vector3d;

/**
 * What is around a camera, as the server tells it, and the pictures of it. It is apart from the world that this game shows,
 * because the camera can be anywhere, also in another dimension.
 */
final class Scene {
    private static final long TICK_NANOS = 50_000_000;
    private static final long ABANDONED_MILLIS = 1500;
    private static final long SHOWN_MILLIS = 300;
    private static final long FRAME_MILLIS = 30;
    /** For this long after turning the camera here, what the server says about its direction can be out of date. */
    private static final long TURNING_MILLIS = 1000;
    /** Where no block can be. */
    private static final BlockPos NO_BLOCK = new BlockPos(0, Integer.MIN_VALUE / 2, 0);
    private static final int KEEP_INTERVAL = 10;
    private static final int TURN_INTERVAL = 2;

    enum State { CONNECTING, LIVE, LOST }

    /** One picture, for one device. */
    private static final class View {
        final TextureTarget target;
        long usedAt;
        long drawnAt;

        View(int width, int height) {
            target = new TextureTarget(width, height, true, Minecraft.ON_OSX);
        }
    }

    /** Where the camera is and where it looks. The rotation is that of the structure it is on. */
    private record Motion(Vec3 eye, Quaternionf rotation) {}

    private final UUID id;
    private final Map<String, View> views = new HashMap<>();
    final Map<Integer, SceneGroup> groups = new HashMap<>();
    final SceneEntities entities = new SceneEntities();
    private State state = State.CONNECTING;
    /** Whether this is about one moment, and all of that has come. */
    private boolean complete;
    private boolean asked;
    private long askedTick;
    private long usedAt = System.currentTimeMillis();

    // About its dimension
    DimensionType dimension;
    DimensionSpecialEffects effects;
    private BlockPos block;

    // What moves
    private Motion before;
    private Motion after;
    private long movedAt;
    private Direction facing = Direction.NORTH;
    long dayTime;
    float rain;
    float thunder;

    // Where it looks. The target is where it is turning to, which the shown direction follows.
    private float targetYaw;
    private float targetPitch;
    private float targetZoom = 1;
    private float yaw;
    private float pitch;
    private float zoom = 1;
    private long turnedAt;
    private boolean turned;
    private long followedAt;

    Scene(UUID id) {
        this.id = id;
    }

    State state() {
        return state;
    }

    float zoom() {
        return targetZoom;
    }

    // For photos

    /** Keeps it from being let go. */
    void keep() {
        usedAt = System.currentTimeMillis();
    }

    /** Whether nothing more comes from the server, so that there is no use in waiting for it. */
    boolean isComplete() {
        return complete;
    }

    /** Whether everything for a photo is there and ready to be drawn. */
    boolean isBuilt() {
        return complete && groups.values().stream().allMatch(SceneGroup::isBuilt) && entities.haveSkins();
    }

    // For the app

    /** Must be called every tick by the app that shows it. */
    void tick() {
        long now = Minecraft.getInstance().level.getGameTime();
        if (!asked || Math.abs(now - askedTick) >= KEEP_INTERVAL) {
            boolean fresh = !asked;
            ClientPhone.send(number -> new Packets.WatchCamera(number, id, fresh));
            asked = true;
            askedTick = now;
        }
        if (turned && now % TURN_INTERVAL == 0) {
            turned = false;
            ClientPhone.send(number -> new Packets.TurnCamera(number, id, targetYaw, targetPitch, targetZoom));
        }
    }

    void turn(float byYaw, float byPitch) {
        if (state == State.LIVE) {
            targetYaw = CameraBlockEntity.limitYaw(facing, targetYaw + byYaw);
            targetPitch = CameraBlockEntity.limitPitch(targetPitch + byPitch);
            turned = true;
            turnedAt = System.currentTimeMillis();
        }
    }

    void zoomBy(float factor) {
        if (state == State.LIVE) {
            targetZoom = CameraBlockEntity.limitZoom(targetZoom * factor);
            turned = true;
            turnedAt = System.currentTimeMillis();
        }
    }

    /** The picture for a device, or null while there is none. Asking for it is what keeps it going. */
    TextureTarget picture(String device, int width, int height) {
        usedAt = System.currentTimeMillis();
        View view = views.get(device);
        if (view == null || view.target.width != width || view.target.height != height) {
            if (view != null) {
                view.target.destroyBuffers();
            }
            view = new View(width, height);
            views.put(device, view);
        }
        view.usedAt = usedAt;
        return state == State.LIVE && view.drawnAt != 0 ? view.target : null;
    }

    boolean isAbandoned() {
        return System.currentTimeMillis() - usedAt > ABANDONED_MILLIS;
    }

    // From the server

    void receive(Packets.CameraFeed packet) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        RegistryFriendlyByteBuf data = new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(packet.data()), level.registryAccess(), ConnectionType.NEOFORGE);
        switch (packet.kind()) {
            case START -> {
                forget();
                dimension = level.registryAccess().registryOrThrow(Registries.DIMENSION_TYPE).get(data.readResourceLocation());
                effects = DimensionSpecialEffects.forType(dimension);
                block = data.readOptional(BlockPos.STREAM_CODEC).orElse(NO_BLOCK);
                groups.put(0, new SceneGroup(true));
            }
            case LOST -> {
                forget();
                state = State.LOST;
            }
            case COMPLETE -> complete = true;
            case SECTIONS -> {
                if (dimension != null) {
                    SceneGroup group = groups.computeIfAbsent(data.readVarInt(), index -> new SceneGroup(false));
                    group.add(new Section(SectionPos.of(data.readLong()), data, level));
                }
            }
            case FORGET -> {
                SceneGroup group = groups.get(data.readVarInt());
                if (group != null) {
                    for (long section : data.readLongArray()) {
                        group.remove(section);
                    }
                }
            }
            case MOTION -> {
                if (dimension != null) {
                    move(data, level);
                }
            }
        }
    }

    private void move(RegistryFriendlyByteBuf data, ClientLevel level) {
        Motion motion = new Motion(data.readVec3(), data.readQuaternion());
        boolean first = after == null;
        before = first || after.eye.distanceToSqr(motion.eye) > 64 ? motion : after;
        after = motion;
        movedAt = System.nanoTime();
        facing = data.readEnum(Direction.class);
        float newYaw = data.readFloat();
        float newPitch = data.readFloat();
        float newZoom = data.readFloat();
        if (System.currentTimeMillis() - turnedAt > TURNING_MILLIS) {
            targetYaw = newYaw;
            targetPitch = newPitch;
            targetZoom = newZoom;
        }
        if (first) {
            yaw = targetYaw;
            pitch = targetPitch;
            zoom = targetZoom;
        }
        dayTime = data.readLong();
        rain = data.readFloat();
        thunder = data.readFloat();
        Set<Integer> present = new HashSet<>(Set.of(0));
        for (int count = data.readVarInt(); count > 0; count--) {
            int index = data.readVarInt();
            present.add(index);
            Vec3 position = data.readVec3();
            Vec3 pivot = data.readVec3();
            SceneGroup.Placement placement = new SceneGroup.Placement(new Vector3d(position.x, position.y, position.z),
                    new Vector3d(pivot.x, pivot.y, pivot.z), data.readQuaternion(), data.readFloat());
            SceneGroup group = groups.computeIfAbsent(index, key -> new SceneGroup(false));
            group.before = group.after == SceneGroup.Placement.WORLD ? placement : group.after;
            group.after = placement;
        }
        groups.entrySet().removeIf(entry -> {
            if (present.contains(entry.getKey())) {
                return false;
            }
            entry.getValue().close();
            return true;
        });
        entities.read(data, level);
        state = State.LIVE;
    }

    private void forget() {
        groups.values().forEach(SceneGroup::close);
        groups.clear();
        entities.clear();
        dimension = null;
        before = null;
        after = null;
        complete = false;
        state = State.CONNECTING;
    }

    // Drawing

    boolean hasHeight(int section) {
        return section >= SectionPos.blockToSectionCoord(dimension.minY()) && section < SectionPos.blockToSectionCoord(dimension.minY() + dimension.height());
    }

    Surroundings surroundings(SectionPos middle, Section[] around, boolean isWorld) {
        return new Surroundings(middle, around, isWorld, block, dimension.minY(), dimension.height(), effects);
    }

    boolean isOwnBlock(BlockPos pos) {
        return pos.equals(block);
    }

    /** Called before each frame of the game, while nothing else is being drawn. */
    void draw() {
        long now = System.currentTimeMillis();
        views.values().removeIf(view -> {
            boolean gone = now - view.usedAt > ABANDONED_MILLIS;
            if (gone) {
                view.target.destroyBuffers();
            }
            return gone;
        });
        if (state != State.LIVE) {
            return;
        }
        float part = Math.clamp((System.nanoTime() - movedAt) / (float) TICK_NANOS, 0, 1);
        follow(now);
        Vec3 eye = before.eye.lerp(after.eye, part);
        groups.values().forEach(group -> group.build(this, SceneGroup.Placement.between(group.before, group.after, part).toBlocks(eye)));
        Quaternionf rotation = before.rotation.slerp(after.rotation, part, new Quaternionf())
                .rotateYXZ(Mth.PI - yaw * Mth.DEG_TO_RAD, -pitch * Mth.DEG_TO_RAD, 0);
        for (View view : views.values()) {
            if (now - view.usedAt <= SHOWN_MILLIS && now - view.drawnAt >= FRAME_MILLIS) {
                view.drawnAt = now;
                SceneRenderer.draw(this, view.target, eye, rotation, zoom, part);
            }
        }
    }

    private void follow(long now) {
        float share = 1 - (float) Math.exp(-(now - followedAt) / 80.0);
        followedAt = now;
        yaw += Mth.wrapDegrees(targetYaw - yaw) * share;
        pitch += (targetPitch - pitch) * share;
        zoom += (targetZoom - zoom) * share;
    }

    void close() {
        forget();
        views.values().forEach(view -> view.target.destroyBuffers());
        views.clear();
    }
}
