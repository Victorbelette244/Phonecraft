package com.phonecraft.client.tv;

import com.phonecraft.PhoneCraft;
import com.phonecraft.client.ModelView;
import com.phonecraft.laptop.LaptopBlock;
import com.phonecraft.tv.TvSize;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

/**
 * An open laptop up close, turned so that its lid faces the player. The keyboard comes towards the player from there, and is
 * cut off by the bottom of the window, to leave more room for the display.
 */
record LaptopModel(float windowShape, int displayWidth, int displayHeight) implements ModelView.Model {
    // Places in the model of the block, in sixteenths of a block, for a laptop that faces north.
    static final float HINGE_Y = 0.8F;
    static final float HINGE_Z = 11;
    /** How far the lid leans back, in degrees. */
    static final float LEAN = 22.5F;
    /** From the hinge, along the lid. */
    static final float DISPLAY_MIDDLE = 3.9F;
    private static final float LID = 7.75F;
    /** Everything to the side of this is the mouse, which does not fit in the window. */
    private static final float MOUSE_END = 1.9F;
    private static final float IN_FRONT = 0.03F;
    private static final float UNIT = (float) TvSize.LAPTOP_SCALE;
    private static final float WIDTH = 13;
    private static final float LEAST_HEIGHT = 9.4F;
    private static final float WHOLE_HEIGHT = 11.8F;

    @Override
    public float width() {
        return WIDTH * UNIT;
    }

    /** A window that is not wide has room for more of the keyboard. */
    @Override
    public float height() {
        return Math.clamp(WIDTH / windowShape, LEAST_HEIGHT, WHOLE_HEIGHT) * UNIT;
    }

    /** Where the hinge is, seen from the middle of what shows. */
    private float hinge() {
        return height() / UNIT / 2 - LID;
    }

    @Override
    public float rise() {
        return (hinge() + DISPLAY_MIDDLE) * UNIT;
    }

    @Override
    public float front() {
        return IN_FRONT * UNIT;
    }

    @Override
    public void addFaces(ModelView.Faces faces) {
        List<BakedQuad> quads = new ArrayList<>(ScreenModel.quads(PhoneCraft.LAPTOP.get().defaultBlockState()
                .setValue(LaptopBlock.FACING, Direction.NORTH).setValue(LaptopBlock.LIT, true)));
        quads.removeIf(LaptopModel::isMouse);
        Quaternionf turn = new Quaternionf().rotateX(LEAN * Mth.DEG_TO_RAD).rotateY(Mth.PI);
        faces.add(quads, new Matrix4f().scale(UNIT).translate(0, hinge(), 0).rotate(turn).translate(-8, -HINGE_Y, -HINGE_Z), turn, y -> y);
    }

    private static boolean isMouse(BakedQuad quad) {
        int[] data = quad.getVertices();
        for (int i = 0; i < data.length; i += IQuadTransformer.STRIDE) {
            if (Float.intBitsToFloat(data[i + IQuadTransformer.POSITION]) * 16 > MOUSE_END) {
                return false;
            }
        }
        return true;
    }
}
