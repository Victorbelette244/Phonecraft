package com.phonecraft.tv;

import com.phonecraft.PhoneCraft;
import com.phonecraft.client.tv.TvClient;
import com.phonecraft.data.PhoneSettings;
import com.phonecraft.network.TvService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;

/** A block with the interface of a phone on its front. One that is on runs in the game of someone nearby. */
public abstract class PictureBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    protected PictureBlock(Properties properties) {
        super(properties);
    }

    /** How deep the block is, in sixteenths of a block. */
    public abstract int depth();

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    /** Structures that are placed, or that stop moving, can have turned. */
    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    /** The direction to the right, for someone looking at the screen. */
    public static Direction right(BlockState state) {
        return state.getValue(FACING).getCounterClockWise();
    }

    static BlockPos at(BlockPos pos, BlockState state, int columns, int rows) {
        return pos.relative(right(state), columns).above(rows);
    }

    /** Changes every block of the television that a block belongs to. */
    public static void change(Level level, ScreenBlockEntity part, String number, PhoneSettings settings, boolean on) {
        BlockPos origin = part.origin();
        BlockState state = part.getBlockState();
        int columns = part.columns();
        int rows = part.rows();
        for (int row = 0; row < rows; row++) {
            for (int column = 0; column < columns; column++) {
                BlockPos pos = at(origin, state, column, row);
                BlockState old = level.getBlockState(pos);
                if (old.is(state.getBlock()) && level.getBlockEntity(pos) instanceof ScreenBlockEntity screen) {
                    level.setBlock(pos, old.setValue(LIT, on), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
                    screen.identify(number, settings);
                }
            }
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (hit.getDirection() != state.getValue(FACING)) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide && level.getBlockEntity(pos) instanceof ScreenBlockEntity screen) {
            TvClient.turnOn(screen); // only ever reached, and so only ever loaded, on a client
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ScreenBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide || !state.getValue(LIT) ? null : createTickerHelper(type, PhoneCraft.SCREEN_ENTITY.get(),
                (world, pos, blockState, screen) -> TvService.keepRunning((ServerLevel) world, screen));
    }
}
