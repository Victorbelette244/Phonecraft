package com.phonecraft.client;

import com.phonecraft.PhoneCraft;
import com.phonecraft.PhoneItem;
import com.phonecraft.client.CaseModel.Body;
import com.phonecraft.client.CaseModel.Screen;
import com.phonecraft.data.PhoneSettings;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

/** A phone or tablet up close: the model of the item with its case, just as high as the interface needs. */
public final class PhoneModel implements ModelView.Model {
    /** How far the interface is in front of the screen of the model, in sixteenths of a block. */
    private static final float IN_FRONT = 0.05F;

    private final ItemStack stack;
    private final Body body;
    /** Whether it is turned to the left from the way the model shows it. */
    private final boolean turned;
    private final int displayWidth;
    private final int displayHeight;
    /** How many units are in a sixteenth of a block. */
    private final float unit;
    /** By how much the display is too short for the screen of the model, in sixteenths of a block. */
    private final float missing;

    PhoneModel(ItemStack stack, PhoneBody phoneBody, boolean sideways, int displayWidth, int displayHeight) {
        this.stack = stack;
        this.displayWidth = displayWidth;
        this.displayHeight = displayHeight;
        body = phoneBody.model;
        turned = phoneBody.isTurned(sideways);
        Screen screen = body.screen();
        unit = (turned ? displayHeight : displayWidth) / (screen.right() - screen.left());
        missing = screen.top() - screen.bottom() - (turned ? displayWidth : displayHeight) / unit;
    }

    /** A tablet that is not in the hand. */
    public static PhoneModel tablet(PhoneSettings settings, boolean sideways, int displayWidth, int displayHeight) {
        ItemStack stack = new ItemStack(PhoneCraft.TABLET.get());
        stack.set(PhoneCraft.SETTINGS.get(), settings);
        return new PhoneModel(stack, PhoneBody.TABLET, sideways, displayWidth, displayHeight);
    }

    private float edge() {
        return PhoneItem.settings(stack).phoneCase().on() ? 2 * CaseModel.WALL : 0;
    }

    /** Of the model, before it is turned. */
    private float across() {
        return (body.right() - body.left() + edge()) * unit;
    }

    private float along() {
        return (body.top() - body.bottom() - missing + edge()) * unit;
    }

    private float middle() {
        return (body.bodyBack() + body.front()) / 2;
    }

    @Override
    public float width() {
        return turned ? along() : across();
    }

    @Override
    public float height() {
        return turned ? across() : along();
    }

    @Override
    public float front() {
        return (body.screen().front() + IN_FRONT - middle()) * unit;
    }

    @Override
    public int displayWidth() {
        return displayWidth;
    }

    @Override
    public int displayHeight() {
        return displayHeight;
    }

    @Override
    public void addFaces(ModelView.Faces faces) {
        Minecraft minecraft = Minecraft.getInstance();
        BakedModel model = minecraft.getItemRenderer().getModel(stack, minecraft.level, minecraft.player, 0);
        List<BakedQuad> quads = new ArrayList<>(model.getQuads(null, null, RandomSource.create()));
        for (Direction side : Direction.values()) {
            quads.addAll(model.getQuads(null, side, RandomSource.create()));
        }
        // The interface takes the place of the small picture on the screen, which would peek out at its edges.
        quads.removeIf(quad -> quad.getDirection() == Direction.SOUTH && Math.abs(depth(quad) - body.screen().front()) < IN_FRONT);
        Quaternionf turn = new Quaternionf().rotateZ(turned ? Mth.HALF_PI : 0);
        Matrix4f place = new Matrix4f().rotate(turn).scale(unit)
                .translate(-(body.left() + body.right()) / 2, -(body.bottom() + body.top() - missing) / 2, -middle());
        // What is above the middle of the screen moves down by what is missing.
        float bottom = body.screen().bottom();
        float half = (body.screen().top() - bottom) / 2;
        faces.add(quads, place, turn, y -> y - missing * Math.clamp((y - bottom) / half, 0, 1));
    }

    /** Where a face is from the back to the front of the model, if it faces one of them. */
    private static float depth(BakedQuad quad) {
        return Float.intBitsToFloat(quad.getVertices()[IQuadTransformer.POSITION + 2]) * 16;
    }
}
