package com.phonecraft.camera;

import com.mojang.serialization.MapCodec;
import com.phonecraft.PhoneCraft;
import com.phonecraft.network.Packets;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** A camera on a wall, a ceiling or the ground, which its owner watches and turns with the Cameras app. */
public final class CameraBlock extends BaseEntityBlock {
    /** The side of the block it hangs on that it sticks out of. */
    public static final DirectionProperty FACING = BlockStateProperties.FACING;

    private static final MapCodec<CameraBlock> CODEC = simpleCodec(CameraBlock::new);
    private static final VoxelShape SHAPE = Block.box(4, 4, 4, 12, 12, 12);

    public CameraBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<CameraBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getClickedFace());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED; // Its look can change, so all of it is drawn together with the part that turns.
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (placer instanceof ServerPlayer player && level.getBlockEntity(pos) instanceof CameraBlockEntity camera) {
            CameraRegistry registry = CameraRegistry.get(player.server);
            if (!registry.hasRoom(player.getUUID())) {
                player.displayClientMessage(Component.translatable("phonecraft.cameras.too_many", CameraRegistry.MAX_PER_PLAYER), true);
                return;
            }
            camera.install(player);
            CameraRegistry.Camera entry = registry.place(camera, player.getGameProfile());
            player.displayClientMessage(Component.translatable("phonecraft.cameras.placed", entry.name()), true);
        }
    }

    /** Its owner gives it the texture of a block by using that block on it, and takes it off again in the same way. */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
            BlockHitResult hit) {
        if (!(stack.getItem() instanceof BlockItem item) || item.getBlock() == this || !(player instanceof ServerPlayer owner)
                || !(level.getBlockEntity(pos) instanceof CameraBlockEntity camera) || !owner.getUUID().equals(camera.owner())) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        CameraRegistry registry = CameraRegistry.get(owner.server);
        CameraRegistry.Camera entry = registry.find(camera.id());
        BlockState worn = item.getBlock().defaultBlockState();
        if (entry == null) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!CameraLook.canBe(worn)) {
            owner.displayClientMessage(Component.translatable("phonecraft.cameras.no_camouflage", item.getBlock().getName()), true);
            return ItemInteractionResult.CONSUME;
        }
        boolean takeOff = camera.look().block().filter(old -> old.is(item.getBlock())).isPresent();
        registry.setLook(owner.server, entry, look -> look.withBlock(takeOff ? Optional.empty() : Optional.of(worn)));
        owner.displayClientMessage(takeOff ? Component.translatable("phonecraft.cameras.uncovered", entry.name())
                : Component.translatable("phonecraft.cameras.camouflaged", entry.name(), item.getBlock().getName()), true);
        level.playSound(null, pos, worn.getSoundType(level, pos, player).getPlaceSound(), SoundSource.BLOCKS, 0.7F, 1.2F);
        return ItemInteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer && level.getBlockEntity(pos) instanceof CameraBlockEntity camera) {
            CameraRegistry.Camera entry = camera.id() == null ? null : CameraRegistry.get(level.getServer()).find(camera.id());
            player.displayClientMessage(entry == null ? Component.translatable("phonecraft.cameras.no_owner")
                    : entry.owner().equals(player.getUUID()) ? Component.translatable("phonecraft.cameras.own", entry.name())
                    : entry.isFor(player.getUUID()) ? Component.translatable("phonecraft.cameras.yours", entry.name())
                    : Component.translatable("phonecraft.cameras.of", entry.ownerName()), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Sneaking and using a camera copies its ID, whatever is in the hand. Only a block other than a camera is still placed against it. */
    public static void onUse(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        if (!player.isSecondaryUseActive() || event.getHand() != InteractionHand.MAIN_HAND
                || event.getItemStack().getItem() instanceof BlockItem item && !(item.getBlock() instanceof CameraBlock)
                || !(event.getLevel().getBlockEntity(event.getPos()) instanceof CameraBlockEntity camera)) {
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
        if (player instanceof ServerPlayer user) {
            CameraRegistry.Camera entry = camera.id() == null ? null : CameraRegistry.get(user.server).find(camera.id());
            if (entry == null) {
                user.displayClientMessage(Component.translatable("phonecraft.cameras.no_owner"), true);
            } else if (entry.owner().equals(user.getUUID())) {
                PacketDistributor.sendToPlayer(user, new Packets.CameraCode(entry.code()));
            } else {
                user.displayClientMessage(Component.translatable("phonecraft.cameras.not_yours", entry.ownerName()), true);
            }
        }
    }

    /** Structures that start or stop moving take the block away here and put it elsewhere, so the camera is not forgotten at once. */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel server
                && level.getBlockEntity(pos) instanceof CameraBlockEntity camera && camera.id() != null) {
            CameraRegistry.get(server.getServer()).lose(camera.id(), server.dimension(), pos);
        }
        super.onRemove(state, level, pos, newState, moved);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CameraBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, PhoneCraft.CAMERA_ENTITY.get(),
                level.isClientSide ? (world, pos, blockState, camera) -> camera.clientTick() : (world, pos, blockState, camera) -> camera.serverTick());
    }
}
