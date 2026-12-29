package com.phonecraft.data;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The diamonds in a player's inventory, where a block counts as nine. Renamed ones are left alone. */
public final class Diamonds {
    private static final int PER_BLOCK = 9;

    private Diamonds() {}

    private static ItemStack diamond() {
        return Items.DIAMOND.getDefaultInstance();
    }

    private static ItemStack block() {
        return Items.DIAMOND_BLOCK.getDefaultInstance();
    }

    public static int count(Inventory inventory) {
        return Goods.count(inventory, diamond()) + PER_BLOCK * Goods.count(inventory, block());
    }

    /** Takes diamonds, and then blocks with change for the last one. Returns false and takes nothing if there are too few. */
    public static boolean take(Inventory inventory, int amount) {
        if (amount <= 0 || amount > count(inventory)) {
            return false;
        }
        int loose = Math.min(amount, Goods.count(inventory, diamond()));
        int blocks = Math.ceilDiv(amount - loose, PER_BLOCK);
        Goods.take(inventory, diamond(), loose);
        Goods.take(inventory, block(), blocks);
        int change = loose + blocks * PER_BLOCK - amount;
        int left = change - give(inventory, change);
        if (left > 0) {
            inventory.player.drop(new ItemStack(Items.DIAMOND, left), false);
        }
        return true;
    }

    /** How many more diamonds fit. */
    public static int room(Inventory inventory) {
        return Goods.room(inventory, diamond());
    }

    /** Puts in as many as fit, first where there are some, and returns how many that were. */
    public static int give(Inventory inventory, int amount) {
        return Goods.give(inventory, diamond(), amount);
    }
}
