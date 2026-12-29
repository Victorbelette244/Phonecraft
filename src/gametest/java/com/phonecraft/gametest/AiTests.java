package com.phonecraft.gametest;

import com.phonecraft.PhoneCraft;
import com.phonecraft.ai.ChatPartner;
import com.phonecraft.ai.ChatPartner.AppWish;
import com.phonecraft.ai.ChatPartner.Reply;
import com.phonecraft.ai.GameFacts;
import com.phonecraft.data.AiChats;
import com.phonecraft.data.AiChats.Entry;
import com.phonecraft.data.AiChats.Kind;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(PhoneCraft.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AiTests {
    private AiTests() {}

    @GameTest(template = "empty")
    public static void theAiGetsFactsFromTheGame(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        check(helper, GameFacts.about(server, "How do I make a brewing stand?"), "1 Blaze Rod", "3 Cobblestone");
        check(helper, GameFacts.about(server, "how to craft torches"), "Makes 4");
        check(helper, GameFacts.about(server, "how can I get an iron ingot"), "Iron ore");
        check(helper, GameFacts.about(server, "What height are diamonds at??"), "best at -59");
        check(helper, GameFacts.about(server, "où trouver des émeraudes"), "in mountains");
        check(helper, GameFacts.about(server, "how to get diamonds"), "Diamond ore");
        String stand = GameFacts.about(server, "how do I make a brewing stand");
        helper.assertTrue(!stand.contains("Nether wart"), "too many facts: " + stand);
        helper.assertTrue(!GameFacts.about(server, "how to get diamonds").contains("crafted from"), "a useless recipe");
        String golem = GameFacts.about(server, "how do I build an iron golem");
        check(helper, golem, "carved pumpkin");
        helper.assertTrue(!golem.contains("Iron ore"), "facts about the wrong thing: " + golem);
        helper.assertTrue(GameFacts.about(server, "tell me a joke").isEmpty(), "facts about nothing");
        helper.succeed();
    }

    private static void check(GameTestHelper helper, String facts, String... parts) {
        for (String part : parts) {
            helper.assertTrue(facts.contains(part), "no \"" + part + "\" in: " + facts);
        }
    }

    @GameTest(template = "empty")
    public static void theAiNoticesWishesForApps(GameTestHelper helper) {
        for (String wish : List.of("make me a snake game", "Can you create an app that counts my diamonds?", "fais-moi un jeu de pong",
                "I want a timer app", "peux-tu créer une appli météo ?")) {
            helper.assertTrue(ChatPartner.wantsApp(wish), "not noticed: " + wish);
        }
        for (String talk : List.of("how do I make a game?", "what is a good app", "make me laugh", "I like this game", "comment faire un jeu ?")) {
            helper.assertTrue(!ChatPartner.wantsApp(talk), "wrongly noticed: " + talk);
        }
        helper.assertTrue(ChatPartner.wantsChange("Dice", "make the background blue") && ChatPartner.wantsChange("Dice", "it's too slow"), "change not noticed");
        helper.assertTrue(!ChatPartner.wantsChange("", "make the background blue") && !ChatPartner.wantsChange("Dice", "thanks!")
                && !ChatPartner.wantsChange("Dice", "how do I add friends"), "wrongly a change");
        List<String> apps = List.of("Snake", "Egg: Catch");
        helper.assertTrue(ChatPartner.understand("NEW APP: a timer\nwith a bell", apps).equals(new Reply("", new AppWish("", "a timer\nwith a bell"))), "new app");
        helper.assertTrue(ChatPartner.understand("**CHANGE APP snake: faster**", apps).equals(new Reply("", new AppWish("Snake", "faster"))), "change");
        helper.assertTrue(ChatPartner.understand("CHANGE APP Pong: faster", apps).wish().app().isEmpty(), "an app that is not there");
        helper.assertTrue(ChatPartner.understand("<think>NEW APP: no</think>\n\nHello **you**", apps).equals(new Reply("Hello you", null)), "plain answer");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void conversationsAreKeptPerDevice(GameTestHelper helper) {
        AiChats chats = new AiChats();
        Entry hello = new Entry(Kind.MESSAGE, "hello é\nyou", "");
        Entry app = new Entry(Kind.APP, "", "Snake");
        chats.add("1", hello);
        chats.add("1", app);
        chats.add("2", app);
        AiChats loaded = AiChats.load(chats.save(new CompoundTag(), helper.getLevel().registryAccess()), helper.getLevel().registryAccess());
        helper.assertTrue(loaded.chat("1").equals(List.of(hello, app)) && loaded.chat("2").equals(List.of(app)), "wrong chat: " + loaded.chat("1"));
        loaded.clear("2");
        helper.assertTrue(loaded.chat("2").isEmpty() && loaded.chat("1").size() == 2, "wrong chat cleared");
        for (int i = 0; i < AiChats.MAX_ENTRIES; i++) {
            loaded.add("1", app);
        }
        helper.assertTrue(loaded.chat("1").size() == AiChats.MAX_ENTRIES && !loaded.chat("1").contains(hello), "no limit");
        helper.succeed();
    }
}
