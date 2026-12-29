package com.phonecraft.gametest;

import com.phonecraft.PhoneCraft;
import com.phonecraft.ai.AppTrial;
import com.phonecraft.data.AppFiles;
import com.phonecraft.data.AppInfo;
import com.phonecraft.data.AppStore;
import com.phonecraft.data.Listing;
import com.phonecraft.data.PhoneStorage;
import com.phonecraft.lua.AppExport;
import com.phonecraft.lua.AppManifest;
import com.phonecraft.network.StoreService;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.Util;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(PhoneCraft.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AppTests {
    private static String resource(String name) {
        try (InputStream in = PhoneCraft.class.getResourceAsStream("/assets/phonecraft/lua/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static AppInfo app(String name, String hash) {
        return new AppInfo(name, "Alex", hash, Optional.empty());
    }

    @GameTest(template = "empty")
    public static void exampleAppsRun(GameTestHelper helper) {
        for (String name : List.of("snake.lua", "calculator.lua", "waypoints.lua", "maps.lua", "minesweeper.lua",
                "treasure.lua", "redstone.lua", "stare.lua", "digger.lua", "slime.lua", "beats.lua", "bank.lua", "cameras.lua", "market.lua",
                "versus.lua")) {
            String source = resource(name);
            helper.assertTrue(AppTrial.tryOut(source).isEmpty(), name + ": " + AppTrial.tryOut(source));
            AppManifest manifest = AppManifest.parse(source, "none");
            helper.assertTrue(!manifest.name().equals("none") && !manifest.icon().isEmpty(), name + " has no name or icon");
        }
        helper.succeed();
    }

    /** Plays the games from the inside: code at the end of a file can reach its local variables. */
    @GameTest(template = "empty")
    public static void gamesCanBeWonAndLost(GameTestHelper helper) {
        play(helper, "minesweeper.lua", """
                tap(LEFT + 1, TOP + 1)
                assert(state ~= "lost", "lost on the first click")
                for _, one in ipairs(cells) do if not one.creeper then open(one) end end
                assert(state == "won", "not won")
                start()
                tap(LEFT + 1, TOP + 1)
                for _, one in ipairs(cells) do if one.creeper and state == "playing" then open(one) end end
                assert(state == "lost", "not lost")
                """);
        play(helper, "redstone.lua", """
                for _ = 1, 20 do
                  build()
                  assert(not solved and not power(), "solved from the start")
                  local ends = 0
                  for _, one in ipairs(cells) do for side = 1, 4 do if one[side] then ends = ends + 1 end end end
                  assert(ends == 2 * (#cells - 1), "not a tree: " .. ends)
                  level = level + 1
                end
                """);
        String straight = resource("redstone.lua").replace("math.random(0, 3)", "1");
        String mistake = AppTrial.tryOut(straight + """
                for _, one in ipairs(cells) do
                  for _ = 1, 3 do tap(left + (one.x - 1) * SIZE + 5, top + (one.y - 1) * SIZE + 5) end
                end
                assert(solved, "not solved")
                ticks = 20
                tap(5, 5)
                assert(level == 2 and not solved, "no next level")
                """);
        helper.assertTrue(mistake.isEmpty(), "redstone.lua: " + mistake);
        play(helper, "stare.lua", """
                tap(5, 5)
                for _ = 1, needed do step() end
                assert(pearls == 1 and state == "playing", "no pearl")
                mood = "looking"
                step()
                assert(state == "caught" and best == 1, "not caught")
                """);
        play(helper, "digger.lua", """
                start()
                block(5, 1).kind, block(5, 1).ore = "ore", ORES[4]
                move(0, 1)
                assert(haul == 25 and y == 1, "no ore")
                goHome("")
                assert(coins == 25 and state == "shop", "haul not kept")
                start()
                block(5, 1).kind, block(5, 1).ore = "lava", nil
                assert(heat() == 1, "no heat")
                move(0, 1)
                assert(state == "burned" and coins == 25, "did not burn")
                """);
        play(helper, "slime.lua", """
                tap(70, 160)
                for _ = 1, 500 do update() end
                assert(not playing and joy > 80, "the game did not end")
                food, joy, last = 80, 80, last - 1440
                live()
                assert(food < 40 and age >= 1, "time does not pass")
                """);
        play(helper, "maps.lua", """
                screen.placeAt = function() return 10, 64, -20 end
                tap(60, 50)
                tap(LEFT + 80, PANEL + 15)
                for letter in ("Home"):gmatch(".") do typed(letter) end
                key("enter")
                assert(#pins == 1 and storage.get("pin1") == "10 -20 " .. player.dimension() .. " Home", "pin not saved")
                screen.placeAt = function() return 10, 64, -20, 1 end
                chosen = nil
                tap(60, 50)
                assert(chosen == pins[1], "pin not found")
                tap(LEFT + 80, PANEL + 15)
                assert(#pins == 0 and storage.get("pins") == 0, "pin not deleted")
                """);
        play(helper, "bank.lua", """
                assert(not bank, "an app got the bank for free")
                local sent, added
                local account = {balance = 1234567, history = {{kind = "received", amount = 5, name = "Bea", note = "", minutes = 70}},
                  people = {{name = "Bea", online = true}, {name = "Cleo", online = false}}}
                bank = {open = function() end, account = function() return account end, diamonds = function() return 40 end,
                  deposit = function(count) added = count end, withdraw = function() end, send = function(...) sent = {...} end}
                local inDraw = {item = 1, clear = 1, rect = 1, text = 1, button = 1, sprite = 1}
                for name in pairs(inDraw) do inDraw[name], screen[name] = screen[name], function() end end
                draw()
                start("add")
                for digit in ("41"):gmatch(".") do typed(digit) end
                key("enter")
                assert(not added, "added more than there is")
                key("backspace")
                key("enter")
                assert(added == 4 and page == "home", "not added")
                start("send")
                typed("c")
                key("enter")
                assert(payee == "Cleo", "wrong person")
                typed("7")
                inNote = true
                typed("x")
                key("enter")
                key("enter")
                assert(not sent, "sent without asking")
                key("enter")
                assert(sent[1] == "Cleo" and sent[2] == 7 and sent[3] == "x", "not sent")
                for name, real in pairs(inDraw) do screen[name] = real end
                """);
        helper.succeed();
    }

    private static void play(GameTestHelper helper, String name, String moves) {
        String mistake = AppTrial.tryOut(resource(name) + moves);
        helper.assertTrue(mistake.isEmpty(), name + ": " + mistake);
    }

    @GameTest(template = "empty")
    public static void theStoreHasEveryIncludedApp(GameTestHelper helper) {
        long included = AppStore.get(helper.getLevel().getServer()).listings().stream()
                .filter(listing -> listing.owner().equals(Util.NIL_UUID)).count();
        helper.assertTrue(included == 17, "the store has " + included + " of the included apps");
        helper.assertTrue(AppStore.get(helper.getLevel().getServer()).listings().stream()
                .anyMatch(listing -> listing.name().equals("Cameras") && listing.hash().equals(StoreService.CAMERAS_HASH)),
                "the store has no Cameras app that opens the one of the mod");
        helper.assertTrue(AppStore.get(helper.getLevel().getServer()).listings().stream()
                .anyMatch(listing -> listing.name().equals("Versus") && listing.hash().equals(StoreService.VERSUS_HASH)),
                "the store has no Versus app that opens the one of the mod");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void codeInTheGuideRuns(GameTestHelper helper) {
        Matcher block = Pattern.compile("```lua\\n(.*?)```", Pattern.DOTALL).matcher(resource("guide.md"));
        int apps = 0;
        while (block.find()) {
            String mistake = AppTrial.tryOut(block.group(1));
            helper.assertTrue(mistake.isEmpty(), mistake);
            apps++;
        }
        helper.assertTrue(apps == 2, "the guide has " + apps + " apps");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void examplesForTheBuiltInAiRun(GameTestHelper helper) {
        for (String name : List.of("timer", "dodge", "friends", "fortune", "coins", "guess")) {
            String source = resource("light/" + name + ".lua");
            helper.assertTrue(source.startsWith("-- request: "), name + " has no request");
            helper.assertTrue(AppTrial.tryOut(source).isEmpty(), name + ": " + AppTrial.tryOut(source));
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aTrialFindsMistakes(GameTestHelper helper) {
        helper.assertTrue(AppTrial.tryOut("function draw() screen.clear() end function tap() missing() end").contains("line 1"), "tap was not tried");
        helper.assertTrue(AppTrial.tryOut("local function draw() screen.clear() end").contains("global"), "a local draw was not found");
        helper.assertTrue(AppTrial.tryOut("function draw() screen.button(200, 5, 20, 18, 'Go') end").contains("Go"), "a hidden button was not found");
        helper.assertTrue(!AppTrial.tryOut("function draw( end").isEmpty(), "syntax was not checked");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void appsBelongToOnePhone(GameTestHelper helper) {
        PhoneStorage storage = new PhoneStorage();
        AppInfo snake = app("Snake", "1");
        storage.setAppSave("1", "Snake", Map.of("best", "n1"));
        helper.assertTrue(storage.appSave("1", "Snake").isEmpty(), "stored for an app that is not there");
        storage.installApp("1", snake);
        storage.setAppSave("1", "Snake", Map.of("best", "n5"));
        helper.assertTrue(storage.apps("2").isEmpty(), "another phone got the app");

        CompoundTag tag = storage.save(new CompoundTag(), helper.getLevel().registryAccess());
        PhoneStorage loaded = PhoneStorage.load(tag, helper.getLevel().registryAccess());
        helper.assertTrue(loaded.apps("1").equals(List.of(snake)), "apps were not saved");
        helper.assertTrue(loaded.appSave("1", "Snake").equals(Map.of("best", "n5")), "values were not saved");

        loaded.installApp("1", app("Snake", "2"));
        helper.assertTrue(loaded.apps("1").size() == 1 && !loaded.isAppUsed("1"), "an update must replace the app");
        helper.assertTrue(!loaded.appSave("1", "Snake").isEmpty(), "an update must keep the values");
        loaded.removeApp("1", "Snake");
        loaded.installApp("1", snake);
        helper.assertTrue(loaded.appSave("1", "Snake").isEmpty(), "removing must delete the values");

        for (int i = 1; i < PhoneStorage.MAX_APPS; i++) {
            helper.assertTrue(loaded.installApp("1", app("App" + i, "x")), "app " + i + " did not fit");
        }
        helper.assertFalse(loaded.installApp("1", app("One more", "x")), "too many apps fit");
        helper.assertTrue(loaded.installApp("1", snake), "a full phone must still take updates");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void sourceTravelsPacked(GameTestHelper helper) {
        String source = resource("snake.lua") + "-- é 🐍";
        byte[] packed = AppFiles.pack(source);
        helper.assertTrue(packed.length < AppFiles.MAX_PACKED, "too big");
        helper.assertTrue(AppFiles.unpack(packed).orElseThrow().equals(source), "changed on the way");
        helper.assertTrue(AppFiles.unpack(AppFiles.pack("a".repeat(50_000_000))).isEmpty(), "unpacked a bomb");
        byte[] junk = new byte[500];
        new Random(1).nextBytes(junk);
        helper.assertTrue(AppFiles.unpack(junk).isEmpty(), "unpacked junk");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void exportedAppsComeBackTheSame(GameTestHelper helper) {
        String named = resource("bank.lua");
        helper.assertTrue(AppExport.text(named, "Bank", "PhoneCraft").equals(named), "changed an app that has a name");
        String text = AppExport.text("function draw() end", "Eggs", "Alex");
        AppManifest manifest = AppManifest.parse(text, "Eggs (2)");
        helper.assertTrue(manifest.name().equals("Eggs") && manifest.author().equals("Alex") && text.endsWith("function draw() end"),
                "lost its name or maker");
        helper.assertTrue(AppExport.fileName("Eggs", 1).equals("Eggs.lua") && AppExport.fileName("Eggs", 2).equals("Eggs (2).lua"), "wrong name");
        for (String bad : List.of("../../x", "a/b\\c:d", "CON", "...", "", "?*<>|")) {
            String file = AppExport.fileName(bad, 1);
            helper.assertTrue(file.matches("[^/\\\\:*?\"<>|]+\\.lua") && !file.startsWith(".") && !file.equalsIgnoreCase("con.lua"),
                    "unsafe: " + file);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void includedAppsUpdateOnPhones(GameTestHelper helper) {
        UUID listing = UUID.randomUUID();
        PhoneStorage storage = new PhoneStorage();
        AppInfo old = new AppInfo("Maps", "PhoneCraft", "old", Optional.of(listing));
        AppInfo own = app("Maps", "own");
        storage.installApp("1", old);
        storage.installApp("2", own);
        AppInfo latest = new AppInfo("Maps", "PhoneCraft", "new", Optional.of(listing));
        storage.updateApps(listing, latest);
        helper.assertTrue(storage.apps("1").equals(List.of(latest)), "it was not updated");
        helper.assertTrue(storage.apps("2").equals(List.of(own)), "a player's own app was replaced");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void storeKeepsAppsOfPlayers(GameTestHelper helper) {
        AppStore store = new AppStore();
        UUID alex = UUID.randomUUID();
        Listing eggs = new Listing(UUID.randomUUID(), alex, "Alex", "Eggs", "Catch them", "1");
        helper.assertTrue(store.publish(eggs) == AppStore.Result.PUBLISHED, "not published");
        store.countInstall(eggs.id());
        Listing better = new Listing(eggs.id(), alex, "Alex", "Eggs", "Catch more", "2");
        helper.assertTrue(store.publish(better) == AppStore.Result.UPDATED, "not updated");
        helper.assertTrue(!store.isAppUsed("1") && store.isAppUsed("2"), "the old version is still there");

        AppStore loaded = AppStore.load(store.save(new CompoundTag(), helper.getLevel().registryAccess()), helper.getLevel().registryAccess());
        helper.assertTrue(loaded.listings().equals(List.of(better)) && loaded.installs(eggs.id()) == 1, "the store was not saved");
        helper.assertTrue(loaded.isOfOther("2", UUID.randomUUID()) && !loaded.isOfOther("2", alex), "a copy could be published");
        helper.assertTrue(loaded.find(alex, "Eggs").isPresent() && loaded.find(UUID.randomUUID(), "Eggs").isEmpty(), "wrong owner");
        for (int i = 1; i < AppStore.MAX_PER_PLAYER; i++) {
            loaded.publish(new Listing(UUID.randomUUID(), alex, "Alex", "App" + i, "", "x"));
        }
        helper.assertTrue(loaded.publish(new Listing(UUID.randomUUID(), alex, "Alex", "One more", "", "x")) == AppStore.Result.FULL,
                "a player filled the store");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void onlyOwnersAndOperatorsRemoveApps(GameTestHelper helper) {
        UUID alex = UUID.randomUUID();
        Listing eggs = new Listing(UUID.randomUUID(), alex, "Alex", "Eggs", "", "1");
        Listing included = new Listing(UUID.randomUUID(), Util.NIL_UUID, "PhoneCraft", "Maps", "", "1");
        helper.assertTrue(StoreService.canRemove(alex, false, eggs), "the owner could not remove it");
        helper.assertTrue(StoreService.canRemove(UUID.randomUUID(), true, eggs), "an operator could not remove it");
        helper.assertFalse(StoreService.canRemove(UUID.randomUUID(), false, eggs), "a stranger could remove it");
        helper.assertFalse(StoreService.canRemove(Util.NIL_UUID, true, included), "an included app could be removed");
        helper.succeed();
    }
}
