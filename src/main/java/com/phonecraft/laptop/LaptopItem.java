package com.phonecraft.laptop;

import com.phonecraft.PhoneItem;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;

/** A laptop to put down. Its number and settings are on the item, as with a phone. */
public final class LaptopItem extends BlockItem {
    public LaptopItem(Block block, Properties properties) {
        super(block, properties);
    }

    /** In creative mode the item would stay in the hand, but there is only one laptop with this number. */
    @Override
    public InteractionResult place(BlockPlaceContext context) {
        boolean used = PhoneItem.number(context.getItemInHand()).isPresent();
        InteractionResult result = super.place(context);
        Player player = context.getPlayer();
        if (used && result.consumesAction() && player != null && player.isCreative()) {
            player.setItemInHand(context.getHand(), ItemStack.EMPTY);
        }
        return result;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        super.appendHoverText(stack, context, lines, flag);
        PhoneItem.number(stack).ifPresent(number -> lines.add(Component.literal(PhoneItem.format(number)).withStyle(ChatFormatting.GRAY)));
        lines.add(Component.translatable("phonecraft.laptop.tooltip").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("phonecraft.laptop.tooltip.pick_up").withStyle(ChatFormatting.GRAY));
    }
}
