package com.phonecraft;

import com.phonecraft.client.PhoneClient;
import com.phonecraft.data.PhoneDirectory;
import com.phonecraft.data.PhoneSettings;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Unit;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/** A phone. Its number and settings are stored on the item, so they go wherever that phone goes. */
public class PhoneItem extends Item {
    public PhoneItem(Properties properties) {
        super(properties);
    }

    /** Empty for a new phone that has not been in a player's inventory yet, and for anything that is not a phone. */
    public static Optional<String> number(ItemStack stack) {
        return Optional.ofNullable(stack.get(PhoneCraft.NUMBER.get()));
    }

    /** Whether this is a phone or a tablet, new or not. */
    public static boolean is(ItemStack stack) {
        return stack.getItem() instanceof PhoneItem;
    }

    public static PhoneSettings settings(ItemStack stack) {
        return stack.getOrDefault(PhoneCraft.SETTINGS.get(), PhoneSettings.DEFAULT);
    }

    /** Whether its flashlight is on. It only shines while someone holds the phone. */
    public static boolean isLit(ItemStack stack) {
        return is(stack) && stack.has(PhoneCraft.FLASHLIGHT.get());
    }

    public static void setLit(ItemStack stack, boolean lit) {
        stack.set(PhoneCraft.FLASHLIGHT.get(), lit ? Unit.INSTANCE : null);
    }

    public static String format(String number) {
        return number.length() == 7 ? number.substring(0, 3) + "-" + number.substring(3) : number;
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity holder, int slot, boolean selected) {
        if (level instanceof ServerLevel server && number(stack).isEmpty()) {
            stack.set(PhoneCraft.NUMBER.get(), PhoneDirectory.get(server.getServer()).issueNumber());
        }
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (hand == InteractionHand.OFF_HAND) {
            return InteractionResultHolder.pass(player.getItemInHand(hand)); // It shows in the corner and must not get in the way.
        }
        if (level.isClientSide) {
            PhoneClient.openPhone(hand); // only ever reached, and so only ever loaded, on a client
        }
        return InteractionResultHolder.success(player.getItemInHand(hand));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        number(stack).ifPresent(number -> lines.add(Component.literal(format(number)).withStyle(ChatFormatting.GRAY)));
    }

    /** Changing a setting updates the item, which must not make the hand bob as if a new item was picked. */
    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return slotChanged || !newStack.is(this) || !number(oldStack).equals(number(newStack));
    }
}
