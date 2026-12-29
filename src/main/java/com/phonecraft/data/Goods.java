package com.phonecraft.data;

import java.util.List;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** Counts, takes and gives any number of one kind of item in a player's inventory. Armor and the offhand are left alone. */
public final class Goods {
    private Goods() {}

    public static int count(Inventory inventory, ItemStack kind) {
        return inventory.items.stream().filter(stack -> isSame(stack, kind)).mapToInt(ItemStack::getCount).sum();
    }

    private static boolean isSame(ItemStack stack, ItemStack kind) {
        return !stack.isEmpty() && ItemStack.isSameItemSameComponents(stack, kind);
    }

    /** Returns false and takes nothing if there are too few. */
    public static boolean take(Inventory inventory, ItemStack kind, int amount) {
        if (amount < 0 || amount > count(inventory, kind)) {
            return false;
        }
        int left = amount;
        for (ItemStack stack : inventory.items) {
            if (isSame(stack, kind)) {
                int taken = Math.min(left, stack.getCount());
                stack.shrink(taken);
                left -= taken;
            }
        }
        inventory.setChanged();
        return true;
    }

    /** How many more fit. */
    public static int room(Inventory inventory, ItemStack kind) {
        return inventory.items.stream().mapToInt(stack -> room(stack, kind)).sum();
    }

    private static int room(ItemStack stack, ItemStack kind) {
        int most = kind.getMaxStackSize();
        return stack.isEmpty() ? most : isSame(stack, kind) ? Math.max(0, most - stack.getCount()) : 0;
    }

    /** Puts in as many as fit, first where there are some, and returns how many that were. */
    public static int give(Inventory inventory, ItemStack kind, int amount) {
        int left = amount;
        for (boolean empty : List.of(false, true)) {
            for (int slot = 0; slot < inventory.items.size() && left > 0; slot++) {
                ItemStack stack = inventory.items.get(slot);
                int added = Math.min(left, room(stack, kind));
                if (stack.isEmpty() == empty && added > 0) {
                    inventory.items.set(slot, kind.copyWithCount(stack.getCount() + added));
                    left -= added;
                }
            }
        }
        inventory.setChanged();
        return amount - left;
    }
}
