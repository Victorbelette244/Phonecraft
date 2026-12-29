package com.phonecraft.lua;

import java.util.List;

/** One thing that an app drew. Colors include full opacity. */
public sealed interface DrawCommand {
    record Rect(int x, int y, int width, int height, int color) implements DrawCommand {}

    record Text(int x, int y, String text, int color, int scale) implements DrawCommand {}

    /** The texture of an item, such as "minecraft:diamond". It is 16 large at scale 1. */
    record Item(int x, int y, String name, int scale) implements DrawCommand {}

    /**
     * The slime of the game, standing with the middle of its underside at a point. Turn is in degrees, and at 0 it looks at
     * the player. Stretch is how tall it is for its size: more than 1 is taller and thinner, less than 1 is flatter.
     */
    record Slime(int x, int y, int size, float turn, float stretch) implements DrawCommand {}

    /** A piece of the map of places the player has been. */
    record Map(int x, int y, int width, int height, double centerX, double centerZ, double blocksPerPixel) implements DrawCommand {}

    /** The same places as a model on a table, seen at an angle. Zoom is from 1 (far) to 6 (near), and turn is in quarters. */
    record World(int x, int y, int width, int height, double centerX, double centerZ, int zoom, int turn,
            List<Mark> marks) implements DrawCommand {}

    /** A pin on the world. */
    record Mark(int x, int z, String name, int color) {}

    record Button(int x, int y, int width, int height, String label) implements DrawCommand {}
}
