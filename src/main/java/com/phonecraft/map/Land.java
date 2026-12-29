package com.phonecraft.map;

/** The surface that players walk on at one place, packed in a number: what it is and how high. 0 is unknown. */
public final class Land {
    public static final int UNKNOWN = 0;
    public static final int GROUND = 1;
    public static final int WATER = 2;
    /** Something to stay away from, such as lava, fire or a cactus. */
    public static final int DANGER = 3;
    /** The trunk of a tree. */
    public static final int TREE = 4;

    /** Where paths get the land from. */
    public interface Source {
        int at(int x, int z);
    }

    private Land() {}

    /** The height is in half blocks, so that slabs count. */
    public static int pack(int kind, int height) {
        return height << 3 | kind;
    }

    public static int kind(int land) {
        return land & 7;
    }

    public static int height(int land) {
        return land >> 3;
    }

    public static boolean isWalkable(int land) {
        return kind(land) == GROUND || kind(land) == WATER;
    }

    /** Whether a player can go from one place to the next without climbing 2 blocks or getting hurt in a fall. */
    public static boolean canStep(int from, int to) {
        if (!isWalkable(from) || !isWalkable(to)) {
            return false;
        }
        int rise = height(to) - height(from);
        return rise <= (kind(from) == WATER ? 1 : 2) && (kind(to) == WATER || rise >= -6);
    }
}
