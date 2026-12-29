package com.phonecraft.game.sky;

import com.phonecraft.game.party.Heard;
import com.phonecraft.game.party.Message;
import com.phonecraft.game.party.PartyLine;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Several players on the same islands. Each game moves its own player and the glooms that are after that one, and tells the others.
 * The world is that of the host. Changes to it go to everyone in one order, so that it stays the same for all.
 */
public final class SkyParty {
    private static final float TELL_TIME = 0.1F;
    private static final float WORLD_TIME = 1;
    private static final int PIECE = 15_000;
    private static final int MAX_PIECES = 8;
    /** So much may the time of day be off before it jumps. */
    private static final float TIME_OFF = 0.004F;
    private static final int GIFT = 8;
    private static final float GIFT_REACH = 5;
    private static final Kind[] KINDS = Kind.values();

    private enum Kind { STATE, BLOCK, WORLD, ISLANDS, STAR, HIT, REWARD, GIFT }

    /** Another player. */
    public static final class Friend {
        public final int index;
        public float x;
        public float y;
        public float z;
        public float yaw;
        public float pitch;
        public float walked;
        public boolean gliding;
        public boolean digging;
        /** Whether they look at the menu. */
        public boolean away;
        /** What they have in the hand, or air. */
        public Block block = Block.AIR;
        public int pick;
        public final List<SkyGame.Gloom> glooms = new ArrayList<>();
        /** Whether they have told where they are. */
        public boolean here;
        private float toX;
        private float toY;
        private float toZ;
        private float toYaw;
        private float toPitch;
        private float toWalked;

        private Friend(int index) {
            this.index = index;
        }

        private void step(float seconds) {
            float share = 1 - (float) Math.exp(-12 * seconds);
            x += (toX - x) * share;
            y += (toY - y) * share;
            z += (toZ - z) * share;
            yaw += (float) Math.IEEEremainder(toYaw - yaw, Math.PI * 2) * share;
            pitch += (toPitch - pitch) * share;
            walked += (toWalked - walked) * share;
            for (SkyGame.Gloom gloom : glooms) {
                gloom.age += seconds;
                gloom.x += (gloom.toX - gloom.x) * share;
                gloom.y += (gloom.toY - gloom.y) * share;
                gloom.z += (gloom.toZ - gloom.z) * share;
            }
        }

        private boolean touches(int blockX, int blockY, int blockZ) {
            return here && toX + 0.3F > blockX && toX - 0.3F < blockX + 1 && toZ + 0.3F > blockZ && toZ - 0.3F < blockZ + 1
                    && toY + SkyGame.TALL > blockY && toY < blockY + 1;
        }
    }

    /** What the game of a guest starts from. */
    public interface Arrival {
        void arrived(long seed, boolean free, String changes, float time, int stars);
    }

    private final PartyLine line;
    private final SkyGame.Events events;
    private final Arrival arrival;
    private final Map<Integer, Friend> friends = new TreeMap<>();
    /** For each place, how many own changes have not come back yet. Until then, what others did there came first. */
    private final Map<Integer, Integer> underway = new HashMap<>();
    /** What was heard before the world was there. */
    private final List<byte[]> early = new ArrayList<>();
    private final List<Integer> earlyFrom = new ArrayList<>();
    private String[] pieces;
    private SkyGame game;
    private float untilTell;
    private float untilWorld;

    /** The game is that of the host, or null for a guest, who gets one when the world arrives. */
    public SkyParty(PartyLine line, SkyGame game, SkyGame.Events events, Arrival arrival) {
        this.line = line;
        this.events = events;
        this.arrival = arrival;
        this.game = game;
        if (game != null) {
            game.party = this;
        }
    }

    public Iterable<Friend> friends() {
        return friends.values();
    }

    public Friend friend(int index) {
        return friends.get(index);
    }

    public boolean isGuest() {
        return !line.isHost();
    }

    /** Whether the world is there. */
    public boolean isReady() {
        return game != null;
    }

    // Who is there

    public void came(int index) {
        friends.put(index, new Friend(index));
        if (line.isHost()) {
            tellIslands(index);
        }
        untilTell = 0;
    }

    public void went(int index) {
        friends.remove(index);
    }

    /** Goes on with another game: of the host, a new world for everyone, or of a guest, the one that has just arrived. */
    public void use(SkyGame next) {
        game = next;
        game.party = this;
        underway.clear();
        if (line.isHost()) {
            tellIslands(PartyLine.OTHERS);
        }
    }

    private void tellIslands(int to) {
        String changes = game.world.save();
        int count = changes.length() / PIECE + 1;
        for (int i = 0; i < count; i++) {
            line.say(to, new Message(Kind.ISLANDS).number(i).number(count).whole((int) (game.world.seed >> 32)).whole((int) game.world.seed)
                    .flags(game.free).real(game.time()).number(game.stars)
                    .text(changes.substring(i * PIECE, Math.min(changes.length(), (i + 1) * PIECE))).bytes());
        }
    }

    // Telling

    /** Goes on by a moment, after the game has. */
    public void step(float seconds) {
        friends.values().forEach(friend -> friend.step(seconds));
        if (game == null || friends.isEmpty()) {
            return;
        }
        untilTell -= seconds;
        if (untilTell <= 0) {
            untilTell = TELL_TIME;
            line.say(PartyLine.OTHERS, state());
        }
        untilWorld -= seconds;
        if (line.isHost() && untilWorld <= 0) {
            untilWorld = WORLD_TIME;
            tellWorld();
        }
    }

    private byte[] state() {
        Message message = new Message(Kind.STATE).real(game.x).real(game.y).real(game.z).angle(game.yaw).angle(game.pitch).real(game.walked)
                .flags(game.isGliding(), game.wishes.dig, game.away).number(game.count(game.inHand()) > 0 ? game.inHand().ordinal() : 0).number(game.free ? 3 : game.pick)
                .number(game.glooms.size());
        for (SkyGame.Gloom gloom : game.glooms) {
            message.number(gloom.id).real(gloom.x).real(gloom.y).real(gloom.z);
        }
        return message.bytes();
    }

    private void tellWorld() {
        line.say(PartyLine.OTHERS, new Message(Kind.WORLD).whole((int) game.world.seed).real(game.time()).number(game.stars).bytes());
    }

    private static int place(int x, int y, int z) {
        return (y * Islands.SIZE + z) * Islands.SIZE + x;
    }

    void changed(int x, int y, int z, Block block) {
        underway.merge(place(x, y, z), 1, Integer::sum);
        line.say(PartyLine.ALL, new Message(Kind.BLOCK).whole((int) game.world.seed).number(x).number(y).number(z).number(block.ordinal()).bytes());
    }

    void starGiven() {
        if (line.isHost()) {
            tellWorld();
        } else {
            line.say(line.host(), new Message(Kind.STAR).whole((int) game.world.seed).bytes());
        }
    }

    boolean isInTheWay(int x, int y, int z) {
        return friends.values().stream().anyMatch(friend -> friend.touches(x, y, z));
    }

    void hit(Friend friend, SkyGame.Gloom gloom, float pushX, float pushZ) {
        line.say(friend.index, new Message(Kind.HIT).number(gloom.id).real(pushX).real(pushZ).bytes());
    }

    /** The friend who is close and in the middle of the view, or null. */
    public Friend friendInView() {
        Friend best = null;
        float least = GIFT_REACH;
        for (Friend friend : friends.values()) {
            float distance = friend.here ? game.distanceInView(friend.x, friend.y + 1, friend.z, 0.8F) : -1;
            if (distance >= 0 && distance < least) {
                least = distance;
                best = friend;
            }
        }
        return best;
    }

    /** Hands some of what is in the hand to the friend in view. Returns how many, or 0. */
    public int give() {
        Friend friend = friendInView();
        Block block = game.inHand();
        int count = friend == null || game.free ? 0 : Math.min(GIFT, game.count(block));
        if (count > 0) {
            game.give(block, -count);
            line.say(friend.index, new Message(Kind.GIFT).number(block.ordinal()).number(count).bytes());
        }
        return count;
    }

    // Hearing

    /** What can not be understood is left out. */
    public void hear(int from, byte[] data) {
        try {
            Heard heard = new Heard(data);
            Kind kind = heard.one(KINDS);
            if (kind == Kind.ISLANDS) {
                if (from == line.host() && isGuest()) {
                    hearIslands(heard);
                }
            } else if (game == null) {
                if (kind == Kind.BLOCK) {
                    early.add(data);
                    earlyFrom.add(from);
                }
            } else {
                hear(from, kind, heard);
            }
        } catch (IllegalArgumentException e) {
            // From a game that is not like this one.
        }
    }

    private void hearIslands(Heard heard) {
        int index = heard.number();
        int count = heard.number();
        long seed = (long) heard.whole() << 32 | heard.whole() & 0xFFFFFFFFL;
        boolean free = Heard.flag(heard.number(), 0);
        float time = heard.real();
        int stars = heard.number();
        String piece = heard.text();
        if (count > MAX_PIECES || index >= count) {
            return;
        }
        if (index == 0) {
            pieces = new String[count];
        }
        if (pieces == null || pieces.length != count) {
            return;
        }
        pieces[index] = piece;
        if (index < count - 1) {
            return;
        }
        String changes = String.join("", pieces);
        pieces = null;
        arrival.arrived(seed, free, changes, Math.clamp(time, 0, 1), Math.min(stars, SkyGame.STARS_WANTED));
        // Some of this may be in the world already. All of it again, in order, gives the same as everywhere else.
        List<byte[]> before = List.copyOf(early);
        List<Integer> from = List.copyOf(earlyFrom);
        early.clear();
        earlyFrom.clear();
        for (int i = 0; i < before.size(); i++) {
            hear(from.get(i), before.get(i));
        }
    }

    private void hear(int from, Kind kind, Heard heard) {
        Friend friend = friends.get(from);
        switch (kind) {
            case STATE -> {
                if (friend != null) {
                    hearState(friend, heard);
                }
            }
            case BLOCK -> {
                if (heard.whole() == (int) game.world.seed) {
                    hearBlock(from, heard.number(), heard.number(), heard.number(), Block.of(heard.number()));
                }
            }
            case WORLD -> {
                if (from == line.host() && heard.whole() == (int) game.world.seed) {
                    game.setTime(Math.clamp(heard.real(), 0, 1), TIME_OFF);
                    hearStars(Math.min(heard.number(), SkyGame.STARS_WANTED));
                }
            }
            case STAR -> {
                if (line.isHost() && heard.whole() == (int) game.world.seed) {
                    hearStars(Math.min(game.stars + 1, SkyGame.STARS_WANTED));
                    tellWorld();
                }
            }
            case HIT -> {
                int id = heard.number();
                float pushX = heard.real();
                float pushZ = heard.real();
                game.glooms.stream().filter(gloom -> gloom.id == id).findFirst().ifPresent(gloom -> {
                    if (game.hit(gloom, Math.clamp(pushX, -20, 20), Math.clamp(pushZ, -20, 20))) {
                        line.say(from, new Message(Kind.REWARD).bytes());
                    }
                });
            }
            case REWARD -> game.give(Block.AMBER, 1);
            case GIFT -> {
                Block block = Block.of(heard.number());
                int count = Math.min(heard.number(), GIFT);
                if (List.of(Block.CARRIED).contains(block) && friend != null) {
                    game.give(block, count);
                    events.gift(from, block, count);
                }
            }
            case ISLANDS -> { }
        }
    }

    private void hearStars(int stars) {
        if (stars > game.stars) {
            game.stars = stars;
            events.starGiven(stars);
        }
    }

    private void hearState(Friend friend, Heard heard) {
        friend.toX = heard.real();
        friend.toY = heard.real();
        friend.toZ = heard.real();
        friend.toYaw = heard.angle();
        friend.toPitch = heard.angle();
        friend.toWalked = heard.real();
        int flags = heard.number();
        friend.gliding = Heard.flag(flags, 0);
        friend.digging = Heard.flag(flags, 1);
        friend.away = Heard.flag(flags, 2);
        friend.block = Block.of(heard.number());
        friend.pick = heard.number();
        if (!friend.here || Math.hypot(friend.toX - friend.x, friend.toZ - friend.z) > 12 || Math.abs(friend.toY - friend.y) > 12) {
            friend.here = true;
            friend.x = friend.toX;
            friend.y = friend.toY;
            friend.z = friend.toZ;
            friend.yaw = friend.toYaw;
            friend.walked = friend.toWalked;
        }
        int count = heard.number();
        List<SkyGame.Gloom> now = new ArrayList<>();
        for (int i = 0; i < Math.min(count, 16); i++) {
            int id = heard.number();
            SkyGame.Gloom gloom = friend.glooms.stream().filter(each -> each.id == id).findFirst().orElse(null);
            float x = heard.real();
            float y = heard.real();
            float z = heard.real();
            if (gloom == null) {
                gloom = new SkyGame.Gloom(id);
                gloom.x = x;
                gloom.y = y;
                gloom.z = z;
            }
            gloom.toX = x;
            gloom.toY = y;
            gloom.toZ = z;
            now.add(gloom);
        }
        for (SkyGame.Gloom gloom : friend.glooms) {
            if (!now.contains(gloom)) {
                events.gloomGone(gloom.x, gloom.y, gloom.z);
            }
        }
        friend.glooms.clear();
        friend.glooms.addAll(now);
    }

    private void hearBlock(int from, int x, int y, int z, Block block) {
        int place = place(x, y, z);
        int own = underway.getOrDefault(place, 0);
        if (from == line.self() && own > 0) {
            if (own > 1) {
                underway.put(place, own - 1);
                return;
            }
            underway.remove(place);
        } else if (own > 0) {
            return; // An own change comes after this one.
        }
        Block before = game.world.get(x, y, z);
        if (before == block || before.hardness < 0 && before != Block.AIR || !game.world.set(x, y, z, block)) {
            return;
        }
        if (block == Block.AIR) {
            events.broke(before, x, y, z);
        } else {
            if (before != Block.AIR) {
                events.broke(before, x, y, z);
            }
            events.placed(block, x, y, z);
        }
    }

    /** Ends it. The game of a host goes on alone. */
    public void close() {
        friends.clear();
        if (game != null) {
            game.party = null;
        }
    }
}
