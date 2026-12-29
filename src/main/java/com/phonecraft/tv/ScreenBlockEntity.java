package com.phonecraft.tv;

import com.phonecraft.PhoneCraft;
import com.phonecraft.data.PhoneSettings;
import com.phonecraft.laptop.LaptopBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * One block of a television, or a tablet on a wall or a laptop, which work like a television of one block. Each knows its place in it, and has a copy of the number and settings, so that these
 * survive when the television is taken apart.
 */
public final class ScreenBlockEntity extends BlockEntity {
    /** The game time at which its place was last worked out. */
    long joinedAt = -1;
    private int column;
    private int row;
    private int columns = 1;
    private int rows = 1;
    private String number = "";
    private PhoneSettings settings = PhoneSettings.DEFAULT;

    public ScreenBlockEntity(BlockPos pos, BlockState state) {
        super(PhoneCraft.SCREEN_ENTITY.get(), pos, state);
    }

    public int columns() {
        return columns;
    }

    public int rows() {
        return rows;
    }

    /** Empty until the television is first switched on. */
    public String number() {
        return number;
    }

    public PhoneSettings settings() {
        return settings;
    }

    public boolean isOn() {
        return getBlockState().getValue(ScreenBlock.LIT);
    }

    /** Whether this is the bottom left block, which speaks for the whole television. */
    public boolean isOrigin() {
        return column == 0 && row == 0;
    }

    /** The position of the bottom left block, for someone looking at the screen. */
    public BlockPos origin() {
        return ScreenBlock.at(worldPosition, getBlockState(), -column, -row);
    }

    /** Where the whole television is. */
    public AABB box() {
        Direction right = ScreenBlock.right(getBlockState());
        return new AABB(origin()).expandTowards(right.getStepX() * (columns - 1), rows - 1, right.getStepZ() * (columns - 1));
    }

    /** Where the middle of the television is in the world, also when it is on a structure that moves. */
    public Vec3 middle() {
        return MovingStructures.toWorld(level, box().getCenter());
    }

    private boolean isTablet() {
        return getBlockState().getBlock() instanceof TabletBlock;
    }

    public boolean isLaptop() {
        return getBlockState().getBlock() instanceof LaptopBlock;
    }

    /** Whether it can show the interface of a phone as well as a desktop with windows. */
    public boolean canSwitch() {
        return !isTablet() && !isLaptop();
    }

    /** Whether it shows a desktop with windows. */
    public boolean hasDesktop() {
        return isLaptop() || canSwitch() && settings.desktop();
    }

    /** How many units its interface gets. */
    public TvSize size() {
        if (isLaptop()) {
            return TvSize.LAPTOP;
        }
        if (hasDesktop()) {
            return TvSize.desktop(columns, rows);
        }
        return !isTablet() ? TvSize.of(columns, rows) : getBlockState().getValue(TabletBlock.UPRIGHT) ? TvSize.UPRIGHT_TABLET : TvSize.TABLET;
    }

    /** How many of those there are in a sixteenth of a block. */
    public double scale() {
        return isLaptop() ? TvSize.LAPTOP_SCALE : isTablet() ? TvSize.TABLET_SCALE 
                : hasDesktop() ? TvSize.desktopScale(columns, rows) : TvSize.scale(columns, rows);
    }

    /** How far the glass is from the back of the block, in sixteenths of a block. */
    public int depth() {
        return ((PictureBlock) getBlockState().getBlock()).depth();
    }

    /** From how many blocks away it can be used. A larger one is looked at from further away. */
    public double reach() {
        return isTablet() || isLaptop() ? 8 : 16 + Math.max(columns, rows);
    }

    /** To multiply the volume of its sounds with. Above 1, a sound does not get louder but carries further. */
    public float loudness() {
        return (float) Math.max(1, reach() / 24);
    }

    /** How far away, in blocks, it is still shown. */
    public double range() {
        return 48 + 2 * Math.max(columns, rows);
    }

    public double distance(Player player) {
        return Math.sqrt(box().distanceToSqr(MovingStructures.toBlocks(player.level(), worldPosition, player.getEyePosition())));
    }

    void join(int newColumn, int newRow, ScreenLayout.Tv tv, PhoneSettings newSettings) {
        if (column == newColumn && row == newRow && columns == tv.columns() && rows == tv.rows()
                && number.equals(tv.number()) && settings.equals(newSettings)) {
            return;
        }
        column = newColumn;
        row = newRow;
        columns = tv.columns();
        rows = tv.rows();
        identify(tv.number(), newSettings);
    }

    public void identify(String newNumber, PhoneSettings newSettings) {
        number = newNumber;
        settings = newSettings;
        setChanged();
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /** Shows a changed setting before the server confirms it. */
    public void showSettings(PhoneSettings newSettings) {
        settings = newSettings;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("column", column);
        tag.putInt("row", row);
        tag.putInt("columns", columns);
        tag.putInt("rows", rows);
        tag.putString("number", number);
        PhoneSettings.CODEC.encodeStart(NbtOps.INSTANCE, settings).ifSuccess(saved -> tag.put("settings", saved));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        columns = Math.clamp(tag.getInt("columns"), 1, ScreenLayout.MAX_COLUMNS);
        rows = Math.clamp(tag.getInt("rows"), 1, ScreenLayout.MAX_ROWS);
        column = Math.clamp(tag.getInt("column"), 0, columns - 1);
        row = Math.clamp(tag.getInt("row"), 0, rows - 1);
        number = tag.getString("number");
        settings = PhoneSettings.CODEC.parse(NbtOps.INSTANCE, tag.getCompound("settings")).result().orElse(PhoneSettings.DEFAULT);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /** The last block of a television keeps its apps and texts when it is picked up. */
    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (columns * rows == 1 && !number.isEmpty()) {
            components.set(PhoneCraft.NUMBER.get(), number);
            components.set(PhoneCraft.SETTINGS.get(), settings);
        }
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput components) {
        super.applyImplicitComponents(components);
        number = components.getOrDefault(PhoneCraft.NUMBER.get(), "");
        settings = components.getOrDefault(PhoneCraft.SETTINGS.get(), PhoneSettings.DEFAULT);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void removeComponentsFromTag(CompoundTag tag) {
        tag.remove("number");
        tag.remove("settings");
    }
}
