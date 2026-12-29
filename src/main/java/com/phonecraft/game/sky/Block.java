package com.phonecraft.game.sky;

/** What the islands of Skylots are made of. The numbers are part of saved games, so new ones go to the end. */
public enum Block {
    AIR(0, 0, 0, 0, 0),
    MOSS(0.45F, 0, 0, 1, 2),
    LOAM(0.4F, 0, 2, 2, 2),
    SLATE(0.9F, 1, 3, 3, 3),
    TRUNK(0.8F, 0, 5, 4, 5),
    PETALS(0.2F, 0, 6, 6, 6),
    PLANKS(0.6F, 0, 7, 7, 7),
    SAND(0.4F, 0, 8, 8, 8),
    PANE(0.3F, 0, 9, 9, 9),
    BRICK(0.9F, 1, 10, 10, 10),
    GLOWCAP(0.3F, 0, 11, 11, 11),
    PUFF(0.2F, 0, 12, 12, 12),
    AMBER(1.4F, 1, 13, 13, 13),
    STARITE(2.2F, 2, 14, 14, 14),
    /** The star lamp in the middle of the first island. */
    LAMP(-1, 0, 15, 15, 15),
    LAMP_FOOT(-1, 0, 16, 16, 16);

    /** What a player can carry and place, in the order of the bar. */
    public static final Block[] CARRIED = {LOAM, SLATE, TRUNK, PETALS, PLANKS, SAND, PANE, BRICK, GLOWCAP, PUFF, AMBER, STARITE};
    private static final Block[] ALL = values();

    /** How long it takes to break by hand, in seconds. Below zero it never breaks. */
    public final float hardness;
    /** The pick it takes: 0 for none, 1 for wood, 2 for slate. */
    public final int pick;
    /** Which pictures its faces have. */
    public final int top;
    public final int side;
    public final int bottom;

    Block(float hardness, int pick, int top, int side, int bottom) {
        this.hardness = hardness;
        this.pick = pick;
        this.top = top;
        this.side = side;
        this.bottom = bottom;
    }

    public static Block of(int number) {
        return number < 0 || number >= ALL.length ? AIR : ALL[number];
    }

    public boolean isSolid() {
        return this != AIR;
    }

    /** Whether it hides what is behind it. */
    public boolean isOpaque() {
        return this != AIR && this != PANE && this != PETALS;
    }

    public boolean glows() {
        return this == GLOWCAP || this == LAMP || this == STARITE;
    }

    /** What the player gets for breaking it. */
    public Block drop() {
        return this == MOSS ? LOAM : this;
    }
}
