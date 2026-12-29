package com.phonecraft;

import com.phonecraft.client.tv.TvClient;
import com.phonecraft.tv.ScreenBlockEntity;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;

/** A phone with a bigger screen. Sneaking hangs it on a wall. */
public final class TabletItem extends PhoneItem {
    public TabletItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player != null && !player.isSecondaryUseActive() || context.getClickedFace().getAxis().isVertical()) {
            return InteractionResult.PASS;
        }
        BlockPlaceContext place = new BlockPlaceContext(context);
        BlockState state = place.canPlace() ? PhoneCraft.TABLET_BLOCK.get().getStateForPlacement(place) : null;
        Level level = context.getLevel();
        BlockPos pos = place.getClickedPos();
        if (state == null || !level.setBlock(pos, state, Block.UPDATE_ALL_IMMEDIATE)) {
            return InteractionResult.FAIL;
        }
        ItemStack stack = context.getItemInHand();
        if (level.getBlockEntity(pos) instanceof ScreenBlockEntity tablet) {
            tablet.applyComponentsFromItemStack(stack);
            tablet.setChanged();
        }
        SoundType sound = state.getSoundType(level, pos, player);
        level.playSound(player, pos, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1) / 2, sound.getPitch() * 0.8F);
        level.gameEvent(GameEvent.BLOCK_PLACE, pos, GameEvent.Context.of(player, state));
        if (player == null) {
            stack.shrink(1);
        } else {
            // In creative mode the count is put back afterwards, but there is only one tablet with this number.
            player.setItemInHand(context.getHand(), ItemStack.EMPTY);
        }
        if (level.isClientSide) {
            TvClient.showHint(); // only ever reached, and so only ever loaded, on a client
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        super.appendHoverText(stack, context, lines, flag);
        lines.add(Component.translatable("phonecraft.tablet.tooltip").withStyle(ChatFormatting.GRAY));
    }
}
