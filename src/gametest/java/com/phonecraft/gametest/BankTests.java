package com.phonecraft.gametest;

import com.phonecraft.PhoneCraft;
import com.phonecraft.data.BankLedger;
import com.phonecraft.data.BankLedger.Kind;
import com.phonecraft.data.BankLedger.Result;
import com.phonecraft.data.Diamonds;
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
public final class BankTests {
    private static final UUID ALEX = UUID.randomUUID();
    private static final UUID BEA = UUID.randomUUID();

    private BankTests() {}

    private static BankLedger ledger() {
        BankLedger ledger = new BankLedger();
        ledger.register(ALEX, "Alex");
        ledger.register(BEA, "Bea");
        return ledger;
    }

    @GameTest(template = "empty")
    public static void moneyMovesBetweenAccounts(GameTestHelper helper) {
        BankLedger ledger = ledger();
        ledger.deposit(ALEX, 100);
        helper.assertTrue(ledger.send(ALEX, BEA, 30, "lunch") == Result.DONE, "not sent");
        helper.assertTrue(ledger.withdraw(BEA, 10) == Result.DONE, "not withdrawn");
        BankLedger loaded = BankLedger.load(ledger.save(new CompoundTag(), helper.getLevel().registryAccess()), helper.getLevel().registryAccess());
        helper.assertTrue(loaded.balance(ALEX) == 70 && loaded.balance(BEA) == 20, "wrong balances");
        BankLedger.Entry received = loaded.entries(BEA).get(1);
        helper.assertTrue(received.kind() == Kind.RECEIVED && received.name().equals("Alex") && received.note().equals("lunch"), "wrong history");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void nobodyCanMakeMoney(GameTestHelper helper) {
        BankLedger ledger = ledger();
        ledger.deposit(ALEX, 10);
        for (int amount : new int[] {11, 0, -5, Integer.MIN_VALUE, Integer.MAX_VALUE}) {
            helper.assertTrue(ledger.send(ALEX, BEA, amount, "") != Result.DONE, "sent " + amount);
            helper.assertTrue(ledger.withdraw(ALEX, amount) != Result.DONE, "withdrew " + amount);
        }
        helper.assertTrue(ledger.deposit(ALEX, -5) != Result.DONE && ledger.deposit(ALEX, BankLedger.MAX_BALANCE) != Result.DONE, "wrong deposit");
        helper.assertTrue(ledger.send(ALEX, ALEX, 5, "") == Result.NOBODY && ledger.send(ALEX, UUID.randomUUID(), 5, "") == Result.NOBODY, "sent to nobody");
        ledger.deposit(BEA, BankLedger.MAX_BALANCE);
        helper.assertTrue(ledger.send(ALEX, BEA, 1, "") == Result.TOO_MUCH, "account too full");
        helper.assertTrue(ledger.balance(ALEX) == 10 && ledger.balance(BEA) == BankLedger.MAX_BALANCE, "money appeared or vanished");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aNameBelongsToWhoHasItNow(GameTestHelper helper) {
        BankLedger ledger = ledger();
        UUID other = UUID.randomUUID();
        ledger.register(other, "bea");
        helper.assertTrue(ledger.find("Bea").orElseThrow().equals(other), "found the old owner");
        helper.assertTrue(ledger.others(ALEX).size() == 1, "still lists the old owner");
        ledger.register(BEA, "Bea2");
        helper.assertTrue(ledger.find("bea2").orElseThrow().equals(BEA), "not renamed");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void diamondsLeaveAndEnterTheInventory(GameTestHelper helper) {
        Inventory inventory = helper.makeMockPlayer(GameType.SURVIVAL).getInventory();
        ItemStack renamed = new ItemStack(Items.DIAMOND, 9);
        renamed.set(DataComponents.CUSTOM_NAME, Component.literal("Lucky"));
        inventory.items.set(0, new ItemStack(Items.DIAMOND, 5));
        inventory.items.set(1, new ItemStack(Items.DIAMOND_BLOCK, 2));
        inventory.items.set(2, renamed);
        helper.assertTrue(Diamonds.count(inventory) == 23, "counted " + Diamonds.count(inventory));
        helper.assertTrue(!Diamonds.take(inventory, 24) && !Diamonds.take(inventory, 0), "took too many");
        helper.assertTrue(Diamonds.take(inventory, 7) && Diamonds.count(inventory) == 16, "left " + Diamonds.count(inventory));
        helper.assertTrue(renamed.getCount() == 9, "took a renamed one");
        for (int slot = 3; slot < inventory.items.size(); slot++) {
            inventory.items.set(slot, new ItemStack(Items.DIRT));
        }
        int room = Diamonds.room(inventory);
        helper.assertTrue(room == 57 && Diamonds.give(inventory, 100) == room && Diamonds.room(inventory) == 0, "room for " + room);
        helper.assertTrue(Diamonds.count(inventory) == 16 + room, "gave the wrong number");
        helper.succeed();
    }
}
