package com.phonecraft.tv;

import com.mojang.serialization.MapCodec;
import com.phonecraft.PhoneCraft;
import com.phonecraft.PhoneItem;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A tablet that hangs on a wall, the way it was held. It is the same tablet as the item, with its number and apps. */
public final class TabletBlock extends PictureBlock {
    public static final BooleanProperty UPRIGHT = BooleanProperty.create("upright");
    private static final MapCodec<TabletBlock> CODEC = simpleCodec(TabletBlock::new);
    private static final Map<Direction, VoxelShape> LYING = Map.of(
            Direction.NORTH, box(0, 2, 15, 16, 14, 16), Direction.SOUTH, box(0, 2, 0, 16, 14, 1),
            Direction.WEST, box(15, 2, 0, 16, 14, 16), Direction.EAST, box(0, 2, 0, 1, 14, 16));
    private static final Map<Direction, VoxelShape> STANDING = Map.of(
            Direction.NORTH, box(2, 0, 15, 14, 16, 16), Direction.SOUTH, box(2, 0, 0, 14, 16, 1),
            Direction.WEST, box(15, 0, 2, 16, 16, 14), Direction.EAST, box(0, 0, 2, 1, 16, 14));

    public TabletBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(LIT, false).setValue(UPRIGHT, false));
    }

    @Override
    protected MapCodec<TabletBlock> codec() {
        return CODEC;
    }

    @Override
    public int depth() {
        return 1;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT, UPRIGHT);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return (state.getValue(UPRIGHT) ? STANDING : LYING).get(state.getValue(FACING));
    }

    @Override
    public Item asItem() {
        return PhoneCraft.TABLET.get();
    }

    // Hanging on a wall

    /** Null for a place where there is no wall to hang it on. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        if (context.getClickedFace().getAxis().isVertical()) {
            return null;
        }
        BlockState state = defaultBlockState().setValue(FACING, context.getClickedFace())
                .setValue(UPRIGHT, !PhoneItem.settings(context.getItemInHand()).sideways())
                .setValue(LIT, PhoneItem.number(context.getItemInHand()).isPresent());
        return state.canSurvive(context.getLevel(), context.getClickedPos()) ? state : null;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        Direction facing = state.getValue(FACING);
        BlockPos wall = pos.relative(facing.getOpposite());
        return level.getBlockState(wall).isFaceSturdy(level, wall, facing);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        return direction == state.getValue(FACING).getOpposite() && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState() : state;
    }

    /** Breaking it in creative mode gives it back as well, because everything on it would be lost. */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && player.isCreative()) {
            dropResources(state, level, pos, level.getBlockEntity(pos));
        }
        return super.playerWillDestroy(level, pos, state, player);
    }
}
