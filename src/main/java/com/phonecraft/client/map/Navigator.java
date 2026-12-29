package com.phonecraft.client.map;

import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.Theme;
import com.phonecraft.lua.LuaApp;
import com.phonecraft.map.Land;
import com.phonecraft.map.PathSearch;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ChunkPos;

/** Leads the player to a place: keeps the way up to date while they walk. {@link RouteTrail} shows it in the world. */
public final class Navigator {
    private static final long SEARCH_NANOS = 12_000_000L;
    private static final int START_RADIUS = 12;
    private static final int LOOK_AHEAD = 60;
    private static final double OFF_ROUTE = 6;
    private static final double ARRIVED = 2;
    private static final int TICKS_BETWEEN_RETRIES = 100;
    private static final int MAX_PAUSE = 5;

    private static boolean active;
    private static int targetX;
    private static int targetZ;
    private static PathSearch search;
    private static PathSearch.Result result;
    private static long[] path = {};
    private static int progress;
    private static int ticks;
    /** When the player last carried a phone, which leads the way. */
    private static long guidedAt;
    private static int color;

    private Navigator() {}

    public static void start(int x, int z) {
        stop();
        active = true;
        targetX = x;
        targetZ = z;
        result = PathSearch.Result.SEARCHING;
        color = Theme.accent();
    }

    public static void stop() {
        active = false;
        search = null;
        setPath(new long[0]);
    }

    private static void setPath(long[] places) {
        path = places;
        progress = 0;
    }

    /** For an app that shows it. The way takes the accent color of that app's device. */
    public static LuaApp.Route route() {
        color = Theme.accent();
        return !active ? null : new LuaApp.Route(targetX, targetZ, switch (result) {
            case SEARCHING -> "searching";
            case FOUND -> "found";
            case WALLED_OFF -> "walled";
            case UNEXPLORED -> "unexplored";
            case TOO_FAR -> "far";
        }, Math.max(0, path.length - 1 - progress));
    }

    static boolean isActive() {
        return active;
    }

    /** Whether there is a way to show, and a phone that leads it. */
    static boolean isGuiding() {
        return active && Minecraft.getInstance().level.getGameTime() - guidedAt <= MAX_PAUSE;
    }

    static int color() {
        return color;
    }

    static int targetX() {
        return targetX;
    }

    static int targetZ() {
        return targetZ;
    }

    static long[] path() {
        return path;
    }

    static int progress() {
        return progress;
    }

    static void tick(LocalPlayer player) {
        if (!active) {
            return;
        }
        ticks++;
        guidedAt = player.level().getGameTime();
        if (search == null && result == PathSearch.Result.SEARCHING) {
            search = begin(player);
        }
        if (search != null) {
            PathSearch.Result now = search.run(SEARCH_NANOS);
            if (now != PathSearch.Result.SEARCHING) {
                result = now;
                setPath(search.path());
                search = null;
            }
            return;
        }
        double away = follow(player);
        boolean atEnd = progress >= path.length - 1 && away < ARRIVED;
        if (atEnd && result == PathSearch.Result.FOUND) {
            ClientPhone.showNotice(Component.translatable("phonecraft.route.arrived"));
            stop();
        } else if (ticks % TICKS_BETWEEN_RETRIES == 0 && (away > OFF_ROUTE || result != PathSearch.Result.FOUND)) {
            search = begin(player); // The old way stays until there is a new one. More of the world may be known by now.
        }
    }

    /** Starts at the nearest place at the player's height, because the map shows the roof when they are in a house. */
    private static PathSearch begin(LocalPlayer player) {
        int x = player.getBlockX();
        int z = player.getBlockZ();
        int bestX = x;
        int bestZ = z;
        double best = Double.MAX_VALUE;
        for (int dx = -START_RADIUS; dx <= START_RADIUS; dx++) {
            for (int dz = -START_RADIUS; dz <= START_RADIUS; dz++) {
                int land = ExploredMap.landAt(x + dx, z + dz);
                double distance = dx * dx + dz * dz;
                if (distance < best && Land.isWalkable(land) && Math.abs(Land.height(land) / 2.0 - player.getY()) <= 1.6) {
                    best = distance;
                    bestX = x + dx;
                    bestZ = z + dz;
                }
            }
        }
        return new PathSearch(ExploredMap::landAt, bestX, bestZ, targetX, targetZ);
    }

    /** Moves the progress to the closest place a little further on, and returns how far away that is. */
    private static double follow(LocalPlayer player) {
        double best = Double.MAX_VALUE;
        int closest = progress;
        for (int i = progress; i < Math.min(path.length, progress + LOOK_AHEAD); i++) {
            double distance = Math.hypot(ChunkPos.getX(path[i]) + 0.5 - player.getX(), ChunkPos.getZ(path[i]) + 0.5 - player.getZ());
            if (distance < best) {
                best = distance;
                closest = i;
            }
        }
        progress = closest;
        return best;
    }
}
