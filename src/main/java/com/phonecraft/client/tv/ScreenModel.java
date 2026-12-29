package com.phonecraft.client.tv;

import com.phonecraft.client.ModelView;
import com.phonecraft.tv.ScreenBlock;
import com.phonecraft.tv.ScreenBlockEntity;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

/** A television up close: the models of all its blocks. It starts with the bottom left one. */
record ScreenModel(ScreenBlockEntity screen, int displayWidth, int displayHeight) implements ModelView.Model {
    /** How far the picture is in front of the glass, in sixteenths of a block. */
    private static final float IN_FRONT = 0.1F;

    /** How many units are in a sixteenth of a block. */
    private float unit() {
        return (float) screen.scale();
    }

    @Override
    public float width() {
        return screen.columns() * 16 * unit();
    }

    @Override
    public float height() {
        return screen.rows() * 16 * unit();
    }

    @Override
    public float front() {
        return (screen.depth() / 2F + IN_FRONT) * unit();
    }

    @Override
    public void addFaces(ModelView.Faces faces) {
        BlockState state = screen.getBlockState();
        Direction right = ScreenBlock.right(state);
        Quaternionf turn = new Quaternionf().rotateY(state.getValue(ScreenBlock.FACING).toYRot() * Mth.DEG_TO_RAD);
        for (int row = 0; row < screen.rows(); row++) {
            for (int column = 0; column < screen.columns(); column++) {
                BlockPos pos = screen.getBlockPos().relative(right, column).above(row);
                BlockState part = screen.getLevel().getBlockState(pos);
                if (part.is(state.getBlock())) {
                    // The back of the blocks is against the wall, so their middle is not that of the television.
                    Matrix4f place = new Matrix4f().scale(unit())
                            .translate((column - (screen.columns() - 1) / 2F) * 16, (row - (screen.rows() - 1) / 2F) * 16, 8 - screen.depth() / 2F)
                            .rotate(turn).translate(-8, -8, -8);
                    faces.add(quads(part), place, turn, y -> y);
                }
            }
        }
    }

    static List<BakedQuad> quads(BlockState state) {
        BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
        List<BakedQuad> quads = new ArrayList<>(model.getQuads(state, null, RandomSource.create(), ModelData.EMPTY, null));
        for (Direction side : Direction.values()) {
            quads.addAll(model.getQuads(state, side, RandomSource.create(), ModelData.EMPTY, null));
        }
        return quads;
    }
}
