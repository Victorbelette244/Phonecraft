package com.phonecraft.game.bay;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/** A game of Volt Bay: a player in an open city with traffic, jobs, a patrol that minds bad driving, and a garage. */
public final class BayGame {
    public static final int MAX_HEAT = 5;
    public static final int MAX_TUNING = 3;
    public static final int PULSE_PRICE = 100;
    public static final int[] PAINTS = {0xFFFF8E5B, 0xFF3FB7C4, 0xFFB98CFF, 0xFFFFD84D, 0xFFF4F6FB, 0xFFE98BB4, 0xFF6BCB77, 0xFF3A4668};
    private static final int[] TRAFFIC_PAINTS = {0xFFE98B9B, 0xFFA9C7EE, 0xFFF7E6A6, 0xFF9ED8CF, 0xFFF4F6FB, 0xFF8D8798, 0xFFF2A48E, 0xFFCDB8E8};
    private static final int CAB_PAINT = 0xFFFFC93C;
    private static final int PATROL_PAINT = 0xFFF4F6FB;
    private static final int TRAFFIC = 24;
    private static final int PARKED = 14;
    private static final int WALKERS = 34;
    /** Around the player there is always life, and what is further away than this comes back nearer. */
    private static final float FAR = 150;
    private static final float NEAR = 70;
    private static final float REACH = 4;
    private static final float WALK = 4.6F;
    private static final float RUN = 7.6F;
    private static final float JUMP = 6.5F;
    private static final float GRAVITY = 18;
    private static final float DAY = 420;
    private static final float CALM_TIME = 7;
    private static final float CAUGHT_TIME = 2.2F;
    private static final float PULSE_REACH = 24;
    private static final float STOP_REACH = 5;
    private static final float GATE_REACH = 8;
    private static final int CELL_REWARD = 60;

    /** What the game tells whoever shows it, for sounds and messages. */
    public interface Events {
        void crash(float strength);

        void yelp();

        void pulse();

        void cell(int found);

        void stop();

        void jobDone(int reward);

        void heat(int level);

        /** Another player starts a race that this one could join. */
        void raceCalled(int from);

        /** Someone came through the last gate. The reward is 0 for the others. */
        void raceDone(int from, boolean self, int place, int reward);

        /** The name of a short message. */
        void tell(String message);
    }

    /** What the keys ask for, from -1 to 1. */
    public static final class Wishes {
        public float forward;
        public float right;
        /** Runs on foot. */
        public boolean run;
        /** Jumps on foot, and is the handbrake in a car. */
        public boolean jump;
    }

    /** The crossing before which races start. */
    private static final int RACE_X = 5;
    private static final int RACE_Z = 7;

    /** A race that someone starts for everyone. */
    record Call(int from, int id, List<BayCity.Spot> stops, int reward, float seconds) {}

    /** Where a kind of job starts. */
    public static final Map<Job.Kind, BayCity.Spot> OFFICES = new EnumMap<>(Map.of(
            Job.Kind.COURIER, beside(2, 3, true), Job.Kind.RACE, beside(RACE_X, RACE_Z, false), Job.Kind.HOT, beside(1, 1, true)));
    /** Where a car has to stop for the garage. */
    public static final BayCity.Spot GARAGE = new BayCity.Spot(2 * BayCity.PITCH + BayCity.ROAD + 16, 7 * BayCity.PITCH + 3);

    public final BayCity city;
    public final Wishes wishes = new Wishes();
    public final List<Car> cars = new ArrayList<>();
    public final List<Walker> walkers = new ArrayList<>();
    private final Events events;
    private final Random random = new Random();

    public float x;
    public float y;
    public float z;
    /** Where the player's body points, and where the camera looks. */
    public float yaw;
    public float viewYaw;
    public float viewPitch = 0.3F;
    private float sinceLook = 10;
    private float speedY;
    public float walked;
    public boolean walking;
    /** The car that the player drives, or null on foot. */
    public Car car;
    private Car ownCar;
    /** The car of a friend that the player sits in, or null. */
    private Car ride;
    private int lastCar;
    /** The others in the city, or null. */
    BayParty party;
    /** While others go on, a player who looks at the menu is left in peace. */
    public boolean away;
    private Call call;
    private float callLeft;
    private int raceReward;
    private float untilBalance;
    private float time = 0.12F;

    public int cash = 100;
    public int pulses = 3;
    public int engine;
    public int tires;
    public int paint;
    public Car.Type chosen = Car.Type.ZIP;
    private int owned = 1;
    private long found;
    public int jobsDone;
    public Job job;

    private float heat;
    private float calm;
    private float caught;
    private float untilPatrol;
    private float untilCrash;
    /** How long ago the last pulse was, for its ring of light. */
    public float sincePulse = 10;

    public BayGame(BayCity city, Events events) {
        this.city = city;
        this.events = events;
        ownCar = newOwnCar();
        startAtGarage();
        for (int i = 0; i < TRAFFIC; i++) {
            addTraffic(i, 25);
        }
        for (int i = 0; i < PARKED; i++) {
            addParked(i, 15);
        }
        for (int i = 0; i < WALKERS; i++) {
            addWalker(0);
        }
    }

    private void add(Car car) {
        car.id = ++lastCar;
        cars.add(car);
    }

    private void addTraffic(int number, float atLeast) {
        Car.Type type = number % 5 == 0 ? Car.Type.CAB : number % 4 == 1 ? Car.Type.MULE : number % 9 == 2 ? Car.Type.DART : Car.Type.ZIP;
        Car car = new Car(type, type == Car.Type.CAB ? CAB_PAINT : TRAFFIC_PAINTS[random.nextInt(TRAFFIC_PAINTS.length)], Car.Driver.TRAFFIC, 0, 0, 0);
        add(car);
        bring(car, atLeast);
    }

    private void addParked(int number, float atLeast) {
        Car car = new Car(number % 5 == 4 ? Car.Type.DART : number % 3 == 0 ? Car.Type.MULE : Car.Type.ZIP, TRAFFIC_PAINTS[random.nextInt(TRAFFIC_PAINTS.length)],
                Car.Driver.NOBODY, 0, 0, 0);
        add(car);
        park(car, atLeast);
    }

    private void addWalker(float atLeast) {
        Walker walker = new Walker(random.nextInt(1 << 20));
        walkers.add(walker);
        bring(walker, atLeast);
    }

    private static BayCity.Spot beside(int streetX, int streetZ, boolean alongX) {
        float middle = BayCity.PITCH / 2F;
        return alongX ? new BayCity.Spot(BayCity.road(streetX) + middle, BayCity.road(streetZ) + 4) : new BayCity.Spot(BayCity.road(streetX) + 4, BayCity.road(streetZ) + middle);
    }

    private void startAtGarage() {
        car = null;
        ride = null;
        x = GARAGE.x() + 5;
        z = GARAGE.z() - 6;
        y = 0;
        speedY = 0;
        yaw = (float) Math.PI;
        viewYaw = (float) Math.PI;
        placeOwnCar(GARAGE.x() - 3, GARAGE.z(), (float) Math.PI / 2);
    }

    private Car newOwnCar() {
        Car car = new Car(chosen, PAINTS[paint], Car.Driver.NOBODY, GARAGE.x(), GARAGE.z(), 0);
        car.own = true;
        car.tuning = 1 + engine * 0.07F;
        car.extraGrip = tires * 1.5F;
        return car;
    }

    private void placeOwnCar(float atX, float atZ, float atYaw) {
        cars.remove(ownCar);
        ownCar = newOwnCar();
        ownCar.x = atX;
        ownCar.z = atZ;
        ownCar.yaw = atYaw;
        ownCar.id = ++lastCar;
        cars.addFirst(ownCar);
    }

    // What the player sees and has

    public float time() {
        return time;
    }

    void setTime(float wanted) {
        if (Math.abs(Math.IEEEremainder(wanted - time, 1)) > 0.004) {
            time = wanted;
        }
    }

    /** The car that the player drives or sits in, or null on foot. */
    public Car vehicle() {
        return car != null ? car : ride;
    }

    public boolean isPassenger() {
        return ride != null;
    }

    /** 1 by day and 0 in the night. */
    public float daylight() {
        return Math.clamp((float) Math.sin(time * Math.PI * 2) * 2.5F + 0.8F, 0, 1);
    }

    public int heat() {
        return (int) Math.ceil(heat - 0.001F);
    }

    /** How close the patrol is to stopping the player, from 0 to 1. */
    public float caught() {
        return caught / CAUGHT_TIME;
    }

    public boolean hasFound(int cell) {
        return (found >> cell & 1) != 0;
    }

    public int cellsFound() {
        return Long.bitCount(found);
    }

    public boolean owns(Car.Type type) {
        return type == Car.Type.COMET ? cellsFound() == BayCity.CELLS : (owned >> type.ordinal() & 1) != 0;
    }

    public static int price(Car.Type type) {
        return switch (type) {
            case MULE -> 600;
            case DART -> 2500;
            default -> 0;
        };
    }

    public static int tuningPrice(int level) {
        return 400 * (level + 1);
    }

    public boolean isAt(BayCity.Spot spot, float reach) {
        return Math.hypot(spot.x() - x, spot.z() - z) < reach;
    }

    public boolean isAtGarage() {
        return isAt(GARAGE, STOP_REACH + 1);
    }

    /** The job that can be started here, or null. */
    public Job.Kind offer() {
        if (job == null) {
            for (Map.Entry<Job.Kind, BayCity.Spot> office : OFFICES.entrySet()) {
                if (isAt(office.getValue(), STOP_REACH)) {
                    return office.getKey();
                }
            }
        }
        return null;
    }

    /** The car that the player could get into, or null. */
    public Car carInReach() {
        Car nearest = null;
        float least = REACH;
        for (Car other : cars) {
            float distance = (float) Math.hypot(other.x - x, other.z - z);
            if (distance < least && other.driver != Car.Driver.PATROL && Math.abs(other.speed()) < 7) {
                least = distance;
                nearest = other;
            }
        }
        return vehicle() == null ? nearest : null;
    }

    // What the player does

    public void look(float right, float down) {
        viewYaw += right;
        viewPitch = Math.clamp(viewPitch + down, -0.25F, 1.2F);
        sinceLook = 0;
    }

    /** Gets into the nearest car, or out of the one the player drives. */
    public void useDoor() {
        if (vehicle() != null) {
            getOut();
            return;
        }
        Car found = carInReach();
        if (found == null) {
            return;
        }
        if (!found.isMine()) {
            if (found.driver == Car.Driver.PLAYER) {
                ride = found;
                return;
            }
            Car copy = new Car(found.type, found.color, found.driver, found.x, found.z, found.yaw);
            copy.speedX = found.speedX;
            copy.speedZ = found.speedZ;
            party.take(found);
            add(copy);
            found = copy;
        }
        if (found.driver == Car.Driver.TRAFFIC) {
            events.tell("borrowed");
            addHeat(0.8F);
            Walker driver = walkers.stream().filter(Walker::isMine).findAny().orElseThrow();
            putNear(driver, found.x, found.z);
            driver.dodge((float) -Math.cos(found.yaw), (float) -Math.sin(found.yaw));
        }
        car = found;
        car.driver = Car.Driver.PLAYER;
        speedY = 0;
        y = 0;
    }

    private void getOut() {
        Car from = vehicle();
        for (int side : new int[] {-1, 1}) {
            float atX = from.x + (float) Math.cos(from.yaw) * side * 2;
            float atZ = from.z + (float) Math.sin(from.yaw) * side * 2;
            if (city.pushOut(atX, atZ, 0.4F) == null) {
                x = atX;
                z = atZ;
                break;
            }
        }
        yaw = from.yaw;
        if (car != null) {
            car.driver = Car.Driver.NOBODY;
        }
        car = null;
        ride = null;
    }

    /** Another player got into this car. */
    void giveAway(int id) {
        cars.removeIf(other -> other.isMine() && other.id == id && other != car);
    }

    /** Brings the player's own car, if nobody is after them. */
    public boolean callCar() {
        if (heat > 0 || vehicle() != null) {
            return false;
        }
        // Onto the nearest street, in the lane on this side.
        int street = Math.clamp(Math.round((x - BayCity.ROAD / 2F) / BayCity.PITCH), 0, BayCity.BLOCKS);
        float atZ = Math.clamp(z, 4, BayCity.SIZE - 4);
        placeOwnCar(BayCity.road(street) + (x < BayCity.road(street) ? -4 : 4), atZ, 0);
        for (Car other : cars) {
            if (other != ownCar && other.isMine() && other.driver != Car.Driver.NOBODY && Math.hypot(other.x - ownCar.x, other.z - ownCar.z) < 7) {
                bring(other, NEAR);
            }
        }
        return true;
    }

    public void pulse() {
        if (pulses <= 0) {
            events.tell("no_pulse");
            return;
        }
        if (sincePulse < 1) {
            return;
        }
        pulses--;
        sincePulse = 0;
        events.pulse();
        for (Car other : cars) {
            if (other != vehicle() && Math.hypot(other.x - x, other.z - z) < PULSE_REACH) {
                other.stalled = 6;
            }
        }
        if (party != null) {
            party.pulse(ride == null ? -1 : ride.owner);
        }
    }

    /** Another player let one off. It leaves the car alone that they sit in. */
    void feelPulse(float fromX, float fromZ, boolean fromOwnCar) {
        for (Car other : cars) {
            if (other.isMine() && !(fromOwnCar && other == car) && Math.hypot(other.x - fromX, other.z - fromZ) < PULSE_REACH) {
                other.stalled = 6;
            }
        }
        if (Math.hypot(fromX - x, fromZ - z) < 80) {
            events.pulse();
        }
    }

    // Races against others

    void hearCall(Call heard) {
        if (job != null && job.isShared()) {
            return;
        }
        call = heard;
        callLeft = BayParty.COUNTDOWN;
        events.raceCalled(heard.from);
    }

    /** Whose race the player could join now, or -1. */
    public int raceCaller() {
        return call != null && callLeft > 1 ? call.from : -1;
    }

    public float raceCallLeft() {
        return callLeft;
    }

    public void joinRace() {
        if (raceCaller() >= 0) {
            lineUp(call.id, call.stops, call.reward, call.seconds, callLeft);
        }
    }

    /** Puts the player's car at the start, where it waits with the others. */
    private void lineUp(int race, List<BayCity.Spot> stops, int reward, float seconds, float waiting) {
        call = null;
        if (ride != null) {
            getOut();
        }
        int slot = party == null ? 0 : party.self();
        float startX = BayCity.road(RACE_X) + (slot % 2 == 0 ? BayCity.LANE : -BayCity.LANE);
        float startZ = BayCity.road(RACE_Z) + 10 + slot / 2 * 7.5F;
        if (car == null) {
            placeOwnCar(startX, startZ, 0);
            car = ownCar;
            car.driver = Car.Driver.PLAYER;
        }
        car.x = startX;
        car.z = startZ;
        car.yaw = 0;
        car.stop();
        x = startX;
        z = startZ;
        y = 0;
        viewYaw = 0;
        clearStart();
        job = new Job(Job.Kind.RACE, stops, reward, seconds);
        job.race = race;
        job.waiting = waiting;
        raceReward = reward;
    }

    private void clearStart() {
        for (Car other : cars) {
            if (other.isMine() && other != car && Math.abs(other.x - BayCity.road(RACE_X)) < 9 && other.z > BayCity.road(RACE_Z) - 8 && other.z < BayCity.road(RACE_Z) + 40) {
                if (other.driver == Car.Driver.NOBODY) {
                    park(other, 60);
                } else {
                    bring(other, NEAR);
                }
            }
        }
    }

    /** How far it is to the next stop. */
    float toGate() {
        return (float) Math.hypot(job.next().x() - x, job.next().z() - z);
    }

    /** Which place the player has in a race against others. */
    public int place() {
        return party == null ? 1 : party.place(job.race, job.done, toGate());
    }

    public int racers() {
        return party == null ? 1 : party.racers(job.race);
    }

    /** Someone finished a race. */
    void finished(int from, int race, int place, boolean self) {
        int reward = self ? place == 1 ? raceReward * 2 : place == 2 ? raceReward : raceReward / 2 : 0;
        cash += reward;
        events.raceDone(from, self, place, reward);
    }

    public void startJob(Job.Kind kind) {
        List<BayCity.Spot> stops = new ArrayList<>();
        int bonus = Math.min(jobsDone, 20) * 10;
        switch (kind) {
            case COURIER -> {
                BayCity.Spot last = OFFICES.get(kind);
                float way = 0;
                while (stops.size() < 4) {
                    BayCity.Spot spot = beside(random.nextInt(BayCity.BLOCKS), random.nextInt(BayCity.BLOCKS), random.nextBoolean());
                    float distance = Math.abs(spot.x() - last.x()) + Math.abs(spot.z() - last.z());
                    if (distance > 80 && distance < 260) {
                        stops.add(spot);
                        way += distance;
                        last = spot;
                    }
                }
                job = new Job(kind, stops, 180 + bonus, way / 9.5F + 25);
            }
            case RACE -> {
                int atX = RACE_X;
                int atZ = RACE_Z;
                int heading = 0;
                int gates = 11;
                while (stops.size() < gates) {
                    int turn = random.nextInt(3) == 0 ? heading : (heading + (random.nextBoolean() ? 1 : 3)) % 4;
                    int nextX = atX + Car.STEP_X[turn];
                    int nextZ = atZ + Car.STEP_Z[turn];
                    if (nextX >= 0 && nextZ >= 0 && nextX <= BayCity.BLOCKS && nextZ <= BayCity.BLOCKS) {
                        atX = nextX;
                        atZ = nextZ;
                        stops.add(new BayCity.Spot(BayCity.road(atX), BayCity.road(atZ)));
                    }
                    heading = turn;
                }
                float seconds = gates * 5.2F + 8;
                if (party != null && !party.isAlone()) {
                    int race = 1 + random.nextInt(Integer.MAX_VALUE - 1);
                    seconds *= 1.7F; // Here it matters who is first.
                    party.callRace(race, stops, 240, seconds);
                    lineUp(race, stops, 240, seconds, BayParty.COUNTDOWN);
                    return;
                }
                job = new Job(kind, stops, 240 + bonus, seconds);
            }
            case HOT -> {
                stops.add(beside(4 + random.nextInt(4), 4 + random.nextInt(4), random.nextBoolean()));
                job = new Job(kind, stops, 420 + bonus, 200);
                heat = Math.max(heat, 2.5F);
                untilPatrol = 0;
                calm = 0;
                events.heat(heat());
            }
        }
        events.tell("job_" + kind.name().toLowerCase(Locale.ROOT));
    }

    public void dropJob() {
        job = null;
    }

    // Garage

    private boolean pay(int price) {
        if (cash < price) {
            return false;
        }
        cash -= price;
        return true;
    }

    public void buyPulses() {
        if (pulses < 9 && pay(PULSE_PRICE)) {
            pulses++;
        }
    }

    public void tuneEngine() {
        if (engine < MAX_TUNING && pay(tuningPrice(engine))) {
            engine++;
            renewCar();
        }
    }

    public void tuneTires() {
        if (tires < MAX_TUNING && pay(tuningPrice(tires))) {
            tires++;
            renewCar();
        }
    }

    public void nextPaint() {
        paint = (paint + 1) % PAINTS.length;
        renewCar();
    }

    /** Takes a car of this type out of the garage, after buying it if need be. */
    public void choose(Car.Type type) {
        if (type == Car.Type.COMET && !owns(type) || !owns(type) && !pay(price(type))) {
            return;
        }
        owned |= 1 << type.ordinal();
        chosen = type;
        renewCar();
    }

    private void renewCar() {
        if (vehicle() != null) { // A borrowed car stays at the garage.
            getOut();
        }
        placeOwnCar(GARAGE.x() - 3, GARAGE.z(), (float) Math.PI / 2);
        for (Car other : cars) {
            if (other != ownCar && other.isMine() && Math.hypot(other.x - ownCar.x, other.z - ownCar.z) < 6) {
                if (other.driver == Car.Driver.NOBODY) {
                    park(other, 40);
                } else {
                    bring(other, NEAR);
                }
            }
        }
    }

    // Playing

    /** Goes on by a moment, which must be a short one. */
    public void step(float seconds) {
        time = (time + seconds / DAY) % 1;
        sincePulse += seconds;
        sinceLook += seconds;
        untilCrash -= seconds;
        for (Car other : List.copyOf(cars)) {
            if (!other.isMine()) {
                other.glide(seconds);
            } else if (other != car) {
                driveItself(other, seconds);
            }
        }
        if (ride != null && (ride.driver != Car.Driver.PLAYER || !cars.contains(ride))) {
            getOut(); // The driver has left.
        }
        if (job != null && job.waiting > 0) {
            waitForStart(seconds);
        } else if (car != null) {
            drive(seconds);
        } else if (ride != null) {
            x = ride.x;
            z = ride.z;
            y = 0;
            followWithView(ride, seconds);
        } else {
            walk(seconds);
        }
        collide();
        for (Walker walker : walkers) {
            if (!walker.isMine()) {
                walker.glide(seconds);
                continue;
            }
            walker.step(seconds);
            scare(walker);
            if (Math.hypot(walker.x - x, walker.z - z) > FAR && !isSeenByOthers(walker.x, walker.z)) {
                bring(walker, NEAR);
            }
        }
        if (call != null && (callLeft -= seconds) <= 0) {
            call = null;
        }
        if ((untilBalance -= seconds) < 0) {
            untilBalance = 0.5F;
            balance();
        }
        findCells();
        if (!away) {
            patrol(seconds);
        }
        if (!away || job != null && job.isShared()) {
            work(seconds);
        }
    }

    private void waitForStart(float seconds) {
        job.waiting -= seconds;
        if (car == null) {
            job = null; // Towed, or got out.
            return;
        }
        car.stop();
        followWithView(car, seconds);
        if (job.waiting <= 0) {
            events.tell("go");
        }
    }

    private boolean isSeenByOthers(float atX, float atZ) {
        return party != null && party.isNear(atX, atZ, 60);
    }

    /** Where several players are close together, each of their games brings only a part of the traffic. */
    private void balance() {
        int crowd = party == null ? 1 : party.crowd();
        balanceCars(Car.Driver.TRAFFIC, TRAFFIC / crowd);
        balanceCars(Car.Driver.NOBODY, PARKED / crowd);
        long people = walkers.stream().filter(Walker::isMine).count();
        if (people < WALKERS / crowd) {
            addWalker(NEAR);
        } else if (people > WALKERS / crowd) {
            walkers.stream().filter(walker -> walker.isMine() && isOutOfSight(walker.x, walker.z)).findFirst().ifPresent(walkers::remove);
        }
    }

    private void balanceCars(Car.Driver driver, int wanted) {
        List<Car> all = cars.stream().filter(other -> other.isMine() && !other.own && other.driver == driver).toList();
        if (all.size() < wanted) {
            if (driver == Car.Driver.TRAFFIC) {
                addTraffic(random.nextInt(60), NEAR);
            } else {
                addParked(random.nextInt(60), NEAR);
            }
        } else if (all.size() > wanted) {
            all.stream().filter(other -> isOutOfSight(other.x, other.z)).findFirst().ifPresent(cars::remove);
        }
    }

    private boolean isOutOfSight(float atX, float atZ) {
        return Math.hypot(atX - x, atZ - z) > 45 && (party == null || !party.isNear(atX, atZ, 45));
    }

    private void drive(float seconds) {
        car.drive(wishes.forward, wishes.right, wishes.jump, seconds);
        x = car.x;
        z = car.z;
        y = 0;
        followWithView(car, seconds);
    }

    private void followWithView(Car car, float seconds) {
        // The camera goes back behind the car when it is left alone.
        if (sinceLook > 1 && Math.abs(car.speed()) > 2) {
            float behind = car.speed() < -2 ? car.yaw + (float) Math.PI : car.yaw;
            viewYaw += angle(behind - viewYaw) * (1 - (float) Math.exp(-3.5 * seconds));
            viewPitch += (0.27F - viewPitch) * (1 - (float) Math.exp(-2 * seconds));
        }
    }

    private void walk(float seconds) {
        float length = (float) Math.hypot(wishes.forward, wishes.right);
        walking = length > 0;
        if (walking) {
            float speed = (wishes.run ? RUN : WALK) * seconds;
            float wanted = viewYaw + (float) Math.atan2(wishes.right, wishes.forward);
            yaw += angle(wanted - yaw) * (1 - (float) Math.exp(-14 * seconds));
            x += (float) Math.sin(wanted) * speed;
            z -= (float) Math.cos(wanted) * speed;
            walked += speed;
        }
        if (wishes.jump && y == 0) {
            speedY = JUMP;
        }
        speedY -= GRAVITY * seconds;
        y = Math.max(0, y + speedY * seconds);
        if (y == 0) {
            speedY = 0;
        }
        BayCity.Spot out = city.pushOut(x, z, 0.4F);
        if (out != null) {
            x += out.x();
            z += out.z();
        }
        for (Car other : cars) {
            for (int end = -1; end <= 1; end += 2) {
                float dx = x - other.circleX(end);
                float dz = z - other.circleZ(end);
                float distance = Math.max(0.01F, (float) Math.hypot(dx, dz));
                float apart = other.radius() + 0.4F;
                if (distance < apart && y < other.type.height) {
                    x += dx / distance * (apart - distance);
                    z += dz / distance * (apart - distance);
                }
            }
        }
    }

    /** The same direction as an angle between half a turn to the left and to the right. */
    public static float angle(float radians) {
        return (float) Math.IEEEremainder(radians, Math.PI * 2);
    }

    // Other cars

    /** Puts a car on a street that the player does not see from near. */
    private void bring(Car car, float atLeast) {
        bring(car, atLeast, FAR - 10);
    }

    private void bring(Car car, float atLeast, float atMost) {
        for (int i = 0; i < 60; i++) {
            car.heading = random.nextInt(4);
            car.nodeX = random.nextInt(BayCity.BLOCKS + 1);
            car.nodeZ = random.nextInt(BayCity.BLOCKS + 1);
            int fromX = car.nodeX - Car.STEP_X[car.heading];
            int fromZ = car.nodeZ - Car.STEP_Z[car.heading];
            if (fromX < 0 || fromZ < 0 || fromX > BayCity.BLOCKS || fromZ > BayCity.BLOCKS) {
                continue;
            }
            float back = 10 + random.nextFloat() * 24;
            float atX = BayCity.road(car.nodeX) - Car.STEP_X[car.heading] * back - Car.STEP_Z[car.heading] * BayCity.LANE;
            float atZ = BayCity.road(car.nodeZ) - Car.STEP_Z[car.heading] * back + Car.STEP_X[car.heading] * BayCity.LANE;
            double distance = Math.hypot(atX - x, atZ - z);
            boolean isFree = cars.stream().allMatch(other -> other == car || Math.hypot(other.x - atX, other.z - atZ) > 8)
                    && (party == null || !party.isNear(atX, atZ, Math.min(atLeast, 45)));
            if (isFree && distance > atLeast && distance < atMost) {
                car.x = atX;
                car.z = atZ;
                car.yaw = car.heading * (float) Math.PI / 2;
                car.stop();
                car.stalled = 0;
                car.stuck = 0;
                return;
            }
        }
    }

    /** Puts a car at the side of a street. */
    private void park(Car car, float atLeast) {
        for (int i = 0; i < 60; i++) {
            BayCity.Spot spot = beside(random.nextInt(BayCity.BLOCKS), random.nextInt(BayCity.BLOCKS), true);
            float atX = spot.x() + random.nextInt(3) * 7 - 7;
            float atZ = spot.z() + 0.9F;
            double distance = Math.hypot(atX - x, atZ - z);
            boolean isFree = Math.hypot(atX - GARAGE.x(), atZ - GARAGE.z()) > 14 && OFFICES.values().stream().allMatch(office -> Math.hypot(office.x() - atX, office.z() - atZ) > 9)
                    && cars.stream().allMatch(other -> other == car || Math.hypot(other.x - atX, other.z - atZ) > 7);
            if (isFree && distance > atLeast && distance < FAR) {
                car.x = atX;
                car.z = atZ;
                car.yaw = -(float) Math.PI / 2 + (float) Math.PI;
                car.stop();
                return;
            }
        }
    }

    private void driveItself(Car car, float seconds) {
        double distance = Math.hypot(car.x - x, car.z - z);
        boolean seen = isSeenByOthers(car.x, car.z);
        if (car.driver == Car.Driver.NOBODY) {
            car.drive(0, 0, true, seconds);
            if (distance > FAR + 30 && !car.own && !seen) {
                park(car, NEAR);
            }
            return;
        }
        if (distance > FAR + 15 && !seen) {
            if (car.driver == Car.Driver.TRAFFIC) {
                bring(car, NEAR);
            } else {
                cars.remove(car);
            }
            return;
        }
        boolean patrol = car.driver == Car.Driver.PATROL;
        boolean sees = patrol && distance < 48 && city.isClear(car.x, car.z, x, z);
        float wantedSpeed;
        float wantedYaw;
        if (sees) {
            // Straight at where the player will be.
            Car chased = vehicle();
            float ahead = chased == null ? 0 : Math.min(0.8F, (float) distance / 40);
            float toX = x + (chased == null ? 0 : chased.speedX * ahead) - car.x;
            float toZ = z + (chased == null ? 0 : chased.speedZ * ahead) - car.z;
            wantedYaw = (float) Math.atan2(toX, -toZ);
            wantedSpeed = distance < 9 ? Math.max(3, chased == null ? 0 : Math.abs(chased.speed()) + 3) : 17 + heat() * 2.5F;
            nearestNode(car);
        } else {
            wantedYaw = followStreet(car, patrol);
            wantedSpeed = patrol ? 16 + heat() : car.type == Car.Type.DART ? 12 : 9.5F;
        }
        float off = angle(wantedYaw - car.yaw);
        if (Math.abs(off) > 0.45F) {
            wantedSpeed = Math.min(wantedSpeed, patrol ? 9 : 5.5F);
        }
        if (!patrol && car.impatient <= 0 && isBlocked(car)) {
            wantedSpeed = 0;
        }
        car.impatient -= seconds;
        float speed = car.speed();
        car.stuck = Math.abs(speed) < 1 && car.stalled <= 0 ? car.stuck + seconds : 0;
        if (patrol && car.stuck > 1.5F && distance > 7) {
            car.reversing = 1.1F;
            car.stuck = 0;
        } else if (!patrol && car.stuck > 5) {
            car.impatient = 2.5F;
            car.stuck = 0;
        }
        if (car.reversing > 0) {
            car.reversing -= seconds;
            car.drive(-1, -Math.signum(off), false, seconds);
            return;
        }
        float throttle = Math.clamp((wantedSpeed - speed) * 0.5F, -1, 1);
        car.drive(speed < 0.3F && wantedSpeed == 0 ? 0 : throttle, Math.clamp(off * 2.2F, -1, 1), false, seconds);
    }

    private static void nearestNode(Car car) {
        car.nodeX = Math.clamp(Math.round((car.x - BayCity.ROAD / 2F) / BayCity.PITCH), 0, BayCity.BLOCKS);
        car.nodeZ = Math.clamp(Math.round((car.z - BayCity.ROAD / 2F) / BayCity.PITCH), 0, BayCity.BLOCKS);
        car.heading = Math.floorMod(Math.round(car.yaw / ((float) Math.PI / 2)), 4);
    }

    /** Which way to point to stay in the right lane, and picks the next street before each crossing. */
    private float followStreet(Car car, boolean chasing) {
        int stepX = Car.STEP_X[car.heading];
        int stepZ = Car.STEP_Z[car.heading];
        float left = (BayCity.road(car.nodeX) - car.x) * stepX + (BayCity.road(car.nodeZ) - car.z) * stepZ;
        if (left < 4.5F) {
            int next = -1;
            float best = Float.MAX_VALUE;
            for (int turn = 0; turn < 4; turn++) {
                int nextX = car.nodeX + Car.STEP_X[turn];
                int nextZ = car.nodeZ + Car.STEP_Z[turn];
                if (turn == (car.heading + 2) % 4 || nextX < 0 || nextZ < 0 || nextX > BayCity.BLOCKS || nextZ > BayCity.BLOCKS) {
                    continue;
                }
                float cost = chasing ? (float) Math.hypot(BayCity.road(nextX) - x, BayCity.road(nextZ) - z) : random.nextFloat();
                if (cost < best) {
                    best = cost;
                    next = turn;
                }
            }
            car.heading = next;
            car.nodeX += Car.STEP_X[next];
            car.nodeZ += Car.STEP_Z[next];
            stepX = Car.STEP_X[next];
            stepZ = Car.STEP_Z[next];
        }
        // A point on the lane, a little ahead.
        float laneX = BayCity.road(car.nodeX) - stepZ * BayCity.LANE;
        float laneZ = BayCity.road(car.nodeZ) + stepX * BayCity.LANE;
        float toX = stepX != 0 ? stepX * 7 : laneX - car.x;
        float toZ = stepZ != 0 ? stepZ * 7 : laneZ - car.z;
        return (float) Math.atan2(toX, -toZ);
    }

    private boolean isBlocked(Car car) {
        float sin = (float) Math.sin(car.yaw);
        float cos = (float) Math.cos(car.yaw);
        float look = 4.5F + car.speed() * 0.7F;
        for (Car other : cars) {
            if (other != car && isAhead(other.x - car.x, other.z - car.z, sin, cos, look + other.type.length / 2, 1.9F)) {
                return true;
            }
        }
        if (vehicle() == null && isAhead(x - car.x, z - car.z, sin, cos, look + 1, 1.7F)) {
            return true;
        }
        if (party != null) {
            for (BayParty.Friend friend : party.friends()) {
                if (friend.onFoot && isAhead(friend.x - car.x, friend.z - car.z, sin, cos, look + 1, 1.7F)) {
                    return true;
                }
            }
        }
        for (Walker walker : walkers) {
            if (isAhead(walker.x - car.x, walker.z - car.z, sin, cos, look, 1.5F)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isAhead(float dx, float dz, float sin, float cos, float reach, float beside) {
        float along = dx * sin - dz * cos;
        return along > 0 && along < reach && Math.abs(dx * cos + dz * sin) < beside;
    }

    // Bumping into things

    private void collide() {
        for (int i = 0; i < cars.size(); i++) {
            Car a = cars.get(i);
            for (int end = -1; end <= 1 && a.isMine(); end += 2) {
                BayCity.Spot out = city.pushOut(a.circleX(end), a.circleZ(end), a.radius());
                if (out != null) {
                    a.x += out.x();
                    a.z += out.z();
                    float length = Math.max(0.0001F, (float) Math.hypot(out.x(), out.z()));
                    crash(a, a.bump(out.x() / length, out.z() / length, 0.25F));
                }
            }
            for (int j = i + 1; j < cars.size(); j++) {
                Car b = cars.get(j);
                if ((a.isMine() || b.isMine()) && Math.abs(a.x - b.x) < 7 && Math.abs(a.z - b.z) < 7) {
                    collide(a, b);
                }
            }
        }
        if (car != null) {
            x = car.x;
            z = car.z;
        }
    }

    private void collide(Car a, Car b) {
        for (int endA = -1; endA <= 1; endA += 2) {
            for (int endB = -1; endB <= 1; endB += 2) {
                float dx = a.circleX(endA) - b.circleX(endB);
                float dz = a.circleZ(endA) - b.circleZ(endB);
                float distance = Math.max(0.01F, (float) Math.hypot(dx, dz));
                float over = a.radius() + b.radius() - distance;
                if (over <= 0) {
                    continue;
                }
                dx /= distance;
                dz /= distance;
                // The game of the other player moves theirs.
                if (a.isMine()) {
                    a.x += dx * over / 2;
                    a.z += dz * over / 2;
                }
                if (b.isMine()) {
                    b.x -= dx * over / 2;
                    b.z -= dz * over / 2;
                }
                float into = (b.speedX - a.speedX) * dx + (b.speedZ - a.speedZ) * dz;
                if (into > 0) {
                    float share = into * 0.6F;
                    if (a.isMine()) {
                        a.speedX += dx * share;
                        a.speedZ += dz * share;
                    }
                    if (b.isMine()) {
                        b.speedX -= dx * share;
                        b.speedZ -= dz * share;
                    }
                    if (a == car || b == car) {
                        Car other = a == car ? b : a;
                        crash(car, into);
                        if (into > 5 && other.driver == Car.Driver.PATROL && heat > 0) {
                            addHeat(0.15F);
                        } else if (into > 7 && other.driver == Car.Driver.TRAFFIC) {
                            addHeat(0.25F);
                        }
                    }
                }
            }
        }
    }

    private void crash(Car which, float strength) {
        if (which == car && strength > 3 && untilCrash <= 0) {
            untilCrash = 0.25F;
            events.crash(strength);
        }
    }

    /** Nobody gets hurt in Volt Bay: people are quick on their feet. */
    private void scare(Walker walker) {
        if (walker.jump > 0) {
            return;
        }
        for (Car other : cars) {
            float dx = walker.x - other.x;
            float dz = walker.z - other.z;
            float speed = (float) Math.hypot(other.speedX, other.speedZ);
            if (speed < 3.5F || dx * dx + dz * dz > 80) {
                continue;
            }
            float along = (dx * other.speedX + dz * other.speedZ) / speed;
            float beside = (dx * -other.speedZ + dz * other.speedX) / speed;
            if (along > -1 && along < 2.5F + speed * 0.28F && Math.abs(beside) < 1.7F) {
                float side = beside < 0 ? -1 : 1;
                walker.dodge(-other.speedZ / speed * side, other.speedX / speed * side);
                if (other == car) {
                    events.yelp();
                    addHeat(0.3F);
                }
                return;
            }
        }
    }

    private void bring(Walker walker, float atLeast) {
        for (int i = 0; i < 40; i++) {
            walker.put(random.nextInt(BayCity.BLOCKS), random.nextInt(BayCity.BLOCKS), random.nextFloat() * 4 * Walker.SIDE,
                    (random.nextBoolean() ? 1 : -1) * (1.1F + random.nextFloat() * 0.7F));
            double distance = Math.hypot(walker.x - x, walker.z - z);
            if (distance >= atLeast && distance < FAR - 10) {
                return;
            }
        }
    }

    private void putNear(Walker walker, float atX, float atZ) {
        int blockX = Math.clamp((int) ((atX - BayCity.ROAD / 2F) / BayCity.PITCH), 0, BayCity.BLOCKS - 1);
        int blockZ = Math.clamp((int) ((atZ - BayCity.ROAD / 2F) / BayCity.PITCH), 0, BayCity.BLOCKS - 1);
        float best = Float.MAX_VALUE;
        float place = 0;
        for (float at = 0; at < 4 * Walker.SIDE; at++) {
            walker.put(blockX, blockZ, at, 1.4F);
            float distance = (float) Math.hypot(walker.x - atX, walker.z - atZ);
            if (distance < best) {
                best = distance;
                place = at;
            }
        }
        walker.put(blockX, blockZ, place, 1.4F);
        walker.offX = atX - walker.x;
        walker.offZ = atZ - walker.z;
    }

    // The patrol

    private void addHeat(float by) {
        int before = heat();
        heat = Math.min(MAX_HEAT, heat + by);
        if (heat() > before) {
            events.heat(heat());
        }
        calm = 0;
    }

    private void patrol(float seconds) {
        // A little bad driving is soon forgotten. From one full mark on, they come.
        int wanted = heat < 1 ? 0 : Math.min(5, (int) heat + 1);
        List<Car> patrol = cars.stream().filter(other -> other.isMine() && other.driver == Car.Driver.PATROL).toList();
        untilPatrol -= seconds;
        if (patrol.size() < wanted && untilPatrol <= 0) {
            untilPatrol = 3;
            Car car = new Car(Car.Type.PATROL, PATROL_PAINT, Car.Driver.PATROL, -500, -500, 0);
            bring(car, 55, 100);
            if (car.x > -500) {
                add(car);
            }
        }
        boolean near = false;
        boolean beside = false;
        for (Car other : patrol) {
            float distance = (float) Math.hypot(other.x - x, other.z - z);
            if (other.stalled <= 0) {
                near |= distance < 55;
                beside |= distance < (vehicle() == null ? 4.5F : 6.5F);
            }
            if (wanted == 0) {
                other.driver = Car.Driver.TRAFFIC; // Back to its round.
            }
        }
        if (heat > 0) {
            calm = near ? 0 : calm + seconds;
            if (calm > (heat < 1 ? 3 : CALM_TIME)) {
                calm = 0;
                heat = Math.max(0, heat < 1 ? 0 : heat - 1);
                events.heat(heat());
            }
        }
        boolean stopped = vehicle() == null || Math.abs(vehicle().speed()) < 2.5F;
        caught = heat >= 1 && beside && stopped ? caught + seconds : Math.max(0, caught - seconds * 2);
        if (caught > CAUGHT_TIME) {
            int fine = Math.min(cash, 50 + cash / 10);
            cash -= fine;
            heat = 0;
            caught = 0;
            job = null;
            cars.removeIf(other -> other.isMine() && other.driver == Car.Driver.PATROL);
            if (car != null) {
                car.driver = Car.Driver.NOBODY;
            }
            startAtGarage();
            events.heat(0);
            events.tell("towed");
        }
    }

    // Jobs and what lies around

    private void findCells() {
        for (int i = 0; i < city.cells.size(); i++) {
            if (!hasFound(i) && isAt(city.cells.get(i), vehicle() == null ? 1.6F : 2.6F)) {
                found |= 1L << i;
                cash += CELL_REWARD;
                events.cell(cellsFound());
            }
        }
    }

    private void work(float seconds) {
        if (job == null || job.waiting > 0) {
            return;
        }
        job.seconds -= seconds;
        if (job.seconds <= 0) {
            job = null;
            events.tell("too_late");
            return;
        }
        boolean race = job.kind == Job.Kind.RACE;
        boolean slow = vehicle() == null || Math.abs(vehicle().speed()) < 6;
        if (!isAt(job.next(), race ? GATE_REACH : STOP_REACH) || !race && !slow) {
            return;
        }
        if (job.kind == Job.Kind.HOT && heat >= 1) {
            return; // Not with the patrol behind.
        }
        if (++job.done < job.stops.size()) {
            events.stop();
            return;
        }
        jobsDone++;
        if (job.isShared() && party != null) {
            party.finish(job.race);
            job = null;
            return;
        }
        int reward = job.reward + (int) job.seconds;
        cash += reward;
        job = null;
        events.jobDone(reward);
    }

    // Saving

    public Map<String, String> save() {
        Map<String, String> saved = new HashMap<>();
        saved.put("bay", String.join(" ", List.of("1", Integer.toString(cash), Integer.toString(pulses), Integer.toString(engine), Integer.toString(tires),
                Integer.toString(paint), Integer.toString(chosen.ordinal()), Integer.toString(owned), Long.toString(found), Integer.toString(jobsDone),
                Float.toString(time), Float.toString(x), Float.toString(z))));
        return saved;
    }

    /** Goes on with a saved game. What can not be read starts anew. */
    public void load(Map<String, String> saved) {
        String[] all = saved.getOrDefault("bay", "").split(" ");
        if (all.length < 13) {
            return;
        }
        try {
            cash = Math.max(0, Integer.parseInt(all[1]));
            pulses = Math.clamp(Integer.parseInt(all[2]), 0, 9);
            engine = Math.clamp(Integer.parseInt(all[3]), 0, MAX_TUNING);
            tires = Math.clamp(Integer.parseInt(all[4]), 0, MAX_TUNING);
            paint = Math.floorMod(Integer.parseInt(all[5]), PAINTS.length);
            chosen = Car.Type.values()[Math.clamp(Integer.parseInt(all[6]), 0, Car.Type.COMET.ordinal())];
            owned = Integer.parseInt(all[7]) | 1;
            found = Long.parseLong(all[8]) & (1L << BayCity.CELLS) - 1;
            jobsDone = Math.max(0, Integer.parseInt(all[9]));
            time = Math.clamp(Float.parseFloat(all[10]), 0, 1);
            if (!owns(chosen)) {
                chosen = Car.Type.ZIP;
            }
            float savedX = Float.parseFloat(all[11]);
            float savedZ = Float.parseFloat(all[12]);
            startAtGarage();
            if (Float.isFinite(savedX) && Float.isFinite(savedZ) && city.pushOut(savedX, savedZ, 0.5F) == null) {
                x = savedX;
                z = savedZ;
                callCar();
            }
        } catch (NumberFormatException e) {
            // A broken save.
        }
    }
}
