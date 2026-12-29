package com.phonecraft.game.sky;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * A game of Skylots: a player on floating islands who digs, builds and brings star stones to the lamp on the first island.
 * Up is y. At a yaw of 0 the player looks to where z gets smaller, and a growing yaw turns to the right.
 */
public final class SkyGame {
    public static final int STARS_WANTED = 12;
    public static final int MAX_HEARTS = 5;
    public static final float EYES = 1.55F;
    private static final float HALF_WIDTH = 0.3F;
    static final float TALL = 1.7F;
    private static final float REACH = 5;
    private static final float GRAVITY = 26;
    private static final float JUMP = 8.6F;
    private static final float WALK = 4.4F;
    private static final float RUN = 6.6F;
    private static final float GLIDE = 8.5F;
    private static final float GLIDE_FALL = 1.7F;
    private static final float FLY = 11;
    private static final float BOUNCE = 14;
    private static final float DAY = 480;
    private static final float ABYSS = -16;
    private static final float HEAL_TIME = 12;
    private static final float SAFE_TIME = 1.2F;
    private static final int MAX_GLOOMS = 4;
    private static final float GLOOM_TIME = 9;
    private static final float GLOOM_SPEED = 2.7F;
    private static final float LIGHT_REACH = 6;
    private static final float HIT_REACH = 4;
    private static final float PLACE_PAUSE = 0.22F;
    private static final float HIT_PAUSE = 0.35F;
    private static final int MAX_SAVED = 28_000;
    private static final int PIECE = 7_000;
    private static final int SIDES = 8;
    private static final float HOME_REACH = 4;

    /** What the game tells whoever shows it, for sounds and sparks. */
    public interface Events {
        void broke(Block block, int x, int y, int z);

        void placed(Block block, int x, int y, int z);

        void hurt();

        void bounced();

        void starGiven(int stars);

        void gloomGone(float x, float y, float z);

        /** Another player of the party handed something over. */
        void gift(int from, Block block, int count);

        /** The name of a short message. */
        void tell(String message);
    }

    /** What the keys ask for, from -1 to 1 for the directions. */
    public static final class Wishes {
        public float forward;
        public float right;
        public boolean jump;
        public boolean run;
        public boolean down;
        public boolean dig;
        public boolean build;
    }

    /** Something that can be made: from what, and what comes out, which is a block or a tool. */
    public enum Recipe {
        PLANKS(Block.PLANKS, 4, Block.TRUNK, 1),
        PICK_WOOD(null, 1, Block.PLANKS, 5),
        PICK_SLATE(null, 1, Block.SLATE, 8, Block.PLANKS, 2),
        PICK_AMBER(null, 1, Block.AMBER, 6, Block.PLANKS, 2),
        KITE(null, 1, Block.PETALS, 8, Block.PLANKS, 4),
        BRICK(Block.BRICK, 4, Block.SLATE, 4),
        PANE(Block.PANE, 3, Block.SAND, 2),
        GLOWCAP(Block.GLOWCAP, 2, Block.AMBER, 1, Block.PETALS, 1),
        PUFF(Block.PUFF, 2, Block.PETALS, 2, Block.SAND, 1),
        LOAM(Block.LOAM, 2, Block.PETALS, 4);

        public final Block block;
        public final int count;
        /** In pairs: how many of which block. */
        private final Object[] parts;

        Recipe(Block block, int count, Object... parts) {
            this.block = block;
            this.count = count;
            this.parts = parts;
        }

        public Map<Block, Integer> parts() {
            Map<Block, Integer> map = new EnumMap<>(Block.class);
            for (int i = 0; i < parts.length; i += 2) {
                map.put((Block) parts[i], (Integer) parts[i + 1]);
            }
            return map;
        }

        /** Which pick it is, or 0. */
        private int pick() {
            return switch (this) {
                case PICK_WOOD -> 1;
                case PICK_SLATE -> 2;
                case PICK_AMBER -> 3;
                default -> 0;
            };
        }
    }

    /** A dark puff that comes at night and does not like light. */
    public static final class Gloom {
        public float x;
        public float y;
        public float z;
        public float age;
        public int hits;
        /** Tells apart those of one player. */
        final int id;
        private float pushX;
        private float pushZ;
        /** Where one that belongs to another player is by now. */
        float toX;
        float toY;
        float toZ;

        Gloom(int id) {
            this.id = id;
        }
    }

    /** What the player looks at: a block, and the free place in front of the side that is seen. */
    public record Target(int x, int y, int z, int freeX, int freeY, int freeZ) {}

    public final Islands world;
    public final boolean free;
    public final Wishes wishes = new Wishes();
    public final List<Gloom> glooms = new ArrayList<>();
    private final Events events;
    private final Random random = new Random();
    private final Map<Block, Integer> carried = new EnumMap<>(Block.class);

    public float x;
    public float y;
    public float z;
    public float yaw;
    public float pitch;
    private float speedY;
    private boolean onGround;
    private float fallenFrom;
    private boolean gliding;
    /** 0 is dawn, a quarter noon, a half dusk. */
    private float time = 0.06F;
    public int hearts = MAX_HEARTS;
    public int stars;
    public int pick;
    public boolean kite;
    public int chosen;
    private Target target;
    private float dug;
    private float safe;
    private float healing;
    private float untilPlace;
    private float untilHit;
    private float untilGloom = GLOOM_TIME;
    private boolean jumped;
    private int lastGloom;
    /** On which side of the lamp the player comes back. */
    private int home;
    /** The others on these islands, or null. */
    SkyParty party;
    /** While others go on, a player who looks at the menu is left in peace. */
    public boolean away;
    /** How much the walker has walked, for the swing of the hand. */
    public float walked;

    public SkyGame(long seed, boolean free, Events events) {
        this.world = new Islands(seed);
        this.free = free;
        this.events = events;
        goHome();
    }

    private void goHome() {
        standAtLamp();
        pitch = 0;
        speedY = 0;
        fallenFrom = y;
        safe = SAFE_TIME * 2;
        gliding = false;
    }

    /** Each player has a side of the lamp. If there is no ground left, the next one will do, and at last the lamp itself. */
    private void standAtLamp() {
        for (int i = 0; i < SIDES; i++) {
            double side = Math.PI * 2 * ((home + i) % SIDES) / SIDES;
            x = Islands.MIDDLE + 0.5F + (float) Math.sin(side) * HOME_REACH;
            z = Islands.MIDDLE + 0.5F + (float) Math.cos(side) * HOME_REACH;
            yaw = (float) -side;
            for (int ground = Islands.GROUND; ground > Islands.GROUND - 5; ground--) {
                if (world.get((int) x, ground, (int) z).isSolid()) {
                    y = ground + 1.01F;
                    while (hits(x, y, z)) {
                        y++;
                    }
                    return;
                }
            }
        }
        x = Islands.MIDDLE + 0.5F;
        z = Islands.MIDDLE + 0.5F;
        y = world.top(Islands.MIDDLE, Islands.MIDDLE) + 1.01F;
    }

    // What the player sees and has

    public float time() {
        return time;
    }

    /** 1 by day and 0 in the night. */
    public float daylight() {
        return Math.clamp((float) Math.sin(time * Math.PI * 2) * 3 + 0.75F, 0, 1);
    }

    public Target target() {
        return target;
    }

    /** How far the block that is being dug is, from 0 to 1. */
    public float dug() {
        return dug;
    }

    public boolean isGliding() {
        return gliding;
    }

    public boolean wasJustHurt() {
        return safe > SAFE_TIME / 2 && hearts < MAX_HEARTS;
    }

    public int count(Block block) {
        return free ? 99 : carried.getOrDefault(block, 0);
    }

    public void give(Block block, int count) {
        carried.merge(block, count, (a, b) -> Math.min(999, a + b));
    }

    private void take(Block block, int count) {
        if (!free) {
            carried.merge(block, -count, Integer::sum);
        }
    }

    public Block inHand() {
        return Block.CARRIED[chosen];
    }

    public void choose(int slot) {
        chosen = Math.floorMod(slot, Block.CARRIED.length);
    }

    public boolean hasMade(Recipe recipe) {
        return recipe == Recipe.KITE ? kite : recipe.pick() > 0 && pick >= recipe.pick();
    }

    public boolean canMake(Recipe recipe) {
        return !hasMade(recipe) && recipe.parts().entrySet().stream().allMatch(part -> count(part.getKey()) >= part.getValue());
    }

    public void make(Recipe recipe) {
        if (!canMake(recipe)) {
            return;
        }
        recipe.parts().forEach(this::take);
        if (recipe.block != null) {
            give(recipe.block, recipe.count);
        } else if (recipe == Recipe.KITE) {
            kite = true;
        } else {
            pick = recipe.pick();
        }
    }

    // With others

    /** Starts on the islands of someone else, with what the player had there the last time. */
    public static SkyGame visit(long seed, boolean free, String changes, float time, int stars, String belongings, int home, Events events) {
        SkyGame game = new SkyGame(seed, free, events);
        game.world.load(changes);
        game.time = time;
        game.stars = stars;
        game.home = home;
        try {
            String[] all = belongings.split(" ");
            if (all.length == Block.CARRIED.length + 2) {
                for (int i = 0; i < Block.CARRIED.length; i++) {
                    game.carried.put(Block.CARRIED[i], Math.clamp(Integer.parseInt(all[i]), 0, 999));
                }
                game.pick = Math.clamp(Integer.parseInt(all[Block.CARRIED.length]), 0, 3);
                game.kite = all[Block.CARRIED.length + 1].equals("1");
            }
        } catch (NumberFormatException e) {
            // They start with nothing.
        }
        game.goHome();
        return game;
    }

    /** What the player has, for the next visit. */
    public String belongings() {
        return things() + " " + pick + (kite ? " 1" : " 0");
    }

    private String things() {
        StringBuilder things = new StringBuilder();
        for (Block block : Block.CARRIED) {
            things.append(carried.getOrDefault(block, 0)).append(' ');
        }
        return things.toString().strip();
    }

    void setTime(float wanted, float mayBeOff) {
        if (Math.abs(Math.IEEEremainder(wanted - time, 1)) > mayBeOff) {
            time = wanted;
        }
    }

    // Playing

    public void turn(float right, float down) {
        yaw += right;
        pitch = Math.clamp(pitch + down, -1.55F, 1.55F);
    }

    /** Goes on by a moment, which must be a short one. */
    public void step(float seconds) {
        time = (time + seconds / DAY) % 1;
        safe = Math.max(0, safe - seconds);
        untilPlace -= seconds;
        untilHit -= seconds;
        move(seconds);
        if (y < ABYSS) {
            hurt(1);
            goHome();
            events.tell("fell");
        }
        if (hearts < MAX_HEARTS && (healing += seconds) > HEAL_TIME) {
            healing = 0;
            hearts++;
        }
        look();
        dig(seconds);
        if (wishes.build && untilPlace <= 0) {
            untilPlace = PLACE_PAUSE;
            build();
        }
        if (!free) {
            gloom(seconds);
        }
    }

    private void move(float seconds) {
        if (party != null && hits(x, y, z)) {
            // Someone built where this player stands.
            y = (float) Math.floor(y) + 1.01F;
            speedY = 0;
            fallenFrom = y;
            return;
        }
        float length = Math.max(1, (float) Math.hypot(wishes.forward, wishes.right));
        float sin = (float) Math.sin(yaw);
        float cos = (float) Math.cos(yaw);
        gliding = !free && kite && wishes.jump && !onGround && speedY < 0 && jumped;
        float speed = free ? FLY : gliding ? GLIDE : wishes.run ? RUN : WALK;
        float forward = gliding ? Math.max(0.55F, wishes.forward) : wishes.forward;
        float moveX = (sin * forward + cos * wishes.right) / length * speed * seconds;
        float moveZ = (-cos * forward + sin * wishes.right) / length * speed * seconds;
        if (free) {
            speedY = (wishes.jump ? FLY : 0) - (wishes.down ? FLY : 0);
        } else {
            speedY = gliding ? Math.max(speedY - GRAVITY * seconds, -GLIDE_FALL) : Math.max(speedY - GRAVITY * seconds, -30);
            if (wishes.jump && onGround) {
                speedY = JUMP;
                jumped = false;
            } else if (!wishes.jump) {
                jumped = true; // The kite only opens when the key is pressed again in the air.
            }
        }
        if (onGround && (moveX != 0 || moveZ != 0)) {
            walked += (float) Math.hypot(moveX, moveZ);
        }
        x = slide(x, moveX, moved -> hits(moved, y, z));
        z = slide(z, moveZ, moved -> hits(x, y, moved));
        float wanted = speedY * seconds;
        float newY = slide(y, wanted, moved -> hits(x, moved, z));
        boolean stopped = Math.abs(newY - y - wanted) > 1e-4F;
        y = newY;
        fallenFrom = gliding || free ? y : Math.max(fallenFrom, y);
        onGround = stopped && speedY < 0;
        if (stopped) {
            if (onGround) {
                land();
            } else {
                speedY = 0;
            }
        }
        x = Math.clamp(x, -30, Islands.SIZE + 30);
        z = Math.clamp(z, -30, Islands.SIZE + 30);
        if (free) {
            y = Math.clamp(y, 0, Islands.HEIGHT + 10);
        }
    }

    private void land() {
        float fall = fallenFrom - y;
        fallenFrom = y;
        boolean soft = world.get((int) Math.floor(x), (int) Math.floor(y - 0.1F), (int) Math.floor(z)) == Block.PUFF;
        if (soft && fall > 0.5F && !wishes.down && !free) {
            speedY = BOUNCE;
            onGround = false;
            events.bounced();
            return;
        }
        speedY = 0;
        if (!soft && !free && fall > 5) {
            hurt(fall > 9 ? 2 : 1);
        }
    }

    private interface Check {
        boolean hits(float moved);
    }

    /** Moves in small steps until something is in the way. */
    private static float slide(float from, float by, Check check) {
        int steps = 1 + (int) (Math.abs(by) / 0.05F);
        float place = from;
        for (int i = 0; i < steps; i++) {
            if (check.hits(place + by / steps)) {
                return place;
            }
            place += by / steps;
        }
        return place;
    }

    /** Whether someone who stands there is in a block. */
    private boolean hits(float atX, float atY, float atZ) {
        for (int by = (int) Math.floor(atY); by <= (int) Math.floor(atY + TALL); by++) {
            for (int bz = (int) Math.floor(atZ - HALF_WIDTH); bz <= (int) Math.floor(atZ + HALF_WIDTH); bz++) {
                for (int bx = (int) Math.floor(atX - HALF_WIDTH); bx <= (int) Math.floor(atX + HALF_WIDTH); bx++) {
                    if (world.get(bx, by, bz).isSolid()) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private float lookX() {
        return (float) (Math.sin(yaw) * Math.cos(pitch));
    }

    private float lookY() {
        return (float) -Math.sin(pitch);
    }

    private float lookZ() {
        return (float) (-Math.cos(yaw) * Math.cos(pitch));
    }

    /** Follows the player's view from block to block. */
    private void look() {
        Target before = target;
        target = null;
        float[] from = {x, y + EYES, z};
        float[] to = {lookX(), lookY(), lookZ()};
        int[] at = new int[3];
        int[] step = new int[3];
        float[] next = new float[3];
        float[] each = new float[3];
        for (int i = 0; i < 3; i++) {
            at[i] = (int) Math.floor(from[i]);
            step[i] = to[i] < 0 ? -1 : 1;
            each[i] = to[i] == 0 ? Float.MAX_VALUE : Math.abs(1 / to[i]);
            next[i] = to[i] == 0 ? Float.MAX_VALUE : (to[i] < 0 ? from[i] - at[i] : at[i] + 1 - from[i]) * each[i];
        }
        while (true) {
            int axis = next[0] < next[1] ? (next[0] < next[2] ? 0 : 2) : next[1] < next[2] ? 1 : 2;
            if (next[axis] > REACH) {
                break;
            }
            int[] free = at.clone();
            at[axis] += step[axis];
            next[axis] += each[axis];
            if (world.get(at[0], at[1], at[2]).isSolid()) {
                target = new Target(at[0], at[1], at[2], free[0], free[1], free[2]);
                break;
            }
        }
        if (before == null || target == null || before.x != target.x || before.y != target.y || before.z != target.z) {
            dug = 0;
        }
    }

    private void dig(float seconds) {
        if (!wishes.dig) {
            dug = 0;
            return;
        }
        if (hitGloom()) {
            return;
        }
        if (target == null || untilHit > 0) {
            return;
        }
        Block block = world.get(target.x, target.y, target.z);
        if (block.hardness < 0) {
            return;
        }
        if (!free && pick < block.pick) {
            if (dug == 0) {
                events.tell(block.pick == 1 ? "need_wood" : "need_slate");
                dug = 0.001F;
            }
            return;
        }
        dug += free ? 1 : seconds / block.hardness * (1 + pick * 0.7F);
        if (dug < 1) {
            return;
        }
        dug = 0;
        if (!world.hasRoom()) {
            events.tell("full");
            return;
        }
        world.set(target.x, target.y, target.z, Block.AIR);
        if (party != null) {
            party.changed(target.x, target.y, target.z, Block.AIR);
        }
        if (!free) {
            give(block.drop(), 1);
        }
        untilHit = free ? 0.18F : 0.08F;
        events.broke(block, target.x, target.y, target.z);
    }

    private void build() {
        if (target == null) {
            return;
        }
        Block at = world.get(target.x, target.y, target.z);
        if (at == Block.LAMP || at == Block.LAMP_FOOT) {
            feedLamp();
            return;
        }
        Block block = inHand();
        if (count(block) == 0) {
            return;
        }
        if (!world.hasRoom()) {
            events.tell("full");
            return;
        }
        if (world.get(target.freeX, target.freeY, target.freeZ) != Block.AIR || !world.set(target.freeX, target.freeY, target.freeZ, block)) {
            events.tell("edge");
            return;
        }
        if (hits(x, y, z) || party != null && party.isInTheWay(target.freeX, target.freeY, target.freeZ)) {
            world.set(target.freeX, target.freeY, target.freeZ, Block.AIR); // Not into a player.
            return;
        }
        if (party != null) {
            party.changed(target.freeX, target.freeY, target.freeZ, block);
        }
        take(block, 1);
        events.placed(block, target.freeX, target.freeY, target.freeZ);
    }

    private void feedLamp() {
        if (free || stars >= STARS_WANTED) {
            return;
        }
        if (count(Block.STARITE) == 0) {
            events.tell("lamp_wants");
            untilPlace = 1;
            return;
        }
        take(Block.STARITE, 1);
        stars++;
        if (party != null) {
            party.starGiven();
        }
        events.starGiven(stars);
    }

    private void hurt(int by) {
        if (safe > 0 || free || away) {
            return;
        }
        safe = SAFE_TIME;
        healing = 0;
        hearts -= by;
        events.hurt();
        if (hearts <= 0) {
            hearts = MAX_HEARTS;
            glooms.clear();
            goHome();
            events.tell("fainted");
        }
    }

    // Glooms

    private boolean isLit(float atX, float atY, float atZ) {
        int reach = (int) LIGHT_REACH;
        for (int by = -reach; by <= reach; by++) {
            for (int bz = -reach; bz <= reach; bz++) {
                for (int bx = -reach; bx <= reach; bx++) {
                    if (bx * bx + by * by + bz * bz <= reach * reach
                            && world.get((int) Math.floor(atX) + bx, (int) Math.floor(atY) + by, (int) Math.floor(atZ) + bz).glows()) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private void gloom(float seconds) {
        // Once the lamp is complete, its light keeps them away for good.
        boolean dark = daylight() < 0.3F && stars < STARS_WANTED;
        if (dark && !away && glooms.size() < MAX_GLOOMS && (untilGloom -= seconds) < 0) {
            untilGloom = GLOOM_TIME;
            double angle = random.nextDouble() * Math.PI * 2;
            Gloom gloom = new Gloom(lastGloom = (lastGloom + 1) % 256);
            gloom.x = x + (float) Math.sin(angle) * 15;
            gloom.y = y + 5;
            gloom.z = z + (float) Math.cos(angle) * 15;
            glooms.add(gloom);
        }
        boolean playerLit = !glooms.isEmpty() && isLit(x, y, z);
        for (Gloom gloom : List.copyOf(glooms)) {
            gloom.age += seconds;
            float dx = x - gloom.x;
            float dy = y + 0.8F - gloom.y;
            float dz = z - gloom.z;
            float distance = Math.max(0.01F, (float) Math.sqrt(dx * dx + dy * dy + dz * dz));
            float speed = playerLit && distance < LIGHT_REACH + 2 ? -GLOOM_SPEED : GLOOM_SPEED;
            gloom.x += (dx / distance * speed + gloom.pushX) * seconds;
            gloom.y += dy / distance * speed * seconds;
            gloom.z += (dz / distance * speed + gloom.pushZ) * seconds;
            gloom.pushX *= (float) Math.exp(-3 * seconds);
            gloom.pushZ *= (float) Math.exp(-3 * seconds);
            if (distance < 1 && safe <= 0) {
                hurt(1);
                gloom.pushX = -dx * 12;
                gloom.pushZ = -dz * 12;
            }
            if (!dark || distance > 45) {
                glooms.remove(gloom);
                events.gloomGone(gloom.x, gloom.y, gloom.z);
            }
        }
    }

    /** How far away something is that the player looks at, or -1 if it is not in the middle of the view. */
    float distanceInView(float atX, float atY, float atZ, float beside) {
        float dx = atX - x;
        float dy = atY - y - EYES;
        float dz = atZ - z;
        float along = dx * lookX() + dy * lookY() + dz * lookZ();
        return along > 0 && Math.sqrt(Math.max(0, dx * dx + dy * dy + dz * dz - along * along)) < beside ? along : -1;
    }

    private boolean isInReach(Gloom gloom) {
        float distance = distanceInView(gloom.x, gloom.y, gloom.z, 0.7F);
        return distance >= 0 && distance < HIT_REACH;
    }

    /** Whether the player struck at one instead of digging. It can also be one that is after someone else. */
    private boolean hitGloom() {
        for (Gloom gloom : glooms) {
            if (isInReach(gloom)) {
                if (untilHit <= 0) {
                    untilHit = HIT_PAUSE;
                    if (hit(gloom, lookX() * 14, lookZ() * 14)) {
                        give(Block.AMBER, 1);
                    }
                }
                return true;
            }
        }
        if (party != null) {
            for (SkyParty.Friend friend : party.friends()) {
                for (Gloom gloom : friend.glooms) {
                    if (isInReach(gloom)) {
                        if (untilHit <= 0) {
                            untilHit = HIT_PAUSE;
                            party.hit(friend, gloom, lookX() * 14, lookZ() * 14);
                        }
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Pushes a gloom away. Returns whether that was the last hit it could take. */
    boolean hit(Gloom gloom, float pushX, float pushZ) {
        gloom.pushX = pushX;
        gloom.pushZ = pushZ;
        if (++gloom.hits < 3) {
            return false;
        }
        glooms.remove(gloom);
        events.gloomGone(gloom.x, gloom.y, gloom.z);
        return true;
    }

    // Saving

    /** What to store, or null if the changes to the world have become too many for that. */
    public Map<String, String> save() {
        String changes = world.save();
        if (changes.length() > MAX_SAVED) {
            return null;
        }
        Map<String, String> saved = new HashMap<>();
        saved.put("seed", Long.toString(world.seed));
        saved.put("free", Boolean.toString(free));
        saved.put("carried", things());
        saved.put("state", String.join(" ", List.of(Float.toString(x), Float.toString(y), Float.toString(z), Float.toString(yaw), Float.toString(pitch),
                Float.toString(time), Integer.toString(hearts), Integer.toString(stars), Integer.toString(pick), kite ? "1" : "0", Integer.toString(chosen))));
        for (int i = 0; i * PIECE < changes.length(); i++) {
            saved.put("world" + i, changes.substring(i * PIECE, Math.min(changes.length(), (i + 1) * PIECE)));
        }
        return saved;
    }

    /** The saved game, or null if there is none that can be read. */
    public static SkyGame load(Map<String, String> saved, Events events) {
        if (!saved.containsKey("seed")) {
            return null;
        }
        try {
            SkyGame game = new SkyGame(Long.parseLong(saved.get("seed")), Boolean.parseBoolean(saved.get("free")), events);
            StringBuilder changes = new StringBuilder();
            for (int i = 0; saved.containsKey("world" + i); i++) {
                changes.append(saved.get("world" + i));
            }
            game.world.load(changes.toString());
            String[] things = saved.getOrDefault("carried", "").split(" ");
            for (int i = 0; i < Math.min(things.length, Block.CARRIED.length); i++) {
                game.carried.put(Block.CARRIED[i], Math.clamp(Integer.parseInt(things[i]), 0, 999));
            }
            String[] state = saved.get("state").split(" ");
            game.x = Float.parseFloat(state[0]);
            game.y = Float.parseFloat(state[1]);
            game.z = Float.parseFloat(state[2]);
            game.yaw = Float.parseFloat(state[3]);
            game.pitch = Float.parseFloat(state[4]);
            game.time = Math.clamp(Float.parseFloat(state[5]), 0, 1);
            game.hearts = Math.clamp(Integer.parseInt(state[6]), 1, MAX_HEARTS);
            game.stars = Math.clamp(Integer.parseInt(state[7]), 0, STARS_WANTED);
            game.pick = Math.clamp(Integer.parseInt(state[8]), 0, 3);
            game.kite = state[9].equals("1");
            game.choose(Integer.parseInt(state[10]));
            game.fallenFrom = game.y;
            if (!Float.isFinite(game.x + game.y + game.z + game.yaw + game.pitch) || game.hits(game.x, game.y, game.z)) {
                game.goHome();
            }
            return game;
        } catch (RuntimeException e) {
            return null;
        }
    }
}
