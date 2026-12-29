package com.phonecraft.camera;

import com.phonecraft.PhoneCraft;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Which camera a block is, and where it looks. Angles are those of the game, among the blocks that the camera is part of. */
public final class CameraBlockEntity extends BlockEntity {
    public static final float MAX_ZOOM = 8;
    private static final float MAX_PITCH = 85;
    /** How far a camera on a wall turns to either side. Others turn all the way round. */
    private static final float MAX_TURN = 100;
    private static final int REPORT_INTERVAL = 20;
    /** How long after someone last watched its light goes out. */
    private static final int WATCHED_TICKS = 30;
    private static final float START_PITCH = 20;

    /** Null for a camera that nobody placed by hand. */
    private UUID id;
    private UUID owner;
    private String ownerName = "";
    private float yaw;
    private float pitch;
    private float zoom = 1;
    private CameraLook look = CameraLook.NEW;
    private boolean watched;
    private long watchedAt;
    private int age;

    // What a client shows, which follows the above smoothly.
    private float shownYaw = Float.NaN;
    private float shownPitch;
    private float lastYaw;
    private float lastPitch;

    public CameraBlockEntity(BlockPos pos, BlockState state) {
        super(PhoneCraft.CAMERA_ENTITY.get(), pos, state);
        Direction facing = state.getValue(CameraBlock.FACING);
        yaw = facing.getAxis().isVertical() ? 0 : facing.toYRot();
        pitch = facing == Direction.UP ? 0 : START_PITCH;
    }

    public UUID id() {
        return id;
    }

    UUID owner() {
        return owner;
    }

    String ownerName() {
        return ownerName;
    }

    public float yaw() {
        return yaw;
    }

    public float pitch() {
        return pitch;
    }

    public float zoom() {
        return zoom;
    }

    public CameraLook look() {
        return look;
    }

    void setLook(CameraLook newLook) {
        look = newLook;
        changed();
    }

    /** The block that it hangs on, if that is loaded. */
    Optional<BlockState> wall() {
        BlockPos pos = worldPosition.relative(getBlockState().getValue(CameraBlock.FACING).getOpposite());
        return level.isLoaded(pos) ? Optional.of(level.getBlockState(pos)) : Optional.empty();
    }

    public boolean isWatched() {
        return watched;
    }

    void install(ServerPlayer player) {
        id = UUID.randomUUID();
        owner = player.getUUID();
        ownerName = player.getGameProfile().getName();
        if (getBlockState().getValue(CameraBlock.FACING).getAxis().isVertical()) {
            yaw = Mth.wrapDegrees(player.getYRot());
        }
        changed();
    }

    /** For a copy of another camera. */
    void renew() {
        id = UUID.randomUUID();
        changed();
    }

    /** Turns it as far as it goes. */
    public void aim(float newYaw, float newPitch, float newZoom) {
        if (!Float.isFinite(newYaw) || !Float.isFinite(newPitch) || !Float.isFinite(newZoom)) {
            return;
        }
        yaw = limitYaw(getBlockState().getValue(CameraBlock.FACING), newYaw);
        pitch = limitPitch(newPitch);
        zoom = limitZoom(newZoom);
        changed();
    }

    public static float limitYaw(Direction facing, float yaw) {
        return facing.getAxis().isVertical() ? Mth.wrapDegrees(yaw)
                : Mth.wrapDegrees(facing.toYRot() + Math.clamp(Mth.wrapDegrees(yaw - facing.toYRot()), -MAX_TURN, MAX_TURN));
    }

    public static float limitPitch(float pitch) {
        return Math.clamp(pitch, -MAX_PITCH, MAX_PITCH);
    }

    public static float limitZoom(float zoom) {
        return Math.clamp(zoom, 1, MAX_ZOOM);
    }

    /** Keeps its light on for a moment. */
    public void watch() {
        watchedAt = level.getGameTime();
        if (!watched) {
            watched = true;
            changed();
        }
    }

    void serverTick() {
        if (watched && level.getGameTime() - watchedAt > WATCHED_TICKS) {
            watched = false;
            changed();
        }
        if (id != null && age++ % REPORT_INTERVAL == 0) {
            CameraRegistry.get(level.getServer()).report(this);
        }
    }

    void clientTick() {
        if (Float.isNaN(shownYaw)) {
            shownYaw = yaw;
            shownPitch = pitch;
        }
        lastYaw = shownYaw;
        lastPitch = shownPitch;
        shownYaw += Mth.wrapDegrees(yaw - shownYaw) * 0.35F;
        shownPitch += (pitch - shownPitch) * 0.35F;
    }

    public float shownYaw(float partialTick) {
        return Float.isNaN(shownYaw) ? yaw : Mth.lerp(partialTick, lastYaw, shownYaw);
    }

    public float shownPitch(float partialTick) {
        return Float.isNaN(shownYaw) ? pitch : Mth.lerp(partialTick, lastPitch, shownPitch);
    }

    private void changed() {
        setChanged();
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (id != null) {
            tag.putUUID("camera", id);
            tag.putUUID("owner", owner);
            tag.putString("owner_name", ownerName);
        }
        tag.putFloat("yaw", yaw);
        tag.putFloat("pitch", pitch);
        tag.putFloat("zoom", zoom);
        saveLook(tag, registries);
    }

    private void saveLook(CompoundTag tag, HolderLookup.Provider registries) {
        if (!look.equals(CameraLook.NEW)) {
            tag.put("look", CameraLook.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), look).getOrThrow());
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.hasUUID("camera") && tag.hasUUID("owner")) {
            id = tag.getUUID("camera");
            owner = tag.getUUID("owner");
            ownerName = tag.getString("owner_name");
        }
        if (tag.contains("yaw")) {
            yaw = tag.getFloat("yaw");
            pitch = limitPitch(tag.getFloat("pitch"));
            zoom = limitZoom(tag.getFloat("zoom"));
        }
        look = CameraLook.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag.getCompound("look")).result().orElse(CameraLook.NEW);
        watched = tag.getBoolean("watched");
    }

    /** Others need not know whose it is. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putFloat("yaw", yaw);
        tag.putFloat("pitch", pitch);
        tag.putFloat("zoom", zoom);
        tag.putBoolean("watched", watched);
        saveLook(tag, registries);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
