package com.phonecraft.game.bay;

/** A car in Volt Bay. At a yaw of 0 it points north, and a growing yaw turns it to the right. */
public final class Car {
    public enum Type {
        ZIP(3.6F, 1.8F, 1.55F, 27, 11, 8),
        MULE(5, 2.1F, 2.4F, 23, 8, 7),
        DART(4.4F, 2, 1.2F, 37, 16, 9),
        COMET(4.7F, 2, 1.15F, 44, 21, 10),
        CAB(4.3F, 1.9F, 1.6F, 26, 10, 8),
        PATROL(4.5F, 2, 1.6F, 33, 14, 9);

        public final float length;
        public final float width;
        public final float height;
        final float speed;
        final float power;
        final float grip;

        Type(float length, float width, float height, float speed, float power, float grip) {
            this.length = length;
            this.width = width;
            this.height = height;
            this.speed = speed;
            this.power = power;
            this.grip = grip;
        }
    }

    public enum Driver { NOBODY, TRAFFIC, PATROL, PLAYER }

    /** North, east, south and west. */
    static final int[] STEP_X = {0, 1, 0, -1};
    static final int[] STEP_Z = {-1, 0, 1, 0};
    private static final float MAX_REVERSE = 8;
    private static final float BRAKES = 24;
    private static final float TURN = 2.5F;

    public final Type type;
    public int color;
    public Driver driver;
    public float x;
    public float z;
    public float yaw;
    float speedX;
    float speedZ;
    /** Where the front wheels point, from -1 to 1. */
    public float steer;
    /** How far the wheels have rolled. */
    public float rolled;
    /** How long its engine is still off. */
    public float stalled;
    public boolean braking;
    /** How much better the engine and the tires are than new. */
    float tuning = 1;
    float extraGrip;
    boolean own;

    /** Which of the others in a party drives it with their game, or -1 for this game. Together with the id, that tells which car it is. */
    int owner = -1;
    int id;
    private float toX;
    private float toZ;
    private float toYaw;

    // Where a computer drives to: a crossing, and in which direction.
    int nodeX;
    int nodeZ;
    int heading;
    float stuck;
    float reversing;
    float impatient;

    Car(Type type, int color, Driver driver, float x, float z, float yaw) {
        this.type = type;
        this.color = color;
        this.driver = driver;
        this.x = x;
        this.z = z;
        this.yaw = yaw;
    }

    /** How fast it drives forward, in meters per second. */
    public float speed() {
        return speedX * (float) Math.sin(yaw) - speedZ * (float) Math.cos(yaw);
    }

    /** How fast it slides to the side. */
    public float slip() {
        return speedX * (float) Math.cos(yaw) + speedZ * (float) Math.sin(yaw);
    }

    boolean isMine() {
        return owner < 0;
    }

    /** What the game that drives it has told about it. */
    void guide(float x, float z, float yaw, float speedX, float speedZ) {
        toX = x;
        toZ = z;
        toYaw = yaw;
        this.speedX = speedX;
        this.speedZ = speedZ;
        if (Math.hypot(x - this.x, z - this.z) > 12) {
            this.x = x;
            this.z = z;
            this.yaw = yaw;
        }
    }

    /** Goes on as it did when it was last heard of, and gently to where it should be. */
    void glide(float seconds) {
        toX += speedX * seconds;
        toZ += speedZ * seconds;
        float share = 1 - (float) Math.exp(-9 * seconds);
        x += speedX * seconds;
        z += speedZ * seconds;
        x += (toX - x) * share;
        z += (toZ - z) * share;
        yaw += BayGame.angle(toYaw - yaw) * share;
        rolled += speed() * seconds;
    }

    void stop() {
        speedX = 0;
        speedZ = 0;
    }

    void drive(float throttle, float wheel, boolean handbrake, float seconds) {
        stalled = Math.max(0, stalled - seconds);
        if (stalled > 0) {
            throttle = 0;
        }
        steer += Math.clamp(wheel - steer, -6 * seconds, 6 * seconds);
        float sin = (float) Math.sin(yaw);
        float cos = (float) Math.cos(yaw);
        float forward = speed();
        float side = slip();
        float max = type.speed * tuning;
        braking = throttle < 0 && forward > 0.5F || handbrake;
        if (throttle > 0) {
            forward += forward < 0 ? BRAKES * seconds : type.power * tuning * throttle * Math.max(0, 1 - forward / max) * seconds;
        } else if (throttle < 0) {
            forward = forward > 0 ? Math.max(0, forward + BRAKES * throttle * seconds) : Math.max(-MAX_REVERSE, forward + type.power * 0.6F * throttle * seconds);
        }
        float drag = (throttle == 0 ? 0.6F : 0.05F) + (handbrake ? 0.9F : 0) + (stalled > 0 ? 1.2F : 0);
        forward *= (float) Math.exp(-drag * seconds);
        if (throttle == 0 && Math.abs(forward) < 0.3F) {
            forward = 0;
        }
        side *= (float) Math.exp(-(handbrake ? 1.6F : type.grip + extraGrip) * seconds);
        speedX = sin * forward + cos * side;
        speedZ = -cos * forward + sin * side;
        yaw += steer * TURN * Math.clamp(forward / 7, -1, 1) / (1 + Math.abs(forward) / 45) * (handbrake ? 1.45F : 1) * seconds;
        x += speedX * seconds;
        z += speedZ * seconds;
        rolled += forward * seconds;
    }

    /** The middles of the two circles that stand for its body: the front one is 1 and the back one -1. */
    float circleX(int end) {
        return x + (float) Math.sin(yaw) * end * (type.length - type.width) / 2;
    }

    float circleZ(int end) {
        return z - (float) Math.cos(yaw) * end * (type.length - type.width) / 2;
    }

    float radius() {
        return type.width / 2;
    }

    /** Takes away the part of its speed that goes against a direction, and gives a little of it back. Returns how hard that was. */
    float bump(float normalX, float normalZ, float bounce) {
        float into = -(speedX * normalX + speedZ * normalZ);
        if (into <= 0) {
            return 0;
        }
        speedX += normalX * into * (1 + bounce);
        speedZ += normalZ * into * (1 + bounce);
        return into;
    }
}
