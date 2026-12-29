package com.phonecraft.lua;

import com.phonecraft.libs.luaj.LuaError;
import com.phonecraft.libs.luaj.LuaTable;
import com.phonecraft.libs.luaj.LuaValue;
import com.phonecraft.libs.luaj.Varargs;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * A running app. Its functions are called by the phone, always on the game's main thread, and each call has little time.
 * Drawing is recorded once per tick and shown until the next one, so an app never runs in the middle of a frame.
 */
public final class LuaApp {
    public static final int MAX_SAVED_KEYS = 100;
    public static final int MAX_SAVED_LENGTH = 8000;

    private static final long START_NANOS = 1_000_000_000L;
    private static final long CALL_NANOS = 200_000_000L;
    /** A tick lasts 50 ms, and an app that keeps using most of it makes the whole game slow. */
    private static final long SLOW_TICK_NANOS = 25_000_000L;
    private static final int MAX_SLOW_TICKS = 40;
    private static final int MAX_COMMANDS = 5000;
    private static final int MAX_NOTES_PER_TICK = 4;
    private static final int MAX_MARKS = 100;

    /** The player's money. History is newest first, and minutes is how long ago that was. */
    public record Account(int balance, List<Payment> history, List<Payee> people) {}

    /** The kind is deposited, withdrawn, sent or received. */
    public record Payment(String kind, int amount, String name, String note, int minutes) {}

    public record Payee(String name, boolean online) {}

    /** What the Bank app can do. No other app may have this. */
    public interface Bank {
        /** Asks for the newest state of the account. */
        void open();

        /** Null while it loads. The same object as last time if nothing changed. */
        Account account();

        /** How many the player carries. */
        int diamonds();

        void deposit(int amount);

        void withdraw(int amount);

        void send(String name, int amount, String note);
    }

    /** What an app can learn and do outside of its own screen. */
    public interface Host {
        int textWidth(String text);

        String number();

        long dayTime();

        String playerName();

        /** The player's x, y and z. */
        double[] position();

        String dimension();

        float health();

        /** Where the player looks, in degrees clockwise from north. */
        float direction();

        int mouseX();

        int mouseY();

        void notice(String text);

        void note(String instrument, int note);

        /**
         * The place shown at a point of the last world the app drew: x, height, z and the mark at that point, which is 0
         * if there is none. Null if nothing is shown there.
         */
        default int[] placeAt(int x, int y) {
            return null;
        }

        /** Starts to look for a way from the player to a place, and shows it in the world. */
        default void startRoute(int x, int z) {}

        default void stopRoute() {}

        /** Null when there is none. */
        default Route route() {
            return null;
        }

        /** Whether the way shows in the world. */
        default boolean hasRouteArrows() {
            return true;
        }

        default void showRouteArrows(boolean shown) {}

        /** Null for an app that must not use the player's money. */
        default Bank bank() {
            return null;
        }
    }

    /** The state is searching, found, walled, unexplored or far. The last three lead to the closest place there is. */
    public record Route(int x, int z, String state, int blocks) {}

    private final LuaSandbox sandbox = new LuaSandbox();
    private final Host host;
    private final Map<String, String> saved;
    private int width;
    private int height;
    private List<DrawCommand> recording = new ArrayList<>();
    private List<DrawCommand> picture = List.of();
    private boolean drawing;
    private boolean savedChanged;
    private int notes;
    private int slowTicks;
    private final LuaTable screen = new LuaTable();
    private Account accountShown;
    private LuaValue accountTable = LuaValue.NIL;

    /** Saved values start with n, b or s for number, boolean or string. */
    public LuaApp(String source, int width, int height, Map<String, String> saved, Host host) throws LuaAppException {
        this.host = host;
        this.saved = new HashMap<>(saved);
        this.width = width;
        this.height = height;
        addFunctions();
        LuaValue main = sandbox.compile(source);
        sandbox.call(main, START_NANOS);
        draw();
    }

    /** Checks that source text is valid Lua, without running it. */
    public static void checkSyntax(String source) throws LuaAppException {
        new LuaSandbox().compile(source);
    }

    // Calls into the app

    public void tick() throws LuaAppException {
        long start = System.nanoTime();
        notes = 0;
        call("update");
        draw();
        slowTicks = System.nanoTime() - start > SLOW_TICK_NANOS ? slowTicks + 1 : 0;
        if (slowTicks >= MAX_SLOW_TICKS) {
            throw new LuaAppException("the app is too slow for the game");
        }
    }

    /** Gives a running app a screen of another size. Returns false if it does not know what to do with that. */
    public boolean resize(int newWidth, int newHeight) throws LuaAppException {
        if (!sandbox.globals.rawget("turned").isfunction()) {
            return false;
        }
        width = newWidth;
        height = newHeight;
        screen.set("width", width);
        screen.set("height", height);
        call("turned");
        draw();
        return true;
    }

    public void tap(int x, int y) throws LuaAppException {
        call("tap", LuaValue.valueOf(x), LuaValue.valueOf(y));
    }

    /** The mouse moved with its button held down. */
    public void drag(double x, double y) throws LuaAppException {
        call("drag", LuaValue.valueOf(x), LuaValue.valueOf(y));
    }

    public void scroll(int amount) throws LuaAppException {
        call("scroll", LuaValue.valueOf(amount));
    }

    public void key(String name) throws LuaAppException {
        call("key", LuaValue.valueOf(name));
    }

    public void typed(String text) throws LuaAppException {
        call("typed", LuaValue.valueOf(text));
    }

    /** Returns true when the app went back one page by itself. */
    public boolean back() throws LuaAppException {
        return call("back").arg1().toboolean();
    }

    private Varargs call(String name, LuaValue... args) throws LuaAppException {
        LuaValue function = sandbox.globals.rawget(name);
        return function.isfunction() ? sandbox.call(function, CALL_NANOS, args) : LuaValue.NONE;
    }

    private void draw() throws LuaAppException {
        recording = new ArrayList<>();
        drawing = true;
        try {
            call("draw");
            picture = recording;
        } finally {
            drawing = false;
        }
    }

    public List<DrawCommand> picture() {
        return picture;
    }

    /** The values to store, if any changed since the last time this was asked. */
    public Map<String, String> takeChanges() {
        if (!savedChanged) {
            return null;
        }
        savedChanged = false;
        return Map.copyOf(saved);
    }

    // Functions for the app

    private void addFunctions() {
        screen.set("width", width);
        screen.set("height", height);
        define(screen, "clear", args -> add(new DrawCommand.Rect(0, 0, width, height, color(args, 1, 0x232838))));
        define(screen, "rect", args -> add(new DrawCommand.Rect(number(args, 1), number(args, 2), number(args, 3), number(args, 4), color(args, 5, 0xFFFFFF))));
        define(screen, "text", args -> add(new DrawCommand.Text(number(args, 1), number(args, 2), text(args.arg(3), 200),
                color(args, 4, 0xFFFFFF), Math.clamp(args.optint(5, 1), 1, 8))));
        define(screen, "textWidth", args -> LuaValue.valueOf(host.textWidth(text(args.arg1(), 200)) * Math.clamp(args.optint(2, 1), 1, 8)));
        define(screen, "button", args -> add(new DrawCommand.Button(number(args, 1), number(args, 2), number(args, 3), number(args, 4), text(args.arg(5), 60))));
        define(screen, "map", this::map);
        define(screen, "world", this::world);
        define(screen, "sprite", this::sprite);
        define(screen, "item", args -> add(new DrawCommand.Item(number(args, 1), number(args, 2), text(args.checkvalue(3), 100),
                Math.clamp(args.optint(4, 1), 1, 8))));
        define(screen, "slime", args -> add(new DrawCommand.Slime(number(args, 1), number(args, 2), Math.clamp(number(args, 3), 1, 200),
                (float) (args.optdouble(4, 0) % 360), (float) Math.clamp(args.optdouble(5, 1), 0.3, 3))));
        define(screen, "placeAt", args -> {
            int[] place = host.placeAt(number(args, 1), number(args, 2));
            return place == null ? LuaValue.NIL : LuaValue.varargsOf(new LuaValue[] {
                    LuaValue.valueOf(place[0]), LuaValue.valueOf(place[1]), LuaValue.valueOf(place[2]),
                    place[3] == 0 ? LuaValue.NIL : LuaValue.valueOf(place[3])});
        });
        define(screen, "mouse", args -> LuaValue.varargsOf(LuaValue.valueOf(host.mouseX()), LuaValue.valueOf(host.mouseY())));
        sandbox.globals.set("screen", screen);

        LuaTable colors = new LuaTable();
        for (int i = 0; i < PixelArt.NAMES.length; i++) {
            colors.set(PixelArt.NAMES[i], PixelArt.COLORS[i]);
        }
        sandbox.globals.set("colors", colors);

        LuaTable phone = new LuaTable();
        define(phone, "number", args -> LuaValue.valueOf(host.number()));
        define(phone, "time", args -> {
            long time = host.dayTime();
            LuaTable table = new LuaTable();
            table.set("hour", (int) ((time / 1000 + 6) % 24));
            table.set("minute", (int) (time % 1000 * 60 / 1000));
            table.set("day", (int) ((time + 6000) / 24000 + 1));
            return table;
        });
        define(phone, "notify", args -> {
            host.notice(text(args.arg1(), 100));
            return LuaValue.NONE;
        });
        sandbox.globals.set("phone", phone);

        LuaTable player = new LuaTable();
        define(player, "name", args -> LuaValue.valueOf(host.playerName()));
        define(player, "position", args -> {
            double[] position = host.position();
            return LuaValue.varargsOf(new LuaValue[] {LuaValue.valueOf(position[0]), LuaValue.valueOf(position[1]), LuaValue.valueOf(position[2])});
        });
        define(player, "dimension", args -> LuaValue.valueOf(host.dimension()));
        define(player, "direction", args -> LuaValue.valueOf(host.direction()));
        define(player, "health", args -> LuaValue.valueOf(host.health()));
        sandbox.globals.set("player", player);

        LuaTable route = new LuaTable();
        define(route, "start", args -> {
            host.startRoute((int) Math.floor(coordinate(args, 1)), (int) Math.floor(coordinate(args, 2)));
            return LuaValue.NONE;
        });
        define(route, "stop", args -> {
            host.stopRoute();
            return LuaValue.NONE;
        });
        define(route, "get", args -> {
            Route current = host.route();
            if (current == null) {
                return LuaValue.NIL;
            }
            LuaTable table = new LuaTable();
            table.set("x", current.x());
            table.set("z", current.z());
            table.set("state", current.state());
            table.set("blocks", current.blocks());
            return table;
        });
        define(route, "arrows", args -> {
            if (!args.isnoneornil(1)) {
                host.showRouteArrows(args.checkboolean(1));
            }
            return LuaValue.valueOf(host.hasRouteArrows());
        });
        sandbox.globals.set("route", route);

        LuaTable sound = new LuaTable();
        define(sound, "play", args -> {
            if (notes++ < MAX_NOTES_PER_TICK) {
                host.note(args.optjstring(2, "harp"), Math.clamp(args.checkint(1), 0, 24));
            }
            return LuaValue.NONE;
        });
        sandbox.globals.set("sound", sound);

        LuaTable storage = new LuaTable();
        define(storage, "get", args -> {
            String value = saved.get(args.checkjstring(1));
            return value == null ? args.arg(2) : decode(value);
        });
        define(storage, "set", args -> {
            save(args.checkjstring(1), args.arg(2));
            return LuaValue.NONE;
        });
        sandbox.globals.set("storage", storage);

        if (host.bank() != null) {
            sandbox.globals.set("bank", bankTable(host.bank()));
        }
    }

    private LuaTable bankTable(Bank bank) {
        LuaTable table = new LuaTable();
        define(table, "open", args -> {
            bank.open();
            return LuaValue.NONE;
        });
        define(table, "account", args -> {
            Account account = bank.account();
            if (account != accountShown) {
                accountShown = account;
                accountTable = account == null ? LuaValue.NIL : accountTable(account);
            }
            return accountTable;
        });
        define(table, "diamonds", args -> LuaValue.valueOf(bank.diamonds()));
        define(table, "deposit", args -> {
            bank.deposit(args.checkint(1));
            return LuaValue.NONE;
        });
        define(table, "withdraw", args -> {
            bank.withdraw(args.checkint(1));
            return LuaValue.NONE;
        });
        define(table, "send", args -> {
            bank.send(args.checkjstring(1), args.checkint(2), args.checkjstring(3));
            return LuaValue.NONE;
        });
        return table;
    }

    private static LuaTable accountTable(Account account) {
        LuaTable history = new LuaTable();
        for (Payment payment : account.history()) {
            LuaTable entry = new LuaTable();
            entry.set("kind", payment.kind());
            entry.set("amount", payment.amount());
            entry.set("name", payment.name());
            entry.set("note", payment.note());
            entry.set("minutes", payment.minutes());
            history.set(history.length() + 1, entry);
        }
        LuaTable people = new LuaTable();
        for (Payee payee : account.people()) {
            LuaTable person = new LuaTable();
            person.set("name", payee.name());
            person.set("online", LuaValue.valueOf(payee.online()));
            people.set(people.length() + 1, person);
        }
        LuaTable table = new LuaTable();
        table.set("balance", account.balance());
        table.set("history", history);
        table.set("people", people);
        return table;
    }

    private static void define(LuaTable table, String name, Function<Varargs, Varargs> body) {
        table.set(name, LuaSandbox.function(body));
    }

    private Varargs add(DrawCommand command) {
        if (!drawing) {
            throw new LuaError("the screen can only be drawn on inside draw()");
        }
        if (recording.size() >= MAX_COMMANDS) {
            throw new LuaError("too many things drawn at once");
        }
        recording.add(command);
        return LuaValue.NONE;
    }

    private Varargs map(Varargs args) {
        if (recording.stream().anyMatch(DrawCommand.Map.class::isInstance)) {
            throw new LuaError("only one map can be on the screen");
        }
        double blocksPerPixel = args.optdouble(7, 1);
        if (!(blocksPerPixel >= 0.1 && blocksPerPixel <= 16)) {
            throw new LuaError("a map needs 0.1 to 16 blocks per pixel");
        }
        return add(new DrawCommand.Map(number(args, 1), number(args, 2), Math.clamp(number(args, 3), 1, width),
                Math.clamp(number(args, 4), 1, height), coordinate(args, 5), coordinate(args, 6), blocksPerPixel));
    }

    private Varargs world(Varargs args) {
        if (recording.stream().anyMatch(DrawCommand.World.class::isInstance)) {
            throw new LuaError("only one world can be on the screen");
        }
        return add(new DrawCommand.World(number(args, 1), number(args, 2), Math.clamp(number(args, 3), 1, width),
                Math.clamp(number(args, 4), 1, height), coordinate(args, 5), coordinate(args, 6),
                Math.clamp(args.optint(7, 4), 1, 6), Math.floorMod(args.optint(8, 0), 4),
                marks(args.opttable(9, new LuaTable()))));
    }

    private static List<DrawCommand.Mark> marks(LuaTable table) {
        List<DrawCommand.Mark> marks = new ArrayList<>();
        for (int i = 1; i <= Math.min(table.length(), MAX_MARKS); i++) {
            LuaTable mark = table.get(i).checktable();
            Varargs place = LuaValue.varargsOf(mark.get("x"), mark.get("z"));
            marks.add(new DrawCommand.Mark((int) Math.floor(coordinate(place, 1)), (int) Math.floor(coordinate(place, 2)),
                    text(mark.get("name").optstring(LuaValue.valueOf("")), 30), 0xFF000000 | mark.get("color").optint(0xE0485A)));
        }
        return List.copyOf(marks);
    }

    private static double coordinate(Varargs args, int index) {
        double value = args.checkdouble(index);
        return Double.isNaN(value) ? 0 : Math.clamp(value, -30_000_000, 30_000_000);
    }

    /** Draws rows of color digits. Pixels of one color that touch become one rectangle. */
    private Varargs sprite(Varargs args) {
        int left = number(args, 1);
        int top = number(args, 2);
        LuaTable rows = args.checktable(3);
        int scale = Math.clamp(args.optint(4, 1), 1, 16);
        int count = Math.min(rows.length(), 256);
        for (int y = 0; y < count; y++) {
            String row = rows.get(y + 1).checkjstring();
            int end;
            for (int x = 0; x < Math.min(row.length(), 256); x = end) {
                end = x + 1;
                while (end < row.length() && row.charAt(end) == row.charAt(x)) {
                    end++;
                }
                int color = PixelArt.color(row.charAt(x));
                if (color != 0) {
                    add(new DrawCommand.Rect(left + x * scale, top + y * scale, (end - x) * scale, scale, color));
                }
            }
        }
        return LuaValue.NONE;
    }

    private static int number(Varargs args, int index) {
        return (int) Math.clamp(Math.floor(args.checkdouble(index)), -10_000, 10_000);
    }

    private static int color(Varargs args, int index, int fallback) {
        return 0xFF000000 | args.optint(index, fallback) & 0xFFFFFF;
    }

    private static String text(LuaValue value, int maxLength) {
        String text = LuaSandbox.toText(value);
        return text.length() <= maxLength ? text : text.substring(0, maxLength);
    }

    private void save(String key, LuaValue value) {
        String encoded = switch (value.type()) {
            case LuaValue.TNIL -> null;
            case LuaValue.TBOOLEAN -> "b" + value.toboolean();
            case LuaValue.TNUMBER -> "n" + value.todouble();
            case LuaValue.TSTRING -> "s" + value.tojstring();
            default -> throw new LuaError("storage can only keep texts, numbers and booleans, not a " + value.typename());
        };
        String before = encoded == null ? saved.remove(key) : saved.put(key, encoded);
        if (!isSaveAllowed(saved)) {
            if (before == null) {
                saved.remove(key);
            } else {
                saved.put(key, before);
            }
            throw new LuaError("the app's storage is full");
        }
        savedChanged |= !Objects.equals(before, encoded);
    }

    /** The limits on what one app may store on a phone. The server checks them too. */
    public static boolean isSaveAllowed(Map<String, String> values) {
        return isSaveAllowed(values, MAX_SAVED_LENGTH);
    }

    public static boolean isSaveAllowed(Map<String, String> values, int maxLength) {
        return values.size() <= MAX_SAVED_KEYS && values.entrySet().stream()
                .mapToInt(entry -> entry.getKey().length() + entry.getValue().length()).sum() <= maxLength;
    }

    private static LuaValue decode(String value) {
        String content = value.substring(1);
        return switch (value.charAt(0)) {
            case 'b' -> LuaValue.valueOf(Boolean.parseBoolean(content));
            case 'n' -> LuaValue.valueOf(Double.parseDouble(content));
            default -> LuaValue.valueOf(content);
        };
    }
}
