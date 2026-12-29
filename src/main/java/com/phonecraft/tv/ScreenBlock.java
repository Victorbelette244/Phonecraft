package com.phonecraft.tv;

import com.mojang.serialization.MapCodec;
import com.phonecraft.PhoneItem;
import com.phonecraft.data.PhoneSettings;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A flat screen. Those beside and above each other, facing the same way, join into one television. */
public final class ScreenBlock extends PictureBlock {
    /** Whether the television goes on at each side, so that there is no frame. Left and right are as seen from the front. */
    public static final BooleanProperty LEFT = BooleanProperty.create("left");
    public static final BooleanProperty RIGHT = BooleanProperty.create("right");
    public static final BooleanProperty UP = BooleanProperty.create("up");
    public static final BooleanProperty DOWN = BooleanProperty.create("down");
    private static final int DEPTH = 3;
    private static final int MAX_CONNECTED = 4096;
    private static final MapCodec<ScreenBlock> CODEC = simpleCodec(ScreenBlock::new);
    private static final Map<Direction, VoxelShape> SHAPES = Map.of(
            Direction.NORTH, box(0, 0, 16 - DEPTH, 16, 16, 16), Direction.SOUTH, box(0, 0, 0, 16, 16, DEPTH),
            Direction.WEST, box(16 - DEPTH, 0, 0, 16, 16, 16), Direction.EAST, box(0, 0, 0, DEPTH, 16, 16));

    public ScreenBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(LIT, false)
                .setValue(LEFT, false).setValue(RIGHT, false).setValue(UP, false).setValue(DOWN, false));
    }

    @Override
    protected MapCodec<ScreenBlock> codec() {
        return CODEC;
    }

    @Override
    public int depth() {
        return DEPTH;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT, LEFT, RIGHT, UP, DOWN);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    /** A screen placed against the side of another one faces the same way. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos against = context.getClickedPos().relative(context.getClickedFace().getOpposite());
        BlockState neighbor = context.getLevel().getBlockState(against);
        boolean joins = neighbor.is(this) && neighbor.getValue(FACING).getAxis() != context.getClickedFace().getAxis();
        return defaultBlockState().setValue(FACING, joins ? neighbor.getValue(FACING) : context.getHorizontalDirection().getOpposite());
    }

    // Joining

    /** Waits a tick, because the item gives the new block its number only after placing it. */
    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moved) {
        if (!oldState.is(this)) {
            level.scheduleTick(pos, this, 1);
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        // Many placed at once, such as with a command, all join when the first of them does.
        if (level.getBlockEntity(pos) instanceof ScreenBlockEntity screen && screen.joinedAt != level.getGameTime()) {
            join(level, state, List.of(pos));
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        super.onRemove(state, level, pos, newState, moved);
        if (!newState.is(this) && level instanceof ServerLevel server) {
            join(server, state, List.of(at(pos, state, 1, 0), at(pos, state, -1, 0), at(pos, state, 0, 1), at(pos, state, 0, -1)));
        }
    }

    /** Divides everything that is connected to some screens, facing as the state does, into televisions again. */
    private void join(ServerLevel level, BlockState state, List<BlockPos> starts) {
        Direction facing = state.getValue(FACING);
        Map<ScreenLayout.Cell, BlockPos> positions = new LinkedHashMap<>();
        Map<ScreenLayout.Cell, String> numbers = new HashMap<>();
        Map<String, ScreenBlockEntity> known = new HashMap<>();
        Deque<BlockPos> open = new ArrayDeque<>(starts);
        BlockPos start = starts.getFirst();
        while (!open.isEmpty() && positions.size() < MAX_CONNECTED) {
            BlockPos pos = open.remove();
            BlockPos offset = pos.subtract(start);
            Direction right = right(state);
            ScreenLayout.Cell cell = new ScreenLayout.Cell(offset.getX() * right.getStepX() + offset.getZ() * right.getStepZ(), offset.getY());
            BlockState found = level.getBlockState(pos);
            if (positions.containsKey(cell) || !found.is(this) || found.getValue(FACING) != facing
                    || !(level.getBlockEntity(pos) instanceof ScreenBlockEntity screen)) {
                continue;
            }
            positions.put(cell, pos);
            numbers.put(cell, screen.number());
            if (!screen.number().isEmpty() && (!known.containsKey(screen.number()) || screen.isOn())) {
                known.put(screen.number(), screen);
            }
            for (int[] step : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                open.add(at(pos, state, step[0], step[1]));
            }
        }
        // Looked up first, because the blocks that know them are about to change.
        Map<String, PhoneSettings> settings = new HashMap<>();
        Map<String, Boolean> lit = new HashMap<>();
        known.forEach((number, screen) -> {
            settings.put(number, screen.settings());
            lit.put(number, screen.isOn());
        });
        for (ScreenLayout.Tv tv : ScreenLayout.divide(numbers)) {
            for (int row = 0; row < tv.rows(); row++) {
                for (int column = 0; column < tv.columns(); column++) {
                    BlockPos pos = positions.get(new ScreenLayout.Cell(tv.column() + column, tv.row() + row));
                    level.setBlock(pos, defaultBlockState().setValue(FACING, facing).setValue(LIT, lit.getOrDefault(tv.number(), false))
                            .setValue(LEFT, column > 0).setValue(RIGHT, column < tv.columns() - 1)
                            .setValue(DOWN, row > 0).setValue(UP, row < tv.rows() - 1), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
                    if (level.getBlockEntity(pos) instanceof ScreenBlockEntity screen) {
                        screen.joinedAt = level.getGameTime();
                        screen.join(column, row, tv, settings.getOrDefault(tv.number(), PhoneSettings.DEFAULT));
                    }
                }
            }
        }
    }

    // Using it

    /** Another screen is placed beside this one, instead of tapping it. */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
            InteractionHand hand, BlockHitResult hit) {
        return stack.is(asItem()) ? ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION
                : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flag) {
        PhoneItem.number(stack).ifPresent(number ->
                lines.add(Component.literal(PhoneItem.format(number)).withStyle(ChatFormatting.GRAY)));
    }
}
