package com.phonecraft.map;

import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;
import net.minecraft.world.level.ChunkPos;

/**
 * Looks for the shortest way over the surface (A*), a bit at a time so that the game keeps running. If the target can
 * not be reached, the way leads to the closest place that can.
 */
public final class PathSearch {
    private static final int MAX_PLACES = 1_000_000;
    /** How far to look for the closest place once it is known that the target can not be reached. */
    private static final int MAX_PLACES_WITHOUT_WAY = 60_000;
    private static final int MAX_AROUND_TARGET = 4000;
    private static final int PLACES_BETWEEN_CLOCK_CHECKS = 64;
    /** Swimming is about half as fast as walking. */
    private static final float WATER_COST = 2;
    private static final float DIAGONAL = 1.41421356f;
    private static final int[][] DIRECTIONS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

    public enum Result { SEARCHING, FOUND, WALLED_OFF, UNEXPLORED, TOO_FAR }

    private record Candidate(long place, float cost, float estimate) implements Comparable<Candidate> {
        @Override
        public int compareTo(Candidate other) {
            int order = Float.compare(estimate, other.estimate);
            return order != 0 ? order : Float.compare(other.cost, cost);
        }
    }

    private final Land.Source land;
    private final int targetX;
    private final int targetZ;
    private final long start;
    private final PriorityQueue<Candidate> open = new PriorityQueue<>();
    private final Long2FloatOpenHashMap costs = new Long2FloatOpenHashMap();
    private final Long2LongOpenHashMap previous = new Long2LongOpenHashMap();
    private final LongOpenHashSet done = new LongOpenHashSet();
    private final int maxPlaces;
    /** Why the target can not be reached, or null while that is not known. */
    private final Result obstacle;
    private boolean metUnknown;
    private long closest;
    private float closestDistance;
    private Result result = Result.SEARCHING;

    public PathSearch(Land.Source land, int startX, int startZ, int targetX, int targetZ) {
        this.land = land;
        long target = nearestWalkable(land, targetX, targetZ);
        this.targetX = ChunkPos.getX(target);
        this.targetZ = ChunkPos.getZ(target);
        start = ChunkPos.asLong(startX, startZ);
        costs.defaultReturnValue(Float.MAX_VALUE);
        costs.put(start, 0);
        closest = start;
        closestDistance = distance(startX, startZ);
        open.add(new Candidate(start, 0, closestDistance));
        boolean closedIn = isClosedIn();
        obstacle = !closedIn ? null : metUnknown || Land.kind(land.at(this.targetX, this.targetZ)) == Land.UNKNOWN
                ? Result.UNEXPLORED : Result.WALLED_OFF;
        maxPlaces = closedIn ? MAX_PLACES_WITHOUT_WAY : MAX_PLACES;
        metUnknown = false;
    }

    /** A tree or a pool of lava can be the target too: then the way ends beside it. */
    private static long nearestWalkable(Land.Source land, int x, int z) {
        for (int distance = 0; distance <= 4; distance++) {
            for (int dx = -distance; dx <= distance; dx++) {
                for (int dz = -distance; dz <= distance; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) == distance && Land.isWalkable(land.at(x + dx, z + dz))) {
                        return ChunkPos.asLong(x + dx, z + dz);
                    }
                }
            }
        }
        return ChunkPos.asLong(x, z);
    }

    /** Goes backwards from the target. This finds out quickly that nothing leads up to a roof or a steep hill. */
    private boolean isClosedIn() {
        LongOpenHashSet seen = new LongOpenHashSet();
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        long target = ChunkPos.asLong(targetX, targetZ);
        seen.add(target);
        queue.enqueue(target);
        while (!queue.isEmpty()) {
            long place = queue.dequeueLong();
            if (place == start || seen.size() > MAX_AROUND_TARGET) {
                return false;
            }
            int x = ChunkPos.getX(place);
            int z = ChunkPos.getZ(place);
            for (int[] direction : DIRECTIONS) {
                long next = ChunkPos.asLong(x + direction[0], z + direction[1]);
                if (!seen.contains(next) && canMove(x + direction[0], z + direction[1], -direction[0], -direction[1])) {
                    seen.add(next);
                    queue.enqueue(next);
                }
            }
        }
        return true;
    }

    /** A diagonal step needs room on both sides, because the player is wider than the corner. */
    private boolean canMove(int x, int z, int dx, int dz) {
        int from = land.at(x, z);
        int to = land.at(x + dx, z + dz);
        if (Land.kind(to) == Land.UNKNOWN) {
            metUnknown = true;
        }
        if (!Land.canStep(from, to)) {
            return false;
        }
        if (dx == 0 || dz == 0) {
            return true;
        }
        int highest = Math.max(Land.height(from), Land.height(to));
        return isClear(from, land.at(x + dx, z), highest) && isClear(from, land.at(x, z + dz), highest);
    }

    private static boolean isClear(int from, int side, int highest) {
        return Land.canStep(from, side) && Land.height(side) <= highest;
    }

    /** Searches for at most this long. */
    public Result run(long nanos) {
        long end = System.nanoTime() + nanos;
        for (int i = 1; result == Result.SEARCHING; i++) {
            step();
            if (i % PLACES_BETWEEN_CLOCK_CHECKS == 0 && System.nanoTime() > end) {
                break;
            }
        }
        return result;
    }

    private void step() {
        Candidate candidate = open.poll();
        if (candidate == null) {
            result = obstacle != null ? obstacle : metUnknown ? Result.UNEXPLORED : Result.WALLED_OFF;
            return;
        }
        if (!done.add(candidate.place)) {
            return;
        }
        int x = ChunkPos.getX(candidate.place);
        int z = ChunkPos.getZ(candidate.place);
        float distance = distance(x, z);
        if (distance < closestDistance) {
            closestDistance = distance;
            closest = candidate.place;
        }
        if (x == targetX && z == targetZ) {
            result = Result.FOUND;
            return;
        }
        if (done.size() >= maxPlaces) {
            result = obstacle != null ? obstacle : Result.TOO_FAR;
            return;
        }
        for (int[] direction : DIRECTIONS) {
            int nextX = x + direction[0];
            int nextZ = z + direction[1];
            long next = ChunkPos.asLong(nextX, nextZ);
            if (done.contains(next) || !canMove(x, z, direction[0], direction[1])) {
                continue;
            }
            float length = direction[0] != 0 && direction[1] != 0 ? DIAGONAL : 1;
            float cost = candidate.cost + length * (Land.kind(land.at(nextX, nextZ)) == Land.WATER ? WATER_COST : 1);
            if (cost < costs.get(next)) {
                costs.put(next, cost);
                previous.put(next, candidate.place);
                open.add(new Candidate(next, cost, cost + distance(nextX, nextZ)));
            }
        }
    }

    /** The length of the way to the target if nothing were in between. */
    private float distance(int x, int z) {
        int dx = Math.abs(x - targetX);
        int dz = Math.abs(z - targetZ);
        return Math.max(dx, dz) + (DIAGONAL - 1) * Math.min(dx, dz);
    }

    /** All places on the way, from the start to the target or to the closest place, as chunk positions pack them. */
    public long[] path() {
        List<Long> places = new ArrayList<>();
        long place = closest;
        places.add(place);
        while (place != start) {
            place = previous.get(place);
            places.add(place);
        }
        Collections.reverse(places);
        return places.stream().mapToLong(Long::longValue).toArray();
    }
}
