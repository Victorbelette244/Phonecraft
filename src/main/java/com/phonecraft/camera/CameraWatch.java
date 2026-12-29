package com.phonecraft.camera;

import com.phonecraft.network.Packets;
import com.phonecraft.tv.MovingStructures;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.longs.Long2IntLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.zip.CRC32C;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.connection.ConnectionType;
import org.joml.Vector3f;

/**
 * One player who watches through one camera, or through the phone of another player in a video call. The game of the player may have none of the chunks there, so this sends what is around
 * the camera, separately from the chunks around the player: blocks and their light, creatures, and structures that move.
 */
public final class CameraWatch {
    /** How many chunks around the camera are sent. */
    public static final int RADIUS = 5;
    /** The same up and down, in sections of 16 blocks. */
    public static final int SECTIONS_UP = 4;
    public static final double SIGHT = RADIUS * 16;

    /** A value for light that says that every block has its own. */
    public static final int DETAILED = 16;

    /** The watch ends this many ticks after the client last asked for it. */
    private static final int KEEP_TICKS = 60;
    /** How long to wait for the block of the camera when its chunk is being loaded. */
    private static final int LOST_TICKS = 200;
    private static final int STRUCTURE_INTERVAL = 10;
    private static final int MAX_STRUCTURES = 16;
    private static final int MAX_SECTIONS_PER_STRUCTURE = 512;
    /** How much to send each tick, before the network compresses it. */
    private static final int BYTES_PER_TICK = 100_000;
    private static final int SECTIONS_PER_TICK = 40;
    /** Within this many ticks, every section is checked for changes. */
    private static final int CHECK_TICKS = 10;
    /** Sections with their middle this close belong to every photo. */
    private static final double NEAR = 28;
    /** From the middle of a section to its corners. */
    private static final double SECTION_REACH = 14;
    /** From the middle of a photo to its corners when it is not zoomed in, in degrees. */
    private static final double PHOTO_ANGLE = 50;
    /** Block entities with more than this are left out. */
    private static final int MAX_BLOCK_DATA = 200_000;

    private final ServerPlayer player;
    private final UUID id;
    private final Viewpoint viewpoint;
    /** Whether it is about one moment only, for a photo. */
    private final boolean still;
    private final Map<UUID, Group> groups = new HashMap<>();
    private final EntityFeed entities = new EntityFeed();
    private Group world;
    private int nextGroup = 1;
    private int age;
    private int keptAt;
    private int missingSince;
    private boolean told;
    private Viewpoint.Place place;

    /** Blocks that keep their places relative to each other: the world itself, or a structure that moves through it. */
    private static final class Group {
        final int index;
        final ServerLevel level;
        /** The sections that the client has, and a checksum of each. */
        final Long2IntLinkedOpenHashMap sent = new Long2IntLinkedOpenHashMap();
        /** The sections that it should get, those that matter most first. */
        final ArrayDeque<Long> waiting = new ArrayDeque<>();
        /** What the last search for sections was based on. */
        Object basis;
        /** Those still to be checked in this round. */
        LongArrayList round = new LongArrayList();
        MovingStructures.Structure structure;

        Group(int index, ServerLevel level) {
            this.index = index;
            this.level = level;
        }
    }

    public CameraWatch(ServerPlayer player, UUID id, Viewpoint viewpoint) {
        this(player, id, viewpoint, false);
    }

    private CameraWatch(ServerPlayer player, UUID id, Viewpoint viewpoint, boolean still) {
        this.still = still;
        this.player = player;
        this.id = id;
        this.viewpoint = viewpoint;
    }

    /** Sends what is around a place as it is at the first tick, and only what shows in a photo from there. It is over when all of that was sent. */
    public static CameraWatch still(ServerPlayer player, UUID id, Viewpoint.Place place) {
        return new CameraWatch(player, id, new Viewpoint() {
            @Override
            public boolean isGone() {
                return false;
            }

            @Override
            public Place place() {
                return place;
            }
        }, true);
    }

    /** The client still shows it. */
    public void keep() {
        keptAt = age;
    }

    public void turn(float yaw, float pitch, float zoom) {
        viewpoint.aim(yaw, pitch, zoom);
    }

    private RegistryFriendlyByteBuf buffer() {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(), player.registryAccess(), ConnectionType.NEOFORGE);
    }

    private void send(Packets.CameraFeed.Kind kind, RegistryFriendlyByteBuf data) {
        PacketDistributor.sendToPlayer(player, new Packets.CameraFeed(id, kind, ByteBufUtil.getBytes(data)));
    }

    /** Returns false when the watch is over. */
    public boolean tick() {
        age++;
        if (still) {
            return tickStill();
        }
        if (age - keptAt > KEEP_TICKS || player.hasDisconnected()) {
            return false;
        }
        place = viewpoint.place();
        if (place == null) {
            boolean gone = viewpoint.isGone();
            if (++missingSince == LOST_TICKS || gone && missingSince == 1) {
                send(Packets.CameraFeed.Kind.LOST, buffer());
                told = false;
            }
            return true;
        }
        missingSince = 0;
        if (world == null || world.level != place.level() || !told) {
            start(place.level());
        }
        Vec3 eye = place.eye();
        chooseWorld(eye);
        chooseStructures(eye);
        sendMotion(eye);
        sendSections();
        checkForChanges();
        return true;
    }

    private boolean tickStill() {
        if (player.hasDisconnected()) {
            return false;
        }
        if (world == null) {
            place = viewpoint.place();
            start(place.level());
            chooseWorld(place.eye());
            chooseStructures(place.eye());
            sendMotion(place.eye());
        }
        sendSections();
        if (allGroups().stream().anyMatch(group -> !group.waiting.isEmpty())) {
            return true;
        }
        send(Packets.CameraFeed.Kind.COMPLETE, buffer());
        return false;
    }

    /** Whether a section can be in the picture, or is so near that it matters for the light and the color of the air. */
    private boolean mayShow(SectionPos section) {
        Vec3 way = Vec3.atCenterOf(section.center()).subtract(place.eye());
        double distance = way.length();
        if (distance < NEAR) {
            return true;
        }
        Vec3 ahead = new Vec3(MotionSensor.rotation(place).transform(new Vector3f(0, 0, -1)));
        double angle = Math.toDegrees(Math.acos(Math.clamp(way.dot(ahead) / distance, -1, 1)));
        return angle < PHOTO_ANGLE / place.zoom() + Math.toDegrees(Math.asin(SECTION_REACH / distance));
    }

    /** Tells which kind of world it is, after which the client forgets what it had. */
    private void start(ServerLevel level) {
        groups.clear();
        entities.clear();
        world = new Group(0, level);
        told = true;
        RegistryFriendlyByteBuf data = buffer();
        data.writeResourceLocation(level.dimensionTypeRegistration().unwrapKey().orElseThrow().location());
        data.writeOptional(Optional.ofNullable(place.hiddenBlock()), BlockPos.STREAM_CODEC);
        send(Packets.CameraFeed.Kind.START, data);
    }

    // What to send

    private void chooseWorld(Vec3 eye) {
        SectionPos center = SectionPos.of(eye);
        if (center.equals(world.basis)) {
            return;
        }
        world.basis = center;
        List<SectionPos> wanted = new ArrayList<>();
        for (int x = -RADIUS; x <= RADIUS; x++) {
            for (int z = -RADIUS; z <= RADIUS; z++) {
                if (x * x + z * z > RADIUS * (RADIUS + 1)) {
                    continue;
                }
                for (int y = -SECTIONS_UP; y <= SECTIONS_UP; y++) {
                    SectionPos section = center.offset(x, y, z);
                    if (section.y() >= world.level.getMinSection() && section.y() < world.level.getMaxSection() && (!still || mayShow(section))) {
                        wanted.add(section);
                    }
                }
            }
        }
        wanted.sort(Comparator.comparingDouble(section -> section.distSqr(center)));
        choose(world, wanted);
    }

    private void chooseStructures(Vec3 eye) {
        boolean search = age % STRUCTURE_INTERVAL == 1;
        List<MovingStructures.Structure> near = MovingStructures.in(world.level, AABB.ofSize(eye, SIGHT * 2, SIGHT * 2, SIGHT * 2));
        Set<UUID> seen = new HashSet<>();
        for (MovingStructures.Structure structure : near) {
            Group group = groups.get(structure.id());
            if (group == null) {
                if (groups.size() >= MAX_STRUCTURES) {
                    continue;
                }
                group = new Group(nextGroup++, world.level);
                groups.put(structure.id(), group);
                search = true;
            }
            group.structure = structure;
            seen.add(structure.id());
        }
        groups.keySet().retainAll(seen);
        if (!search) {
            return;
        }
        for (Group group : groups.values()) {
            AABB box = group.structure.blocks();
            SectionPos from = SectionPos.of(BlockPos.containing(box.minX, box.minY, box.minZ));
            SectionPos to = SectionPos.of(BlockPos.containing(box.maxX, box.maxY, box.maxZ));
            // The box of a turned structure is larger than the structure, and changes while it turns. Empty sections in it do no harm.
            List<SectionPos> wanted = new ArrayList<>();
            for (int x = from.x(); x <= to.x(); x++) {
                for (int z = from.z(); z <= to.z(); z++) {
                    LevelChunk chunk = group.level.getChunkSource().getChunkNow(x, z);
                    for (int y = Math.max(from.y(), group.level.getMinSection()); chunk != null && y <= Math.min(to.y(), group.level.getMaxSection() - 1); y++) {
                        SectionPos section = SectionPos.of(x, y, z);
                        if (!chunk.getSection(chunk.getSectionIndexFromSectionY(y)).hasOnlyAir() || group.sent.containsKey(section.asLong())) {
                            wanted.add(section);
                        }
                    }
                }
            }
            if (wanted.size() <= MAX_SECTIONS_PER_STRUCTURE && !wanted.equals(group.basis)) {
                group.basis = wanted;
                choose(group, wanted);
            }
        }
    }

    private void choose(Group group, List<SectionPos> wanted) {
        Set<Long> keep = new HashSet<>();
        group.waiting.clear();
        for (SectionPos section : wanted) {
            keep.add(section.asLong());
            if (!group.sent.containsKey(section.asLong())) {
                group.waiting.add(section.asLong());
            }
        }
        LongArrayList gone = new LongArrayList();
        group.sent.keySet().forEach(section -> {
            if (!keep.contains(section)) {
                gone.add(section);
            }
        });
        if (!gone.isEmpty()) {
            gone.forEach(group.sent::remove);
            RegistryFriendlyByteBuf data = buffer();
            data.writeVarInt(group.index);
            data.writeLongArray(gone.toLongArray());
            send(Packets.CameraFeed.Kind.FORGET, data);
        }
    }

    // Sections

    private List<Group> allGroups() {
        List<Group> all = new ArrayList<>(groups.values());
        all.add(world);
        return all;
    }

    private void sendSections() {
        int bytes = 0;
        for (Group group : allGroups()) {
            // Those in chunks that are still being loaded go to the end of the line.
            for (int tries = Math.min(group.waiting.size(), SECTIONS_PER_TICK); tries > 0 && bytes < BYTES_PER_TICK; tries--) {
                long section = group.waiting.poll();
                RegistryFriendlyByteBuf data = write(group, section);
                if (data == null) {
                    if (!still) {
                        group.waiting.add(section);
                    }
                    continue;
                }
                bytes += data.readableBytes();
                group.sent.put(section, checksum(data));
                send(Packets.CameraFeed.Kind.SECTIONS, data);
            }
        }
    }

    /** Compares the sections that were sent with what they are now, some of them each tick. */
    private void checkForChanges() {
        for (Group group : allGroups()) {
            if (group.round.isEmpty()) {
                group.round = new LongArrayList(group.sent.keySet());
            }
            for (int count = Math.ceilDiv(group.sent.size(), CHECK_TICKS); count > 0 && !group.round.isEmpty(); count--) {
                long section = group.round.removeLong(group.round.size() - 1);
                RegistryFriendlyByteBuf data = group.sent.containsKey(section) ? write(group, section) : null;
                if (data == null) {
                    continue;
                }
                int checksum = checksum(data);
                if (checksum != group.sent.get(section)) {
                    group.sent.put(section, checksum);
                    send(Packets.CameraFeed.Kind.SECTIONS, data);
                }
            }
        }
    }

    private static int checksum(RegistryFriendlyByteBuf data) {
        CRC32C checksum = new CRC32C();
        checksum.update(data.array(), data.arrayOffset() + data.readerIndex(), data.readableBytes());
        return (int) checksum.getValue();
    }

    /** The group, the position, the blocks and biomes, both kinds of light, and the data of blocks such as signs. Null if it is not loaded. */
    private RegistryFriendlyByteBuf write(Group group, long packed) {
        SectionPos section = SectionPos.of(packed);
        LevelChunk chunk = group.level.getChunkSource().getChunkNow(section.x(), section.z());
        if (chunk == null) {
            return null;
        }
        RegistryFriendlyByteBuf data = buffer();
        data.writeVarInt(group.index);
        data.writeLong(packed);
        chunk.getSection(chunk.getSectionIndexFromSectionY(section.y())).write(data);
        for (LightLayer layer : LightLayer.values()) {
            var light = group.level.getLightEngine().getLayerListener(layer);
            DataLayer values = light.getDataLayerData(section);
            if (values == null) {
                data.writeByte(light.getLightValue(section.center()));
            } else if (values.isDefinitelyHomogenous()) {
                data.writeByte(values.get(0, 0, 0));
            } else {
                data.writeByte(DETAILED);
                data.writeBytes(values.getData());
            }
        }
        chunk.getBlockEntities().forEach((pos, blockEntity) -> {
            if (SectionPos.blockToSectionCoord(pos.getY()) == section.y() && data.readableBytes() < MAX_BLOCK_DATA) {
                CompoundTag tag = describe(blockEntity);
                if (!tag.isEmpty()) {
                    data.writeBoolean(true);
                    data.writeBlockPos(pos);
                    data.writeNbt(tag);
                }
            }
        });
        data.writeBoolean(false);
        return data;
    }

    private static CompoundTag describe(BlockEntity blockEntity) {
        try {
            return blockEntity.getUpdateTag(blockEntity.getLevel().registryAccess());
        } catch (RuntimeException e) { // from another mod
            return new CompoundTag();
        }
    }

    // What moves

    private void sendMotion(Vec3 eye) {
        RegistryFriendlyByteBuf data = buffer();
        data.writeVec3(eye);
        data.writeQuaternion(place.turned());
        data.writeEnum(place.facing());
        data.writeFloat(place.yaw());
        data.writeFloat(place.pitch());
        data.writeFloat(place.zoom());
        data.writeLong(world.level.getDayTime());
        data.writeFloat(world.level.getRainLevel(1));
        data.writeFloat(world.level.getThunderLevel(1));
        data.writeVarInt(groups.size());
        for (Group group : groups.values()) {
            data.writeVarInt(group.index);
            data.writeVec3(new Vec3(group.structure.position().x, group.structure.position().y, group.structure.position().z));
            data.writeVec3(new Vec3(group.structure.pivot().x, group.structure.pivot().y, group.structure.pivot().z));
            data.writeQuaternion(group.structure.rotation());
            data.writeFloat(group.structure.scale());
        }
        Map<UUID, Integer> indexes = new HashMap<>();
        groups.forEach((structure, group) -> indexes.put(structure, group.index));
        entities.write(data, world.level, eye, place.hidden(), groups.values().stream().map(group -> group.structure).toList(), indexes);
        send(Packets.CameraFeed.Kind.MOTION, data);
    }
}
