package com.phonecraft.client.camera;

import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.logging.LogUtils;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.slf4j.Logger;

/** Blocks near a camera that keep their places relative to each other: the world itself, or a structure that moves through it. */
final class SceneGroup {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** A section waits this long for those around it, because it looks different with them. */
    private static final long PATIENCE_MILLIS = 1500;
    private static final int MAX_BUILDING = 4;

    final boolean isWorld;
    final Map<Long, Section> sections = new HashMap<>();
    /** The sections to build, and since when. */
    private final Map<Long, Long> outdated = new HashMap<>();
    private final Set<Long> building = new HashSet<>();
    private boolean closed;

    /** Its place in the world: the pivot, which is among the blocks, appears at the position. Before and after the last tick. */
    Placement before;
    Placement after;

    record Placement(Vector3d position, Vector3d pivot, Quaternionf rotation, float scale) {
        static final Placement WORLD = new Placement(new Vector3d(), new Vector3d(), new Quaternionf(), 1);

        /** What is between two, in the world. When the pivot has moved among the blocks, the later one is right. */
        static Placement between(Placement from, Placement to, float part) {
            return from.pivot.distanceSquared(to.pivot) > 1e-6 ? to
                    : new Placement(from.position.lerp(to.position, part, new Vector3d()), to.pivot, from.rotation.slerp(to.rotation, part, new Quaternionf()), to.scale);
        }

        /** Where a point in the world is among the blocks. */
        Vector3d toBlocks(Vec3 point) {
            Vector3d moved = new Vector3d(point.x, point.y, point.z).sub(position);
            new Quaterniond(rotation).conjugate().transform(moved);
            return moved.div(scale).add(pivot);
        }
    }

    SceneGroup(boolean isWorld) {
        this.isWorld = isWorld;
        before = Placement.WORLD;
        after = Placement.WORLD;
    }

    void add(Section section) {
        long key = section.position.asLong();
        Section old = sections.put(key, section);
        if (old != null) {
            section.meshes = old.meshes;
            old.meshes = Map.of();
        }
        long now = System.currentTimeMillis();
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 1; y++) {
                for (int z = -1; z <= 1; z++) {
                    long near = section.position.offset(x, y, z).asLong();
                    if (sections.containsKey(near)) {
                        outdated.putIfAbsent(near, now);
                    }
                }
            }
        }
    }

    void remove(long key) {
        Section section = sections.remove(key);
        outdated.remove(key);
        if (section != null) {
            section.close();
        }
    }

    /** Starts to build what is outdated, the nearest first. The eye is among the blocks. */
    void build(Scene scene, Vector3d eye) {
        long now = System.currentTimeMillis();
        while (building.size() < MAX_BUILDING && !outdated.isEmpty()) {
            Long next = null;
            double nearest = Double.MAX_VALUE;
            for (var entry : outdated.entrySet()) {
                SectionPos pos = SectionPos.of(entry.getKey());
                double distance = eye.distanceSquared(pos.minBlockX() + 8, pos.minBlockY() + 8, pos.minBlockZ() + 8);
                if (distance < nearest && !building.contains(entry.getKey()) && (scene.isComplete() || now - entry.getValue() > PATIENCE_MILLIS || isSurrounded(scene, pos))) {
                    next = entry.getKey();
                    nearest = distance;
                }
            }
            if (next == null) {
                return;
            }
            outdated.remove(next);
            build(scene, SectionPos.of(next), eye);
        }
    }

    boolean isBuilt() {
        return outdated.isEmpty() && building.isEmpty();
    }

    private boolean isSurrounded(Scene scene, SectionPos pos) {
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 1; y++) {
                for (int z = -1; z <= 1; z++) {
                    if (scene.hasHeight(pos.y() + y) && !sections.containsKey(pos.offset(x, y, z).asLong())) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private void build(Scene scene, SectionPos pos, Vector3d eye) {
        long key = pos.asLong();
        Section section = sections.get(key);
        if (section.blocks.hasOnlyAir()) {
            section.close();
            return;
        }
        Section[] around = new Section[27];
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 1; y++) {
                for (int z = -1; z <= 1; z++) {
                    around[Surroundings.index(x, y, z)] = sections.get(pos.offset(x, y, z).asLong());
                }
            }
        }
        Surroundings world = scene.surroundings(pos, around, isWorld);
        VertexSorting sorting = VertexSorting.byDistance(new Vector3f(
                (float) (eye.x - pos.minBlockX()), (float) (eye.y - pos.minBlockY()), (float) (eye.z - pos.minBlockZ())));
        building.add(key);
        CompletableFuture.supplyAsync(() -> SectionMesh.build(world, pos, sorting), Util.backgroundExecutor())
                .whenCompleteAsync((mesh, error) -> {
                    building.remove(key);
                    Section current = sections.get(key);
                    if (error != null) {
                        LOGGER.warn("Could not draw what is around a camera at {}", pos, error);
                    } else if (closed || current == null) {
                        mesh.close();
                    } else {
                        current.close();
                        current.meshes = mesh.upload();
                    }
                }, Minecraft.getInstance());
    }

    /** The light at a block, as the renderers want it. */
    int light(BlockPos pos) {
        Section section = sections.get(SectionPos.asLong(pos));
        return section == null ? LightTexture.FULL_SKY : LightTexture.pack(section.light(LightLayer.BLOCK, pos), section.light(LightLayer.SKY, pos));
    }

    void close() {
        closed = true;
        sections.values().forEach(Section::close);
        sections.clear();
        outdated.clear();
    }
}
