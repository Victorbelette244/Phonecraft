package com.phonecraft.gametest;

import com.phonecraft.PhoneCraft;
import com.phonecraft.data.BankLedger;
import com.phonecraft.data.Goods;
import com.phonecraft.data.Market;
import com.phonecraft.data.Market.Sale;
import com.phonecraft.data.Offer;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(PhoneCraft.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MarketTests {
    private static final UUID ALEX = UUID.randomUUID();
    private static final UUID BEA = UUID.randomUUID();
    private static final ItemStack LOG = new ItemStack(Items.OAK_LOG);

    private MarketTests() {}

    private static BankLedger ledger() {
        BankLedger ledger = new BankLedger();
        ledger.register(ALEX, "Alex");
        ledger.register(BEA, "Bea");
        ledger.deposit(BEA, 10);
        return ledger;
    }

    /** An inventory with 100 logs and a renamed one. */
    private static Inventory logs(GameTestHelper helper) {
        Inventory inventory = helper.makeMockPlayer(GameType.SURVIVAL).getInventory();
        inventory.items.set(3, new ItemStack(Items.OAK_LOG, 64));
        inventory.items.set(9, new ItemStack(Items.OAK_LOG, 36));
        ItemStack renamed = new ItemStack(Items.OAK_LOG);
        renamed.set(DataComponents.CUSTOM_NAME, Component.literal("Twig"));
        inventory.items.set(4, renamed);
        return inventory;
    }

    @GameTest(template = "empty")
    public static void itemsAreSoldForDiamonds(GameTestHelper helper) {
        Market market = new Market();
        BankLedger ledger = ledger();
        Inventory inventory = logs(helper);
        helper.assertTrue(market.sell(ALEX, "Alex", inventory, inventory.items.get(3), 32, 4, 2), "not offered");
        helper.assertTrue(Goods.count(inventory, LOG) == 36, "left " + Goods.count(inventory, LOG));
        helper.assertTrue(market.sell(ALEX, "Alex", inventory, LOG, 32, 4, 1) && market.offers().size() == 1, "not added to the same offer");
        helper.assertTrue(market.buy(BEA, market.offers().getFirst(), 2, 64, ledger) == Sale.DONE, "not bought");
        helper.assertTrue(ledger.balance(ALEX) == 8 && ledger.balance(BEA) == 2, "wrong balances");
        helper.assertTrue(ledger.entries(ALEX).getFirst().note().equals("64x Oak Log"), "note " + ledger.entries(ALEX).getFirst().note());

        var registries = helper.getLevel().registryAccess();
        Market loaded = Market.load(market.save(new CompoundTag(), registries), registries);
        Offer left = loaded.offers().getFirst();
        helper.assertTrue(left.sales() == 1 && left.each() == 32 && left.price() == 4 && ItemStack.isSameItemSameComponents(left.item(), LOG), "loaded " + left);
        helper.assertTrue(loaded.takeBack(ALEX, left, 100) == 32 && loaded.offers().isEmpty(), "not taken back");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void nothingAppearsOrVanishesInTheMarket(GameTestHelper helper) {
        Market market = new Market();
        BankLedger ledger = ledger();
        Inventory inventory = logs(helper);
        int[][] wrong = {{101, 1, 1}, {0, 1, 1}, {-1, 1, -1}, {1, 0, 1}, {1, -5, 1}, {1, 1, 0}, {65536, 1, 65536}, {Integer.MAX_VALUE, 1, Integer.MAX_VALUE}};
        for (int[] numbers : wrong) {
            helper.assertTrue(!market.sell(ALEX, "Alex", inventory, LOG, numbers[0], numbers[1], numbers[2]), "offered " + numbers[0]);
        }
        helper.assertTrue(!market.sell(ALEX, "Alex", inventory, ItemStack.EMPTY, 1, 1, 1), "offered nothing");
        helper.assertTrue(Goods.count(inventory, LOG) == 100 && market.offers().isEmpty(), "an offer that failed took something");

        market.sell(ALEX, "Alex", inventory, LOG, 10, 6, 10);
        Offer offer = market.offers().getFirst();
        helper.assertTrue(market.buy(ALEX, offer, 1, 100, ledger) == Sale.GONE, "bought from oneself");
        helper.assertTrue(market.buy(BEA, offer, 2, 100, ledger) == Sale.TOO_LITTLE, "bought without money");
        helper.assertTrue(market.buy(BEA, offer, 1, 9, ledger) == Sale.NO_ROOM, "bought without room");
        for (int sales : new int[] {0, -1, 11, Integer.MIN_VALUE, Integer.MAX_VALUE}) {
            helper.assertTrue(market.buy(BEA, offer, sales, 100, ledger) == Sale.GONE, "bought " + sales);
        }
        helper.assertTrue(market.takeBack(BEA, offer, 100) == 0, "took what someone else sells");
        helper.assertTrue(ledger.balance(BEA) == 10 && market.offers().getFirst().sales() == 10, "a purchase that failed changed something");
        helper.assertTrue(market.buy(BEA, offer, 1, 100, ledger) == Sale.DONE, "not bought");
        helper.assertTrue(market.buy(BEA, offer, 1, 100, ledger) == Sale.GONE, "bought from an offer as it was before");
        helper.assertTrue(market.takeBack(ALEX, market.offers().getFirst(), 25) == 20 && market.offers().getFirst().sales() == 7, "took back the wrong number");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aPlayerHasALimitedNumberOfOffers(GameTestHelper helper) {
        Market market = new Market();
        Inventory inventory = logs(helper);
        for (int price = 1; price <= Market.MAX_PER_PLAYER; price++) {
            helper.assertTrue(market.sell(ALEX, "Alex", inventory, LOG, 1, price, 1), "offer " + price);
        }
        helper.assertTrue(!market.sell(ALEX, "Alex", inventory, LOG, 1, 99, 1), "one too many");
        helper.assertTrue(market.sell(ALEX, "Alex", inventory, LOG, 1, 5, 1), "no more of the same");
        helper.assertTrue(market.sell(BEA, "Bea", inventory, LOG, 1, 1, 1), "nothing from someone else");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void itemsKeepWhatMakesThemSpecial(GameTestHelper helper) {
        Market market = new Market();
        Inventory inventory = logs(helper);
        ItemStack twig = inventory.items.get(4).copy();
        market.sell(ALEX, "Alex", inventory, inventory.items.get(4), 1, 1, 1);
        helper.assertTrue(Goods.count(inventory, twig) == 0 && Goods.count(inventory, LOG) == 100, "took the wrong item");
        helper.assertTrue(Goods.give(inventory, market.offers().getFirst().item(), 1) == 1 && Goods.count(inventory, twig) == 1, "lost its name");
        helper.succeed();
    }
}
