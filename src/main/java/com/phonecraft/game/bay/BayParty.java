package com.phonecraft.game.bay;

import com.phonecraft.game.party.Heard;
import com.phonecraft.game.party.Message;
import com.phonecraft.game.party.PartyLine;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Several players in the same city. Each game drives the cars and people around its own player, and tells the others where they are,
 * so that all see the same streets. Who gets into a car of someone else's game takes it over.
 */
public final class BayParty {
    private static final float TELL_TIME = 0.1F;
    private static final float CLOCK_TIME = 2;
    /** What is further away from everyone else than this is not worth telling. */
    private static final float SEE_CARS = 170;
    private static final float SEE_WALKERS = 120;
    private static final float TAKEN_TIME = 1.5F;
    private static final int MAX_CARS = 80;
    private static final int MAX_STOPS = 20;
    static final float COUNTDOWN = 12;
    private static final Kind[] KINDS = Kind.values();
    private static final Car.Type[] TYPES = Car.Type.values();
    private static final Car.Driver[] DRIVERS = Car.Driver.values();

    private enum Kind { STATE, CLOCK, TAKE, PULSE, RACE, FINISH }

    /** Another player. */
    public static final class Friend {
        public final int index;
        public float x;
        public float y;
        public float z;
        public float yaw;
        public float walked;
        public boolean walking;
        public boolean onFoot = true;
        /** Whether they look at the menu. */
        public boolean away;
        public boolean here;
        /** How long ago their last pulse was, for its ring of light. */
        public float sincePulse = 10;
        public float pulseX;
        public float pulseZ;
        private float toX;
        private float toY;
        private float toZ;
        private float toYaw;
        /** The race they are in, or 0, and how many gates they have. */
        int race;
        int gates;
        float toGate;
        private final Map<Integer, Car> cars = new HashMap<>();
        private final Map<Integer, Walker> walkers = new HashMap<>();
        /** Cars that were taken from their game, which may not know that yet. */
        private final Map<Integer, Float> taken = new HashMap<>();

        private Friend(int index) {
            this.index = index;
        }

        private void step(float seconds) {
            sincePulse += seconds;
            float share = 1 - (float) Math.exp(-12 * seconds);
            float moveX = (toX - x) * share;
            float moveZ = (toZ - z) * share;
            x += moveX;
            y += (toY - y) * share;
            z += moveZ;
            yaw += BayGame.angle(toYaw - yaw) * share;
            if (onFoot) {
                walked += (float) Math.hypot(moveX, moveZ);
            }
            taken.replaceAll((id, left) -> left - seconds);
            taken.values().removeIf(left -> left < 0);
        }
    }

    private final PartyLine line;
    private final BayGame game;
    private final Map<Integer, Friend> friends = new TreeMap<>();
    /** How many have finished each race. */
    private final Map<Integer, Integer> finished = new HashMap<>();
    private float untilTell;
    private float untilClock;

    public BayParty(PartyLine line, BayGame game) {
        this.line = line;
        this.game = game;
        game.party = this;
    }

    public Iterable<Friend> friends() {
        return friends.values();
    }

    public Friend friend(int index) {
        return friends.get(index);
    }

    boolean isAlone() {
        return friends.isEmpty();
    }

    int self() {
        return line.self();
    }

    public void came(int index) {
        friends.put(index, new Friend(index));
        untilTell = 0;
        untilClock = 0;
    }

    public void went(int index) {
        Friend friend = friends.remove(index);
        if (friend != null) {
            game.cars.removeAll(friend.cars.values());
            game.walkers.removeAll(friend.walkers.values());
        }
    }

    public void close() {
        List.copyOf(friends.keySet()).forEach(this::went);
        game.party = null;
    }

    /** Whether someone else is that near. */
    boolean isNear(float x, float z, float reach) {
        return friends.values().stream().anyMatch(friend -> friend.here && Math.hypot(friend.toX - x, friend.toZ - z) < reach);
    }

    /** How many of the players are around this one, who counts too. */
    int crowd() {
        return 1 + (int) friends.values().stream().filter(friend -> friend.here && Math.hypot(friend.toX - game.x, friend.toZ - game.z) < 120).count();
    }

    // Telling

    /** Goes on by a moment, after the game has. */
    public void step(float seconds) {
        friends.values().forEach(friend -> friend.step(seconds));
        if (friends.isEmpty()) {
            return;
        }
        untilTell -= seconds;
        if (untilTell <= 0) {
            untilTell = TELL_TIME;
            line.say(PartyLine.OTHERS, state());
        }
        untilClock -= seconds;
        if (line.isHost() && untilClock <= 0) {
            untilClock = CLOCK_TIME;
            line.say(PartyLine.OTHERS, new Message(Kind.CLOCK).real(game.time()).bytes());
        }
    }

    private byte[] state() {
        Job job = game.job;
        boolean races = job != null && job.race != 0;
        Message message = new Message(Kind.STATE).place(game.x).place(game.y).place(game.z).angle(game.yaw)
                .flags(game.walking, game.vehicle() == null, game.away, races);
        if (races) {
            message.whole(job.race).number(job.done).place(game.toGate());
        }
        List<Car> cars = game.cars.stream().filter(car -> car.isMine() && (car == game.car || isNear(car.x, car.z, SEE_CARS))).limit(MAX_CARS).toList();
        message.number(cars.size());
        for (Car car : cars) {
            message.whole(car.id).number(car.type.ordinal()).number(car.driver.ordinal()).flags(car.braking, car.stalled > 0).whole(car.color)
                    .place(car.x).place(car.z).angle(car.yaw).place(car.speedX).place(car.speedZ).place(car.steer);
        }
        List<Walker> walkers = game.walkers.stream().filter(walker -> walker.isMine() && isNear(walker.x, walker.z, SEE_WALKERS)).limit(MAX_CARS).toList();
        message.number(walkers.size());
        for (Walker walker : walkers) {
            message.whole(walker.look).place(walker.x).place(walker.z).angle(walker.yaw).place(Math.max(0, walker.jump));
        }
        return message.bytes();
    }

    void take(Car car) {
        Friend friend = friends.get(car.owner);
        game.cars.remove(car);
        if (friend != null) {
            friend.cars.remove(car.id);
            friend.taken.put(car.id, TAKEN_TIME);
            line.say(friend.index, new Message(Kind.TAKE).whole(car.id).bytes());
        }
    }

    void pulse(int rider) {
        line.say(PartyLine.OTHERS, new Message(Kind.PULSE).place(game.x).place(game.z).number(rider + 1).bytes());
    }

    void callRace(int id, List<BayCity.Spot> stops, int reward, float seconds) {
        Message message = new Message(Kind.RACE).whole(id).whole(reward).real(seconds).number(stops.size());
        stops.forEach(stop -> message.place(stop.x()).place(stop.z()));
        line.say(PartyLine.OTHERS, message.bytes());
    }

    /** The answer tells who came before. */
    void finish(int race) {
        line.say(PartyLine.ALL, new Message(Kind.FINISH).whole(race).bytes());
    }

    /** Which place the player has in their race now. */
    int place(int race, int gates, float toGate) {
        return 1 + finished.getOrDefault(race, 0) + (int) friends.values().stream()
                .filter(friend -> friend.race == race && (friend.gates > gates || friend.gates == gates && friend.toGate < toGate)).count();
    }

    int racers(int race) {
        return 1 + finished.getOrDefault(race, 0) + (int) friends.values().stream().filter(friend -> friend.race == race).count();
    }

    // Hearing

    /** What can not be understood is left out. */
    public void hear(int from, byte[] data) {
        try {
            Heard heard = new Heard(data);
            Kind kind = heard.one(KINDS);
            Friend friend = friends.get(from);
            if (kind == Kind.FINISH) {
                int race = heard.whole();
                game.finished(from, race, finished.merge(race, 1, Integer::sum), from == line.self());
            } else if (friend != null) {
                hear(friend, kind, heard);
            }
        } catch (IllegalArgumentException e) {
            // From a game that is not like this one.
        }
    }

    private void hear(Friend friend, Kind kind, Heard heard) {
        switch (kind) {
            case STATE -> hearState(friend, heard);
            case CLOCK -> {
                if (friend.index == line.host()) {
                    game.setTime(Math.clamp(heard.real(), 0, 1));
                }
            }
            case TAKE -> game.giveAway(heard.whole());
            case PULSE -> {
                friend.pulseX = heard.place();
                friend.pulseZ = heard.place();
                friend.sincePulse = 0;
                game.feelPulse(friend.pulseX, friend.pulseZ, heard.number() - 1 == line.self());
            }
            case RACE -> {
                int id = heard.whole();
                int reward = Math.clamp(heard.whole(), 0, 1000);
                float seconds = Math.clamp(heard.real(), 10, 600);
                int count = heard.number();
                if (id == 0 || count == 0 || count > MAX_STOPS) {
                    return;
                }
                List<BayCity.Spot> stops = new ArrayList<>();
                for (int i = 0; i < count; i++) {
                    stops.add(new BayCity.Spot(heard.place(), heard.place()));
                }
                game.hearCall(new BayGame.Call(friend.index, id, stops, reward, seconds));
            }
            case FINISH -> { }
        }
    }

    private void hearState(Friend friend, Heard heard) {
        friend.toX = heard.place();
        friend.toY = heard.place();
        friend.toZ = heard.place();
        friend.toYaw = heard.angle();
        int flags = heard.number();
        friend.walking = Heard.flag(flags, 0);
        friend.onFoot = Heard.flag(flags, 1);
        friend.away = Heard.flag(flags, 2);
        friend.race = 0;
        if (Heard.flag(flags, 3)) {
            friend.race = heard.whole();
            friend.gates = heard.number();
            friend.toGate = heard.place();
        }
        if (!friend.here || Math.hypot(friend.toX - friend.x, friend.toZ - friend.z) > 15) {
            friend.here = true;
            friend.x = friend.toX;
            friend.y = friend.toY;
            friend.z = friend.toZ;
            friend.yaw = friend.toYaw;
        }
        Set<Integer> seen = new HashSet<>();
        int count = Math.min(MAX_CARS, heard.number());
        for (int i = 0; i < count; i++) {
            int id = heard.whole();
            Car.Type type = heard.one(TYPES);
            Car.Driver driver = heard.one(DRIVERS);
            int state = heard.number();
            int color = heard.whole() | 0xFF000000;
            float x = heard.place();
            float z = heard.place();
            float yaw = heard.angle();
            float speedX = heard.place();
            float speedZ = heard.place();
            float steer = heard.place();
            if (friend.taken.containsKey(id)) {
                continue;
            }
            seen.add(id);
            Car car = friend.cars.get(id);
            if (car == null || car.type != type) {
                game.cars.remove(car);
                car = new Car(type, color, driver, x, z, yaw);
                car.id = id;
                car.owner = friend.index;
                friend.cars.put(id, car);
                game.cars.add(car);
            }
            car.color = color;
            car.driver = driver;
            car.braking = Heard.flag(state, 0);
            car.stalled = Heard.flag(state, 1) ? 0.3F : 0;
            car.steer = Math.clamp(steer, -1, 1);
            // It took a moment to get here.
            car.guide(x + speedX * TELL_TIME, z + speedZ * TELL_TIME, yaw, speedX, speedZ);
        }
        friend.cars.values().removeIf(car -> !seen.contains(car.id) && game.cars.remove(car));

        seen.clear();
        count = Math.min(MAX_CARS, heard.number());
        for (int i = 0; i < count; i++) {
            int look = heard.whole() & 0xFFFFF;
            float x = heard.place();
            float z = heard.place();
            float yaw = heard.angle();
            float jump = heard.place();
            seen.add(look);
            Walker walker = friend.walkers.get(look);
            if (walker == null) {
                walker = new Walker(look);
                walker.owner = friend.index;
                walker.x = x;
                walker.z = z;
                friend.walkers.put(look, walker);
                game.walkers.add(walker);
            }
            walker.guide(x, z, yaw, Math.min(jump, Walker.JUMP_TIME));
        }
        friend.walkers.values().removeIf(walker -> !seen.contains(walker.look) && game.walkers.remove(walker));
    }
}
