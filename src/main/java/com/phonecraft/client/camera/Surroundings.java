package com.phonecraft.client.camera;

import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.client.model.lighting.QuadLighter;

/** A section and the 26 around it, some of which can be missing, as a small world to build a mesh from. Used by one thread at a time. */
final class Surroundings implements BlockAndTintGetter {
    private static final int BLEND = 2;

    private final SectionPos middle;
    private final Section[] sections;
    /** The block where nothing is known. */
    private final BlockState unknown;
    /** A block that is not shown: the camera itself. */
    private final BlockPos hidden;
    private final int bottom;
    private final int height;
    private final boolean evenLight;
    private final Object2IntOpenHashMap<Tint> tints = new Object2IntOpenHashMap<>();

    private record Tint(ColorResolver resolver, int x, int y, int z) {}

    Surroundings(SectionPos middle, Section[] sections, boolean solidOutside, BlockPos hidden, int bottom, int height, DimensionSpecialEffects effects) {
        this.middle = middle;
        this.sections = sections;
        this.hidden = hidden;
        this.bottom = bottom;
        this.height = height;
        unknown = (solidOutside ? Blocks.BEDROCK : Blocks.AIR).defaultBlockState();
        evenLight = effects.constantAmbientLight();
    }

    static int index(int x, int y, int z) {
        return (x + 1) * 9 + (y + 1) * 3 + z + 1;
    }

    private Section section(BlockPos pos) {
        int x = SectionPos.blockToSectionCoord(pos.getX()) - middle.x();
        int y = SectionPos.blockToSectionCoord(pos.getY()) - middle.y();
        int z = SectionPos.blockToSectionCoord(pos.getZ()) - middle.z();
        return Math.abs(x) > 1 || Math.abs(y) > 1 || Math.abs(z) > 1 ? null : sections[index(x, y, z)];
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        Section section = section(pos);
        if (section == null) {
            return pos.getY() >= bottom + height ? Blocks.AIR.defaultBlockState() : unknown;
        }
        return pos.equals(hidden) ? Blocks.AIR.defaultBlockState() : section.block(pos);
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return getBlockState(pos).getFluidState();
    }

    @Override
    public BlockEntity getBlockEntity(BlockPos pos) {
        return null;
    }

    @Override
    public int getBrightness(LightLayer layer, BlockPos pos) {
        Section section = section(pos);
        return section == null ? layer == LightLayer.SKY ? 15 : 0 : section.light(layer, pos);
    }

    @Override
    public int getRawBrightness(BlockPos pos, int darkening) {
        return Math.max(getBrightness(LightLayer.BLOCK, pos), getBrightness(LightLayer.SKY, pos) - darkening);
    }

    /** Mixes the colors of the biomes around a block, so that they have no hard edges. */
    @Override
    public int getBlockTint(BlockPos pos, ColorResolver resolver) {
        return tints.computeIfAbsent(new Tint(resolver, pos.getX(), pos.getY(), pos.getZ()), (Tint tint) -> {
            int red = 0;
            int green = 0;
            int blue = 0;
            int count = 0;
            BlockPos.MutableBlockPos near = new BlockPos.MutableBlockPos();
            for (int x = -BLEND; x <= BLEND; x++) {
                for (int z = -BLEND; z <= BLEND; z++) {
                    Section section = section(near.set(pos.getX() + x, pos.getY(), pos.getZ() + z));
                    if (section != null) {
                        Biome biome = section.blocks.getNoiseBiome((near.getX() & 15) >> 2, (near.getY() & 15) >> 2, (near.getZ() & 15) >> 2).value();
                        int color = resolver.getColor(biome, near.getX(), near.getZ());
                        red += color >> 16 & 0xFF;
                        green += color >> 8 & 0xFF;
                        blue += color & 0xFF;
                        count++;
                    }
                }
            }
            return count == 0 ? 0xFFFFFF : red / count << 16 | green / count << 8 | blue / count;
        });
    }

    @Override
    public float getShade(Direction side, boolean shaded) {
        return getShade(side.getStepX(), side.getStepY(), side.getStepZ(), shaded);
    }

    @Override
    public float getShade(float x, float y, float z, boolean shaded) {
        return shaded ? QuadLighter.calculateShade(x, y, z, evenLight) : evenLight ? 0.9F : 1;
    }

    /** Light is normally asked for through this class. This is only here for mods that insist. */
    @Override
    public LevelLightEngine getLightEngine() {
        return Minecraft.getInstance().level.getLightEngine();
    }

    @Override
    public int getHeight() {
        return height;
    }

    @Override
    public int getMinBuildHeight() {
        return bottom;
    }
}
