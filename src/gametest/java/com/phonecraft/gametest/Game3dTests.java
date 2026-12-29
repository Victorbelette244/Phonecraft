package com.phonecraft.gametest;

import com.phonecraft.PhoneCraft;
import com.phonecraft.game.bay.BayCity;
import com.phonecraft.game.bay.BayGame;
import com.phonecraft.game.bay.Car;
import com.phonecraft.game.bay.Job;
import com.phonecraft.game.sky.Block;
import com.phonecraft.game.sky.Islands;
import com.phonecraft.game.sky.SkyGame;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The rules of the two games in 3D, played without a screen. */
@GameTestHolder(PhoneCraft.MOD_ID)
@PrefixGameTestTemplate(false)
public final class Game3dTests {
    private static final float STEP = 1 / 60F;

    static final class SkyEvents implements SkyGame.Events {
        final Map<String, Integer> seen = new HashMap<>();

        private void see(String event) {
            seen.merge(event, 1, Integer::sum);
        }

        @Override public void broke(Block block, int x, int y, int z) { see("broke"); }
        @Override public void placed(Block block, int x, int y, int z) { see("placed"); }
        @Override public void hurt() { see("hurt"); }
        @Override public void bounced() { see("bounced"); }
        @Override public void starGiven(int stars) { see("star"); }
        @Override public void gloomGone(float x, float y, float z) { see("gone"); }
        @Override public void gift(int from, Block block, int count) { see("gift"); }
        @Override public void tell(String message) { see(message); }
    }

    static final class BayEvents implements BayGame.Events {
        final Map<String, Integer> seen = new HashMap<>();

        private void see(String event) {
            seen.merge(event, 1, Integer::sum);
        }

        @Override public void crash(float strength) { see("crash"); }
        @Override public void yelp() { see("yelp"); }
        @Override public void pulse() { see("pulse"); }
        @Override public void cell(int found) { see("cell"); }
        @Override public void stop() { see("stop"); }
        @Override public void jobDone(int reward) { see("paid"); }
        @Override public void heat(int level) { see("heat" + level); }
        @Override public void raceCalled(int from) { see("called"); }
        @Override public void raceDone(int from, boolean self, int place, int reward) { see((self ? "own" : "other") + place); }
        @Override public void tell(String message) { see(message); }
    }

    private static void run(SkyGame game, float seconds) {
        for (float at = 0; at < seconds; at += STEP) {
            game.step(STEP);
        }
    }

    private static void run(BayGame game, float seconds) {
        for (float at = 0; at < seconds; at += STEP) {
            game.step(STEP);
        }
    }

    @GameTest(template = "empty")
    public static void blocksCanBeDugAndPlaced(GameTestHelper helper) {
        SkyEvents events = new SkyEvents();
        SkyGame game = new SkyGame(5, false, events);
        run(game, 1);
        float ground = game.y;
        game.pitch = 1.5F;
        game.wishes.dig = true;
        run(game, 1);
        game.wishes.dig = false;
        run(game, 1);
        helper.assertTrue(events.seen.getOrDefault("broke", 0) >= 1 && game.y < ground, "nothing was dug: " + events.seen);
        helper.assertTrue(game.count(Block.LOAM) >= 1, "moss gave no loam");
        int loam = game.count(Block.LOAM);
        game.choose(0);
        game.pitch = 0.6F;
        game.yaw = (float) Math.PI; // Away from the lamp.
        game.x += 2; // Out of the hole, and onto the ground beside it.
        game.y = ground + 0.5F;
        run(game, 2);
        game.wishes.build = true;
        run(game, 0.05F);
        game.wishes.build = false;
        helper.assertTrue(game.count(Block.LOAM) == loam - 1, "no loam was placed: " + events.seen);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void toolsAndTheLampWork(GameTestHelper helper) {
        SkyEvents events = new SkyEvents();
        SkyGame game = new SkyGame(5, false, events);
        helper.assertTrue(!game.canMake(SkyGame.Recipe.PICK_WOOD), "a pick from nothing");
        game.give(Block.TRUNK, 3);
        game.make(SkyGame.Recipe.PLANKS);
        game.make(SkyGame.Recipe.PLANKS);
        game.make(SkyGame.Recipe.PICK_WOOD);
        helper.assertTrue(game.pick == 1 && game.count(Block.PLANKS) == 3 && game.count(Block.TRUNK) == 1, "the pick is wrong");
        helper.assertTrue(!game.canMake(SkyGame.Recipe.PICK_WOOD), "a second pick");
        game.give(Block.STARITE, SkyGame.STARS_WANTED + 1);
        game.x = Islands.MIDDLE + 0.5F;
        game.z = Islands.MIDDLE + 3.6F;
        game.pitch = 0.2F;
        game.wishes.build = true;
        run(game, 6);
        helper.assertTrue(game.stars == SkyGame.STARS_WANTED && game.count(Block.STARITE) == 1, "the lamp has " + game.stars);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void fallingBringsThePlayerHome(GameTestHelper helper) {
        SkyEvents events = new SkyEvents();
        SkyGame game = new SkyGame(9, false, events);
        run(game, 3);
        game.x = -20;
        run(game, 6);
        helper.assertTrue(events.seen.containsKey("fell") && game.hearts == SkyGame.MAX_HEARTS - 1 && Math.abs(game.x - Islands.MIDDLE) < 2,
                "after a fall: " + events.seen + " at " + game.x);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aWorldComesBackFromItsSave(GameTestHelper helper) {
        SkyGame game = new SkyGame(77, false, new SkyEvents());
        Random random = new Random(3);
        for (int i = 0; i < Islands.MAX_CHANGES - 500; i++) {
            game.world.set(random.nextInt(Islands.SIZE), random.nextInt(Islands.HEIGHT), random.nextInt(Islands.SIZE), Block.of(random.nextInt(14)));
        }
        Map<String, String> tooMuch = game.save(); // Pure noise takes the most space there is, and may be refused.
        helper.assertTrue(tooMuch == null || length(tooMuch) < 30_000, "the save is too long");
        game = new SkyGame(77, false, new SkyEvents());
        for (int x = 0; x < 40; x++) {
            for (int z = 0; z < 40; z++) {
                for (int y = 40; y < 46; y++) {
                    game.world.set(20 + x, y, 20 + z, x % 5 == 0 ? Block.BRICK : Block.PLANKS);
                }
            }
        }
        game.give(Block.AMBER, 12);
        game.kite = true;
        Map<String, String> saved = game.save();
        helper.assertTrue(saved != null && length(saved) < 30_000, "a large building can not be saved");
        SkyGame loaded = SkyGame.load(saved, new SkyEvents());
        helper.assertTrue(loaded != null && loaded.world.sameAs(game.world) && loaded.world.changes() == game.world.changes()
                && loaded.count(Block.AMBER) == 12 && loaded.kite, "the world came back different");
        helper.assertTrue(SkyGame.load(Map.of(), new SkyEvents()) == null && SkyGame.load(Map.of("seed", "x"), new SkyEvents()) == null, "a broken save was read");
        helper.succeed();
    }

    private static int length(Map<String, String> saved) {
        return saved.entrySet().stream().mapToInt(entry -> entry.getKey().length() + entry.getValue().length()).sum();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void trafficKeepsMoving(GameTestHelper helper) {
        BayGame game = new BayGame(new BayCity(), new BayEvents());
        Map<Car, Float> before = new HashMap<>();
        run(game, 20);
        game.cars.stream().filter(car -> car.driver == Car.Driver.TRAFFIC).forEach(car -> before.put(car, car.rolled));
        run(game, 40);
        long moved = before.entrySet().stream().filter(entry -> entry.getKey().rolled - entry.getValue() > 60).count();
        helper.assertTrue(moved > before.size() * 0.7, "only " + moved + " of " + before.size() + " cars got anywhere");
        for (Car car : game.cars) {
            helper.assertTrue(!game.city.isInside(car.x, 0.5F, car.z), "a car is inside a building");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void thePlayerDrivesAndGetsCaught(GameTestHelper helper) {
        BayEvents events = new BayEvents();
        BayGame game = new BayGame(new BayCity(), events);
        Car own = game.cars.getFirst();
        game.x = own.x;
        game.z = own.z - 2.5F;
        game.useDoor();
        helper.assertTrue(game.car == own, "not in the own car");
        game.wishes.forward = 1;
        run(game, 3);
        helper.assertTrue(Math.abs(own.speed()) > 8 || events.seen.containsKey("crash"), "the car does not drive: " + own.speed());
        game.wishes.forward = 0;
        game.startJob(Job.Kind.HOT);
        helper.assertTrue(game.job != null && game.heat() == 3, "no heat");
        run(game, 60);
        if (!events.seen.containsKey("towed")) { // They can lose sight of the player once.
            game.startJob(Job.Kind.HOT);
            run(game, 60);
        }
        helper.assertTrue(events.seen.containsKey("towed") && game.job == null && game.car == null && game.heat() == 0, "the patrol never came: " + events.seen);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void jobsPayAndGarageSells(GameTestHelper helper) {
        BayEvents events = new BayEvents();
        BayGame game = new BayGame(new BayCity(), events);
        for (Job.Kind kind : new Job.Kind[] {Job.Kind.COURIER, Job.Kind.RACE}) {
            int cash = game.cash;
            game.startJob(kind);
            for (int i = 0; i < 20 && game.job != null; i++) {
                game.x = game.job.next().x();
                game.z = game.job.next().z();
                game.step(STEP);
            }
            helper.assertTrue(game.job == null && game.cash > cash + 150, kind + " paid nothing");
        }
        game.cash = 5000;
        game.choose(Car.Type.DART);
        game.choose(Car.Type.COMET);
        game.tuneEngine();
        helper.assertTrue(game.chosen == Car.Type.DART && game.engine == 1 && game.cash == 5000 - 2500 - 400, "the garage is wrong: " + game.chosen + " " + game.cash);
        BayGame loaded = new BayGame(game.city, new BayEvents());
        loaded.load(game.save());
        helper.assertTrue(loaded.owns(Car.Type.DART) && loaded.cash == game.cash && loaded.engine == 1 && loaded.jobsDone == 2, "the save is wrong");
        for (BayCity.Spot cell : game.city.cells) {
            helper.assertTrue(game.city.pushOut(cell.x(), cell.z(), 0.4F) == null, "a cell is out of reach");
        }
        for (BayCity.Spot office : BayGame.OFFICES.values()) {
            helper.assertTrue(game.city.pushOut(office.x(), office.z(), 1) == null, "an office is out of reach");
        }
        helper.succeed();
    }
}
