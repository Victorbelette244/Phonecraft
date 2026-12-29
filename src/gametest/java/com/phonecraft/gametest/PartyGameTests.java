package com.phonecraft.gametest;

import com.phonecraft.PhoneCraft;
import com.phonecraft.game.bay.BayCity;
import com.phonecraft.game.bay.BayGame;
import com.phonecraft.game.bay.BayParty;
import com.phonecraft.game.bay.Car;
import com.phonecraft.game.bay.Job;
import com.phonecraft.game.party.PartyLine;
import com.phonecraft.game.sky.Block;
import com.phonecraft.game.sky.Islands;
import com.phonecraft.game.sky.SkyGame;
import com.phonecraft.game.sky.SkyParty;
import com.phonecraft.gametest.Game3dTests.BayEvents;
import com.phonecraft.gametest.Game3dTests.SkyEvents;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Random;
import java.util.function.IntConsumer;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The 3D games with several players, who hear each other a little late, as over a real network. */
@GameTestHolder(PhoneCraft.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PartyGameTests {
    private static final float STEP = 1 / 60F;

    private interface Listener {
        void hear(int from, byte[] data);
    }

    /** Stands for the server: one order for all, and each player has their own delay on the way there and back. */
    private static final class Network {
        private record Sent(int at, int from, int to, byte[] data) {}

        final List<Listener> listeners = new ArrayList<>();
        final List<Deque<Sent>> up = new ArrayList<>();
        final List<Deque<Sent>> down = new ArrayList<>();
        int now;
        int largest;
        long bytes;

        PartyLine join() {
            int self = listeners.size();
            listeners.add((from, data) -> { });
            up.add(new ArrayDeque<>());
            down.add(new ArrayDeque<>());
            return new PartyLine() {
                @Override
                public int self() {
                    return self;
                }

                @Override
                public int host() {
                    return 0;
                }

                @Override
                public void say(int to, byte[] data) {
                    largest = Math.max(largest, data.length);
                    bytes += data.length;
                    up.get(self).add(new Sent(now + 2 + self * 3, self, to, data));
                }
            };
        }

        void step() {
            now++;
            for (Deque<Sent> each : up) {
                while (!each.isEmpty() && each.peek().at <= now) {
                    Sent sent = each.poll();
                    for (int i = 0; i < listeners.size(); i++) {
                        if (sent.to == PartyLine.ALL || sent.to == PartyLine.OTHERS && i != sent.from || sent.to == i) {
                            down.get(i).add(new Sent(now + 3 + i * 2, sent.from, i, sent.data));
                        }
                    }
                }
            }
            for (int i = 0; i < down.size(); i++) {
                while (!down.get(i).isEmpty() && down.get(i).peek().at <= now) {
                    Sent sent = down.get(i).poll();
                    listeners.get(i).hear(sent.from, sent.data);
                }
            }
        }
    }

    /** A host and two guests on the same islands. */
    private static final class Sky {
        final Network network = new Network();
        final List<SkyEvents> events = new ArrayList<>();
        final List<SkyParty> parties = new ArrayList<>();
        final SkyGame[] games = new SkyGame[3];

        Sky(SkyGame host, SkyEvents hostEvents) {
            games[0] = host;
            events.add(hostEvents);
            SkyParty party = new SkyParty(network.join(), host, hostEvents, null);
            network.listeners.set(0, party::hear);
            parties.add(party);
        }

        void join() {
            int self = parties.size();
            SkyEvents own = new SkyEvents();
            events.add(own);
            SkyParty[] party = new SkyParty[1];
            party[0] = new SkyParty(network.join(), null, own, (seed, free, changes, time, stars) -> {
                games[self] = SkyGame.visit(seed, free, changes, time, stars, "", self, own);
                party[0].use(games[self]);
            });
            network.listeners.set(self, party[0]::hear);
            for (int i = 0; i < self; i++) {
                parties.get(i).came(self);
                party[0].came(i);
            }
            parties.add(party[0]);
        }

        void run(float seconds, IntConsumer each) {
            for (int step = 0; step * STEP < seconds; step++) {
                each.accept(step);
                for (int i = 0; i < parties.size(); i++) {
                    if (games[i] != null) {
                        games[i].step(STEP);
                    }
                    parties.get(i).step(STEP);
                }
                network.step();
            }
        }
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void skylotsStaysTheSameForAll(GameTestHelper helper) {
        SkyEvents hostEvents = new SkyEvents();
        SkyGame host = new SkyGame(5, true, hostEvents);
        Random random = new Random(1);
        for (int i = 0; i < 9000; i++) { // More than fits in one message.
            host.world.set(random.nextInt(Islands.SIZE), random.nextInt(20), random.nextInt(Islands.SIZE), Block.of(1 + random.nextInt(13)));
        }
        Sky sky = new Sky(host, hostEvents);
        IntConsumer build = step -> {
            for (int i = 0; i < sky.games.length; i++) {
                SkyGame game = sky.games[i];
                if (game != null) { // All of them dig and build in the same few places.
                    game.x = Islands.MIDDLE + 4.5F;
                    game.z = Islands.MIDDLE + 6.5F;
                    game.y = 26.5F;
                    game.yaw = random.nextFloat() * 0.5F;
                    game.pitch = 0.9F + random.nextFloat() * 0.3F;
                    game.wishes.dig = random.nextBoolean();
                    game.wishes.build = !game.wishes.dig;
                    game.choose(random.nextInt(9));
                }
            }
        };
        sky.join();
        sky.run(0.25F, build); // The second guest comes while the first is still on the way.
        sky.join();
        sky.run(20, build);
        for (SkyGame game : sky.games) {
            game.wishes.dig = false;
            game.wishes.build = false;
        }
        sky.run(1, step -> { });
        helper.assertTrue(sky.events.get(0).seen.getOrDefault("placed", 0) > 30 && sky.events.get(2).seen.getOrDefault("broke", 0) > 30, "too little happened: " + sky.events.get(0).seen);
        helper.assertTrue(sky.games[0].world.sameAs(sky.games[1].world) && sky.games[0].world.sameAs(sky.games[2].world), "the worlds are different");
        helper.assertTrue(sky.games[0].world.changes() == sky.games[2].world.changes(), "the changes are counted differently");
        helper.assertTrue(sky.network.largest <= PartyLine.MAX_BYTES, "a message is too long: " + sky.network.largest);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void skylotsFriendsHelpEachOther(GameTestHelper helper) {
        SkyEvents hostEvents = new SkyEvents();
        Sky sky = new Sky(new SkyGame(5, false, hostEvents), hostEvents);
        sky.join();
        sky.run(1, step -> { });
        SkyGame host = sky.games[0];
        SkyGame guest = sky.games[1];
        // A star of the guest counts for all.
        guest.give(Block.STARITE, 1);
        guest.x = Islands.MIDDLE + 0.5F;
        guest.z = Islands.MIDDLE + 3.6F;
        guest.yaw = 0;
        guest.pitch = 0.2F;
        guest.wishes.build = true;
        sky.run(0.1F, step -> { });
        guest.wishes.build = false;
        sky.run(1.5F, step -> { });
        helper.assertTrue(host.stars == 1 && guest.stars == 1 && hostEvents.seen.containsKey("star"), "stars: " + host.stars + " and " + guest.stars);
        // Side by side, the host hands something over.
        host.x = Islands.MIDDLE - 4;
        host.z = Islands.MIDDLE + 5.5F;
        guest.x = host.x + 2;
        guest.z = host.z;
        host.yaw = (float) Math.PI / 2;
        host.pitch = 0;
        host.give(Block.LOAM, 5);
        host.choose(0);
        sky.run(1, step -> { });
        helper.assertTrue(sky.parties.get(0).give() == 5, "nobody to give to");
        sky.run(0.5F, step -> { });
        helper.assertTrue(host.count(Block.LOAM) == 0 && guest.count(Block.LOAM) == 5 && sky.events.get(1).seen.containsKey("gift"), "the gift got lost");
        // The world of a visit is remembered with what the guest has.
        SkyGame again = SkyGame.visit(5, false, host.world.save(), 0.1F, 1, guest.belongings(), 1, new SkyEvents());
        helper.assertTrue(again.count(Block.LOAM) == 5 && again.stars == 1, "the belongings are gone");
        sky.parties.get(0).went(1);
        helper.assertTrue(!sky.parties.get(0).friends().iterator().hasNext(), "the guest is still there");
        // Rubbish does no harm.
        Random random = new Random(4);
        for (int i = 0; i < 3000; i++) {
            byte[] noise = new byte[random.nextInt(60)];
            random.nextBytes(noise);
            if (noise.length > 0) {
                noise[0] = (byte) random.nextInt(9);
            }
            sky.parties.get(1).hear(0, noise);
        }
        sky.run(0.5F, step -> { });
        helper.succeed();
    }

    /** Several players in Volt Bay. */
    private static final class Bay {
        final Network network = new Network();
        final BayCity city = new BayCity();
        final List<BayEvents> events = new ArrayList<>();
        final List<BayGame> games = new ArrayList<>();
        final List<BayParty> parties = new ArrayList<>();

        Bay(int players) {
            for (int i = 0; i < players; i++) {
                events.add(new BayEvents());
                games.add(new BayGame(city, events.get(i)));
                parties.add(new BayParty(network.join(), games.get(i)));
                network.listeners.set(i, parties.get(i)::hear);
            }
            for (int i = 0; i < players; i++) {
                for (int j = 0; j < players; j++) {
                    if (i != j) {
                        parties.get(i).came(j);
                    }
                }
            }
        }

        void run(float seconds) {
            for (int step = 0; step * STEP < seconds; step++) {
                for (int i = 0; i < games.size(); i++) {
                    games.get(i).step(STEP);
                    parties.get(i).step(STEP);
                }
                network.step();
            }
        }
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void voltBayFriendsShareCars(GameTestHelper helper) {
        Bay bay = new Bay(2);
        BayGame driver = bay.games.get(0);
        BayGame friend = bay.games.get(1);
        driver.x += 10;
        friend.x += 14;
        bay.run(1);
        BayParty.Friend seen = bay.parties.get(1).friend(0);
        helper.assertTrue(seen.here && Math.hypot(seen.x - driver.x, seen.z - driver.z) < 0.6, "the friend is elsewhere");
        driver.x = driver.cars.getFirst().x;
        driver.z = driver.cars.getFirst().z - 2.5F;
        driver.useDoor();
        helper.assertTrue(driver.car != null, "the driver has no car");
        bay.run(0.5F);
        friend.x = driver.car.x;
        friend.z = driver.car.z - 2.3F;
        friend.useDoor();
        helper.assertTrue(friend.isPassenger(), "the friend can not get in");
        driver.wishes.forward = 1;
        bay.run(4);
        helper.assertTrue(friend.isPassenger() && Math.hypot(friend.x - driver.x, friend.z - driver.z) < 9, "the passenger fell out");
        driver.wishes.forward = 0;
        driver.wishes.jump = true;
        bay.run(4);
        driver.useDoor();
        bay.run(1);
        helper.assertTrue(friend.vehicle() == null && Math.hypot(friend.x - driver.x, friend.z - driver.z) < 8, "the passenger still sits there");
        // The friend takes the car, which goes from one game to the other.
        Car left = friend.cars.stream().filter(car -> Math.hypot(car.x - driver.x, car.z - driver.z) < 3.5).findFirst().orElseThrow();
        friend.x = left.x;
        friend.z = left.z - 2.3F;
        int before = driver.cars.size();
        friend.useDoor();
        helper.assertTrue(friend.car != null && !friend.isPassenger(), "the friend can not take the car");
        bay.run(1);
        long there = driver.cars.stream().filter(car -> Math.hypot(car.x - friend.car.x, car.z - friend.car.z) < 2).count();
        helper.assertTrue(there == 1 && driver.cars.size() <= before + 4, "the car is there " + there + " times");
        bay.run(40);
        long own = friend.cars.stream().filter(car -> car.driver == Car.Driver.TRAFFIC).count();
        helper.assertTrue(own >= 15 && own <= 40, "the streets have " + own + " cars");
        bay.parties.get(1).went(0);
        helper.assertTrue(friend.cars.stream().noneMatch(car -> car.driver == Car.Driver.PATROL) && friend.cars.size() < 50, "cars of the friend stayed");
        // What the server allows is 250,000 bytes a second for each.
        helper.assertTrue(bay.network.bytes / (bay.network.now * STEP) / 2 < 30_000, "they talk too much: " + bay.network.bytes / (bay.network.now * STEP) / 2);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void voltBayFriendsRace(GameTestHelper helper) {
        Bay bay = new Bay(3);
        bay.run(0.5F);
        bay.games.get(0).startJob(Job.Kind.RACE);
        bay.run(0.5F);
        helper.assertTrue(bay.events.get(1).seen.containsKey("called") && bay.games.get(1).raceCaller() == 0, "nobody heard of the race");
        bay.games.get(1).joinRace();
        bay.run(8);
        BayGame first = bay.games.get(1);
        BayGame second = bay.games.get(0);
        helper.assertTrue(first.job != null && first.job.waiting > 0 && Math.abs(first.job.waiting - second.job.waiting) < 0.5F && first.racers() == 2, "they do not wait together");
        helper.assertTrue(first.car != null && second.car != null && Math.hypot(first.x - second.x, first.z - second.z) > 4, "they start in the same place");
        bay.run(5);
        helper.assertTrue(first.job.waiting <= 0 && bay.events.get(0).seen.containsKey("go"), "the race does not start");
        int cash = first.cash;
        for (BayGame game : List.of(first, second)) {
            for (int i = 0; i < 20 && game.job != null; i++) {
                game.car.x = game.job.next().x();
                game.car.z = game.job.next().z();
                bay.run(0.2F);
            }
            bay.run(0.5F);
        }
        helper.assertTrue(bay.events.get(1).seen.containsKey("own1") && bay.events.get(0).seen.containsKey("own2") && bay.events.get(2).seen.containsKey("other1"),
                "the places are wrong: " + bay.events.get(1).seen + bay.events.get(0).seen);
        helper.assertTrue(first.cash >= cash + 480, "the winner got nothing");
        Random random = new Random(4);
        for (int i = 0; i < 3000; i++) {
            byte[] noise = new byte[1 + random.nextInt(60)];
            random.nextBytes(noise);
            noise[0] = (byte) random.nextInt(7);
            bay.parties.get(1).hear(0, noise);
        }
        bay.run(0.5F);
        helper.succeed();
    }
}
