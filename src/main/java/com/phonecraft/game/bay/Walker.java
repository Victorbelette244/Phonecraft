package com.phonecraft.game.bay;

/** Someone who strolls around a block, and jumps out of the way of cars. */
public final class Walker {
    static final float SIDE = BayCity.PITCH - BayCity.ROAD - 3;
    static final float JUMP_TIME = 0.9F;

    int blockX;
    int blockZ;
    /** How far around the block. */
    float place;
    float pace;
    public final int look;
    public float x;
    public float z;
    public float yaw;
    public float walked;
    /** What is left of a jump, in seconds. */
    public float jump;
    /** How far it is from its way after a jump. */
    float offX;
    float offZ;
    float pushX;
    float pushZ;
    /** As with {@link Car#owner}. */
    int owner = -1;
    private float toX;
    private float toZ;
    private float toYaw;

    Walker(int look) {
        this.look = look;
    }

    void put(int blockX, int blockZ, float place, float pace) {
        this.blockX = blockX;
        this.blockZ = blockZ;
        this.place = place;
        this.pace = pace;
        offX = 0;
        offZ = 0;
        jump = 0;
        follow();
    }

    boolean isMine() {
        return owner < 0;
    }

    void guide(float x, float z, float yaw, float jump) {
        toX = x;
        toZ = z;
        toYaw = yaw;
        this.jump = jump;
        if (Math.hypot(x - this.x, z - this.z) > 8) {
            this.x = x;
            this.z = z;
        }
    }

    void glide(float seconds) {
        float share = 1 - (float) Math.exp(-8 * seconds);
        float moveX = (toX - x) * share;
        float moveZ = (toZ - z) * share;
        x += moveX;
        z += moveZ;
        yaw += BayGame.angle(toYaw - yaw) * share;
        walked += (float) Math.hypot(moveX, moveZ);
        jump = Math.max(0, jump - seconds);
    }

    public float height() {
        return jump <= 0 ? 0 : (float) Math.sin(jump / JUMP_TIME * Math.PI) * 1.3F;
    }

    void step(float seconds) {
        if (jump > 0) {
            jump -= seconds;
            offX += pushX * seconds;
            offZ += pushZ * seconds;
        } else {
            offX *= (float) Math.exp(-0.8 * seconds);
            offZ *= (float) Math.exp(-0.8 * seconds);
            place += pace * seconds;
            walked += Math.abs(pace) * seconds;
        }
        follow();
    }

    private void follow() {
        float at = place % (4 * SIDE);
        if (at < 0) {
            at += 4 * SIDE;
        }
        int edge = (int) (at / SIDE);
        float along = at - edge * SIDE;
        float left = blockX * BayCity.PITCH + BayCity.ROAD + 1.5F;
        float top = blockZ * BayCity.PITCH + BayCity.ROAD + 1.5F;
        x = left + offX + (edge == 0 ? along : edge == 1 ? SIDE : edge == 2 ? SIDE - along : 0);
        z = top + offZ + (edge == 0 ? 0 : edge == 1 ? along : edge == 2 ? SIDE : SIDE - along);
        yaw = (edge + 1) * (float) Math.PI / 2 + (pace < 0 ? (float) Math.PI : 0);
    }

    void dodge(float awayX, float awayZ) {
        jump = JUMP_TIME;
        pushX = awayX * 4;
        pushZ = awayZ * 4;
    }
}
