package com.phonecraft.client.light;

import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.logging.LogUtils;
import com.phonecraft.client.camera.SectionMesh;
import com.phonecraft.tv.MovingStructures;
import com.phonecraft.tv.MovingStructures.Structure;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.chunk.RenderChunkRegion;
import net.minecraft.client.renderer.chunk.RenderRegionCache;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.slf4j.Logger;

/**
 * The blocks near flashlights, as triangles of our own. They are what casts shadows and tells the color of a surface, whatever draws
 * the world: the game itself, Sodium, or the shaders of Iris.
 */
final class LitBlocks {
    static final LitBlocks INSTANCE = new LitBlocks();

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX_BUILDING = 6;
    /** Sections are looked at this often to see if they have changed, in ticks. */
    private static final int CHECK_INTERVAL = 2;
    /** Kept for this long after the last light, in ticks, for whoever switches it on again. */
    private static final int KEPT = 200;
    private static final double SECTION_RADIUS = 8 * Math.sqrt(3);
    private static final int EMPTY = 0;

    static final class Lit {
        final SectionPos position;
        /** Where it was when it was last wanted. */
        Placement placement = Placement.WORLD;
        Map<RenderType, VertexBuffer> meshes = Map.of();
        /** What the blocks were when the triangles were made. */
        private int stamp = EMPTY;
        private CompletableFuture<SectionMesh> building;
        private int buildingStamp;
        private long wantedAt;
        private double distance;

        Lit(SectionPos position) {
            this.position = position;
        }

        private void close() {
            meshes.values().forEach(VertexBuffer::close);
            meshes = Map.of();
            if (building != null) {
                building.thenAccept(SectionMesh::close);
                building = null;
            }
        }
    }

    /** Where stored blocks appear: those of the world where they are, those of a structure around its pivot. */
    record Placement(Vector3d position, Vector3d pivot, Quaternionf rotation, float scale) {
        static final Placement WORLD = new Placement(new Vector3d(), new Vector3d(), new Quaternionf(), 1);

        static Placement of(Structure structure) {
            return new Placement(structure.position(), structure.pivot(), structure.rotation(), structure.scale());
        }

        boolean isWorld() {
            return this == WORLD;
        }

        Vec3 toBlocks(Vec3 point) {
            Vector3d at = new Vector3d(point.x, point.y, point.z).sub(position);
            new org.joml.Quaterniond(rotation).conjugate().transform(at).div(scale).add(pivot);
            return new Vec3(at.x, at.y, at.z);
        }

        Vec3 toWorld(Vec3 point) {
            Vector3d at = new Vector3d(point.x, point.y, point.z).sub(pivot).mul(scale);
            new org.joml.Quaterniond(rotation).transform(at).add(position);
            return new Vec3(at.x, at.y, at.z);
        }
    }

    private final Map<Long, Lit> sections = new HashMap<>();
    private final FriendlyByteBuf content = new FriendlyByteBuf(Unpooled.buffer(1 << 14));
    private long ticks;

    private LitBlocks() {}

    /** The sections that a light can reach now, with triangles or without. */
    List<Lit> near(ClientLevel level, List<Beam> beams, float part) {
        List<Lit> near = new ArrayList<>();
        for (Lit lit : sections.values()) {
            if (lit.wantedAt == ticks && lit.placement.isWorld()) {
                near.add(lit);
            }
        }
        // Structures move between ticks.
        for (Structure structure : structures(level, beams, part)) {
            Placement placement = Placement.of(structure);
            for (SectionPos position : inside(structure)) {
                Lit lit = sections.get(position.asLong());
                if (lit != null) {
                    lit.placement = placement;
                    near.add(lit);
                }
            }
        }
        return near;
    }

    void tick(ClientLevel level, List<Beam> beams) {
        if (beams.isEmpty() && sections.isEmpty()) {
            return;
        }
        ticks++;
        for (Beam beam : beams) {
            SectionPos low = SectionPos.of(beam.from().subtract(Beam.RANGE, Beam.RANGE, Beam.RANGE));
            SectionPos high = SectionPos.of(beam.from().add(Beam.RANGE, Beam.RANGE, Beam.RANGE));
            SectionPos.betweenClosedStream(low.x(), low.y(), low.z(), high.x(), high.y(), high.z())
                    .forEach(position -> want(position, Placement.WORLD, beam));
        }
        for (Structure structure : structures(level, beams, 1)) {
            Placement placement = Placement.of(structure);
            for (SectionPos position : inside(structure)) {
                beams.forEach(beam -> want(position, placement, beam));
            }
        }
        sections.values().removeIf(lit -> {
            boolean gone = ticks - lit.wantedAt > (beams.isEmpty() ? KEPT : KEPT / 4);
            if (gone) {
                lit.close();
            }
            return gone;
        });
        if (!beams.isEmpty()) {
            finish();
            build(level);
        }
    }

    private static List<Structure> structures(ClientLevel level, List<Beam> beams, float part) {
        Map<java.util.UUID, Structure> found = new HashMap<>();
        for (Beam beam : beams) {
            AABB area = AABB.ofSize(beam.from(), Beam.RANGE * 2, Beam.RANGE * 2, Beam.RANGE * 2);
            MovingStructures.drawnIn(level, area, part).forEach(structure -> found.put(structure.id(), structure));
        }
        return List.copyOf(found.values());
    }

    private static List<SectionPos> inside(Structure structure) {
        AABB blocks = structure.blocks();
        SectionPos low = SectionPos.of(new Vec3(blocks.minX, blocks.minY, blocks.minZ));
        SectionPos high = SectionPos.of(new Vec3(blocks.maxX, blocks.maxY, blocks.maxZ));
        return SectionPos.betweenClosedStream(low.x(), low.y(), low.z(), high.x(), high.y(), high.z()).toList();
    }

    private void want(SectionPos position, Placement placement, Beam beam) {
        Vec3 middle = placement.toWorld(Vec3.atLowerCornerOf(position.origin()).add(8, 8, 8));
        double distance = middle.distanceTo(beam.from());
        if (distance > Beam.RANGE + SECTION_RADIUS * placement.scale()) {
            return;
        }
        Lit lit = sections.computeIfAbsent(position.asLong(), key -> new Lit(position));
        // What is in the light goes before what is behind the player.
        double urgency = distance + (beam.reaches(middle, SECTION_RADIUS * placement.scale()) ? 0 : Beam.RANGE);
        lit.distance = lit.wantedAt == ticks ? Math.min(lit.distance, urgency) : urgency;
        lit.wantedAt = ticks;
        lit.placement = placement;
    }

    private void finish() {
        for (Lit lit : sections.values()) {
            if (lit.building == null || !lit.building.isDone()) {
                continue;
            }
            try {
                Map<RenderType, VertexBuffer> made = lit.building.join().upload();
                lit.meshes.values().forEach(VertexBuffer::close);
                lit.meshes = made;
            } catch (RuntimeException e) {
                LOGGER.warn("No light on the blocks at {}", lit.position.origin(), e);
            }
            lit.stamp = lit.buildingStamp;
            lit.building = null;
        }
    }

    private void build(ClientLevel level) {
        int free = MAX_BUILDING - (int) sections.values().stream().filter(lit -> lit.building != null).count();
        Long2IntOpenHashMap stamps = new Long2IntOpenHashMap();
        List<Lit> outdated = new ArrayList<>();
        for (Lit lit : sections.values()) {
            // New ones wait for their turn no longer than others.
            if (lit.wantedAt != ticks || lit.building != null || (lit.position.hashCode() + ticks) % CHECK_INTERVAL != 0) {
                continue;
            }
            int stamp = stamp(level, lit.position, stamps);
            if (stamp == EMPTY) {
                lit.close();
                lit.stamp = EMPTY;
            } else if (stamp != lit.stamp) {
                lit.buildingStamp = stamp;
                outdated.add(lit);
            }
        }
        if (free <= 0 || outdated.isEmpty()) {
            return;
        }
        outdated.sort(Comparator.comparingDouble(lit -> lit.distance));
        RenderRegionCache regions = new RenderRegionCache();
        for (Lit lit : outdated.subList(0, Math.min(free, outdated.size()))) {
            RenderChunkRegion region = regions.createRegion(level, lit.position);
            if (region != null) {
                lit.building = CompletableFuture.supplyAsync(() -> SectionMesh.build(region, lit.position, VertexSorting.DISTANCE_TO_ORIGIN), Util.backgroundExecutor());
            }
        }
    }

    /** A number that changes with the blocks of a section or of those beside it, whose blocks can cover its sides. */
    private int stamp(ClientLevel level, SectionPos position, Long2IntOpenHashMap known) {
        int own = ownStamp(level, position.x(), position.y(), position.z(), known);
        if (own == EMPTY) {
            return EMPTY;
        }
        for (Direction side : Direction.values()) {
            own = own * 31 + ownStamp(level, position.x() + side.getStepX(), position.y() + side.getStepY(), position.z() + side.getStepZ(), known);
        }
        return own == EMPTY ? 1 : own;
    }

    private int ownStamp(ClientLevel level, int x, int y, int z, Long2IntOpenHashMap known) {
        long key = SectionPos.asLong(x, y, z);
        if (known.containsKey(key)) {
            return known.get(key);
        }
        int stamp = EMPTY;
        LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
        if (chunk != null && y >= level.getMinSection() && y < level.getMaxSection()) {
            LevelChunkSection section = chunk.getSection(level.getSectionIndexFromSectionY(y));
            if (!section.hasOnlyAir()) {
                content.clear();
                section.getStates().write(content);
                stamp = content.hashCode() | 1;
            }
        }
        known.put(key, stamp);
        return stamp;
    }

    void clear() {
        sections.values().forEach(Lit::close);
        sections.clear();
    }
}
