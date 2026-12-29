package com.phonecraft.client;

import com.mojang.math.Axis;
import com.phonecraft.PhoneCraft;
import com.phonecraft.data.PhoneCase;
import com.phonecraft.tv.TvSize;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

/**
 * The solid body of a phone or tablet. Its depth is built from thin slices behind the front. The view is slanted rather than turned,
 * which shows the sides but leaves the front exactly flat, so that the pixel art and text on it stay sharp.
 */
final class PhoneBody {
    static final PhoneBody PHONE = new PhoneBody("phone", CaseModel.PHONE, 6, PhoneUi.UPRIGHT_WIDTH, PhoneUi.UPRIGHT_HEIGHT, 14, false);
    static final PhoneBody TABLET = new PhoneBody("tablet", CaseModel.TABLET, 8, TvSize.TABLET.width(), TvSize.TABLET.height(), 12, true);

    /** How far a case reaches around the body. */
    private static final int CASE = 4;
    /** How much further than the body a case reaches back. */
    private static final int CASE_BACK = 3;

    /** The same device as an item. */
    final CaseModel.Body model;
    final int bezel;
    /** Of the whole body, the way it is drawn in its picture. */
    final int width;
    final int height;
    private final int depth;
    /** Whether the picture shows it lying on its side. */
    private final boolean drawnSideways;
    private final ResourceLocation front;
    private final ResourceLocation slice;
    private final ResourceLocation caseEdge;
    private final int artWidth;
    private final int artHeight;

    private PhoneBody(String art, CaseModel.Body model, int bezel, int displayWidth, int displayHeight, int depth, boolean drawnSideways) {
        this.model = model;
        this.bezel = bezel;
        this.width = displayWidth + 2 * bezel;
        this.height = displayHeight + 2 * bezel;
        this.depth = depth;
        this.drawnSideways = drawnSideways;
        front = PhoneCraft.id("textures/gui/" + art + ".png");
        slice = PhoneCraft.id("textures/gui/" + art + "_slice.png");
        caseEdge = PhoneCraft.id("textures/gui/" + art + "_case.png");
        artWidth = width / 2;
        artHeight = height / 2;
    }

    /**
     * Draws the body around a display at the origin, behind z = 0. The slants say how far the back is shifted right and
     * down, per unit of depth.
     */
    void drawSides(GuiGraphics graphics, PhoneCase phoneCase, boolean sideways, float slantX, float slantY) {
        graphics.pose().pushPose();
        graphics.pose().mulPose(new Matrix4f().m20(-slantX).m21(-slantY));
        moveToCorner(graphics, sideways);
        for (int layer = depth + CASE_BACK; phoneCase.on() && layer > 0; layer--) {
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, -layer);
            drawCase(graphics, phoneCase, 0, 0, 0.8F - layer * 0.015F);
            graphics.pose().popPose();
        }
        // Inside of a case nothing else can be seen.
        for (int layer = depth; !phoneCase.on() && layer > 0; layer--) {
            // A light metal band with darker edges, getting darker towards the back.
            boolean edge = layer <= 2 || layer > depth - 2;
            float light = (edge ? 0.45F : 0.95F) - layer * 0.015F;
            graphics.setColor(light, light, light, 1);
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, -layer);
            graphics.blit(slice, 0, 0, width, height, 0, 0, artWidth, artHeight, artWidth, artHeight);
            graphics.pose().popPose();
        }
        graphics.setColor(1, 1, 1, 1);
        graphics.pose().popPose();
    }

    /** Draws the front around a display at the origin. */
    void drawFront(GuiGraphics graphics, PhoneCase phoneCase, boolean sideways) {
        graphics.pose().pushPose();
        moveToCorner(graphics, sideways);
        drawFront(graphics, 0, 0, 0, 0, artWidth, artHeight);
        drawCase(graphics, phoneCase, 0, 0, 1);
        graphics.pose().popPose();
    }

    /** Draws the edge of the case, if there is one, over the front of a body whose corner is at the given place. */
    void drawCase(GuiGraphics graphics, PhoneCase phoneCase, int x, int y, float light) {
        if (phoneCase.on()) {
            int color = phoneCase.color();
            graphics.setColor(light * (color >> 16 & 0xFF) / 255, light * (color >> 8 & 0xFF) / 255, light * (color & 0xFF) / 255, 1);
            graphics.blit(caseEdge, x - CASE, y - CASE, width + 2 * CASE, height + 2 * CASE, 0, 0, artWidth + CASE, artHeight + CASE,
                    artWidth + CASE, artHeight + CASE);
            graphics.setColor(1, 1, 1, 1);
        }
    }

    /** How far the body with its case reaches around the display. */
    int edge(PhoneCase phoneCase) {
        return bezel + (phoneCase.on() ? CASE : 0);
    }

    /** Whether it is not held the way that its picture and its model show it, but turned to the left. */
    boolean isTurned(boolean sideways) {
        return sideways != drawnSideways;
    }

    /** Goes from the display's corner to that of the body, which is turned to the left if it is not held the way it is drawn. */
    private void moveToCorner(GuiGraphics graphics, boolean sideways) {
        graphics.pose().translate(-bezel, -bezel, 0);
        if (isTurned(sideways)) {
            graphics.pose().translate(0, width, 0);
            graphics.pose().mulPose(Axis.ZP.rotationDegrees(-90));
        }
    }

    /** Draws the front with a hole in it. The hole is given in units from the front's corner, and must be even. */
    void drawFrontAround(GuiGraphics graphics, int x, int y, Area hole) {
        int left = hole.x() / 2;
        int top = hole.y() / 2;
        int right = left + hole.width() / 2;
        int bottom = top + hole.height() / 2;
        drawFront(graphics, x, y, 0, 0, artWidth, top);
        drawFront(graphics, x, y, 0, bottom, artWidth, artHeight);
        drawFront(graphics, x, y, 0, top, left, bottom);
        drawFront(graphics, x, y, right, top, artWidth, bottom);
    }

    private void drawFront(GuiGraphics graphics, int x, int y, int left, int top, int right, int bottom) {
        int partWidth = right - left;
        int partHeight = bottom - top;
        graphics.blit(front, x + left * 2, y + top * 2, partWidth * 2, partHeight * 2, left, top, partWidth, partHeight,
                artWidth, artHeight);
    }
}
