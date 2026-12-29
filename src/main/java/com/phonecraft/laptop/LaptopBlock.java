package com.phonecraft.laptop;

import com.mojang.serialization.MapCodec;
import com.phonecraft.client.tv.TvClient;
import com.phonecraft.tv.PictureBlock;
import com.phonecraft.tv.ScreenBlockEntity;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** A laptop with a mouse beside it. It works like a television of one block that is always used up close, and is closed while it is off. */
public final class LaptopBlock extends PictureBlock {
    private static final MapCodec<LaptopBlock> CODEC = simpleCodec(LaptopBlock::new);
    private static final Map<Direction, VoxelShape> OPEN = new EnumMap<>(Direction.class);
    private static final Map<Direction, VoxelShape> CLOSED = new EnumMap<>(Direction.class);

    static {
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            VoxelShape body = turned(facing, 0, 0, 3, 14, 1, 11);
            OPEN.put(facing, Shapes.or(body, turned(facing, 2, 1, 11, 14, 5, 13), turned(facing, 2, 4, 12.5, 14, 8, 14.5)));
            CLOSED.put(facing, Shapes.or(body, turned(facing, 2, 0, 3, 14, 1.3, 11)));
        }
    }

    /** A box that is given for a laptop that faces north. */
    private static VoxelShape turned(Direction facing, double x1, double y1, double z1, double x2, double y2, double z2) {
        return switch (facing) {
            case EAST -> box(16 - z2, y1, x1, 16 - z1, y2, x2);
            case SOUTH -> box(16 - x2, y1, 16 - z2, 16 - x1, y2, 16 - z1);
            case WEST -> box(z1, y1, 16 - x2, z2, y2, 16 - x1);
            default -> box(x1, y1, z1, x2, y2, z2);
        };
    }

    public LaptopBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(LIT, false));
    }

    @Override
    protected MapCodec<LaptopBlock> codec() {
        return CODEC;
    }

    @Override
    public int depth() {
        return 1;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return (state.getValue(LIT) ? OPEN : CLOSED).get(state.getValue(FACING));
    }

    /** The screen looks at whoever puts it down. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    /** Sneaking picks it up with everything on it, whatever is in the hand. */
    public static void onUse(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        if (!player.isSecondaryUseActive() || event.getHand() != InteractionHand.MAIN_HAND || !player.mayBuild()
                || !(event.getLevel().getBlockState(event.getPos()).getBlock() instanceof LaptopBlock)) {
            return;
        }
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        if (player instanceof ServerPlayer serverPlayer) {
            pickUp(serverPlayer, event.getPos());
        }
    }

    private static void pickUp(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.serverLevel();
        BlockState state = level.getBlockState(pos);
        // Where a player may not break blocks, they may not take them either.
        if (CommonHooks.fireBlockBreak(level, player.gameMode.getGameModeForPlayer(), player, pos, state).isCanceled()) {
            return;
        }
        List<ItemStack> items = getDrops(state, level, pos, level.getBlockEntity(pos), player, ItemStack.EMPTY);
        if (!level.removeBlock(pos, false)) {
            return;
        }
        for (ItemStack item : items) {
            if (player.getMainHandItem().isEmpty()) {
                player.setItemInHand(InteractionHand.MAIN_HAND, item);
            } else {
                player.getInventory().placeItemBackInInventory(item);
            }
        }
        level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.4F, 1.4F);
    }

    /** It can be opened from any side. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide && level.getBlockEntity(pos) instanceof ScreenBlockEntity laptop) {
            TvClient.openLaptop(laptop); // only ever reached, and so only ever loaded, on a client
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Breaking it in creative mode gives back one that was used, because everything on it would be lost. */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && player.isCreative() && level.getBlockEntity(pos) instanceof ScreenBlockEntity laptop && !laptop.number().isEmpty()) {
            dropResources(state, level, pos, laptop);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }
}
