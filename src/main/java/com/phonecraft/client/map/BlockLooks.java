package com.phonecraft.client.map;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;

/** The average color of each block's texture, from above and from the side, in the resource pack the player uses. */
final class BlockLooks {
    private static final int NO_TINT = -1;

    private record Look(int color, int tint) {}

    private record Looks(Look top, Look side) {}

    private static final Map<BlockState, Looks> LOOKS = new HashMap<>();

    private BlockLooks() {}

    static int color(ClientLevel level, BlockState state, BlockPos position, boolean top) {
        Looks looks = LOOKS.computeIfAbsent(state, BlockLooks::find);
        Look look = top ? looks.top : looks.side;
        return look.tint == NO_TINT ? look.color
                : multiply(look.color, Minecraft.getInstance().getBlockColors().getColor(state, level, position, look.tint));
    }

    static void clear() {
        LOOKS.clear();
    }

    private static Looks find(BlockState state) {
        BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
        return new Looks(find(model, state, Direction.UP), find(model, state, Direction.SOUTH));
    }

    private static Look find(BakedModel model, BlockState state, Direction side) {
        RandomSource random = RandomSource.create(42);
        List<BakedQuad> quads = model.getQuads(state, side, random, ModelData.EMPTY, null);
        if (quads.isEmpty()) {
            List<BakedQuad> others = model.getQuads(state, null, random, ModelData.EMPTY, null);
            quads = others.stream().filter(quad -> quad.getDirection() == side).toList();
            if (quads.isEmpty()) {
                quads = others;
            }
        }
        if (quads.isEmpty()) {
            return new Look(average(model.getParticleIcon(ModelData.EMPTY)), NO_TINT);
        }
        BakedQuad quad = quads.getFirst();
        return new Look(average(quad.getSprite()), quad.isTinted() ? quad.getTintIndex() : NO_TINT);
    }

    private static int average(TextureAtlasSprite sprite) {
        long red = 0;
        long green = 0;
        long blue = 0;
        int count = 0;
        for (int x = 0; x < sprite.contents().width(); x++) {
            for (int y = 0; y < sprite.contents().height(); y++) {
                int color = sprite.getPixelRGBA(0, x, y);
                if (color >>> 24 > 25) {
                    red += color & 0xFF;
                    green += color >> 8 & 0xFF;
                    blue += color >> 16 & 0xFF;
                    count++;
                }
            }
        }
        return count == 0 ? 0x808080 : (int) (red / count) << 16 | (int) (green / count) << 8 | (int) (blue / count);
    }

    private static int multiply(int color, int tint) {
        int result = 0;
        for (int shift = 0; shift <= 16; shift += 8) {
            result |= (color >> shift & 0xFF) * (tint >> shift & 0xFF) / 255 << shift;
        }
        return result;
    }
}
