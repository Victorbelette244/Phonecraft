package com.phonecraft.camera;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.phonecraft.data.PhoneCase;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;

/**
 * How a camera looks: like a new one, in the colors of its owner, who designs them like a phone case, or with the texture of
 * a block. The block wins, and the colors are kept for later.
 */
public record CameraLook(PhoneCase colors, Optional<BlockState> block) {
    public static final CameraLook NEW = new CameraLook(PhoneCase.NONE, Optional.empty());

    public static final Codec<CameraLook> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            PhoneCase.CODEC.lenientOptionalFieldOf("colors", PhoneCase.NONE).forGetter(CameraLook::colors),
            BlockState.CODEC.lenientOptionalFieldOf("block").forGetter(CameraLook::block)
    ).apply(instance, CameraLook::new));

    public static final StreamCodec<ByteBuf, CameraLook> STREAM_CODEC = StreamCodec.composite(
            PhoneCase.STREAM_CODEC, CameraLook::colors,
            ByteBufCodecs.optional(ByteBufCodecs.idMapper(Block.BLOCK_STATE_REGISTRY)), CameraLook::block,
            CameraLook::new);

    /** Corrects it, because it arrives from other people's clients. */
    public CameraLook {
        block = block.filter(CameraLook::canBe);
    }

    /** Whether this is a block with a texture to take, and not something like water, a chest or a barrier. */
    public static boolean canBe(BlockState state) {
        return state.getRenderShape() == RenderShape.MODEL && !state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
    }

    public CameraLook withColors(PhoneCase value) {
        return new CameraLook(value, Optional.empty());
    }

    public CameraLook withBlock(Optional<BlockState> value) {
        return new CameraLook(colors, value);
    }
}
