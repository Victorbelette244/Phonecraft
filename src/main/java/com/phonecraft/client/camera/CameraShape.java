package com.phonecraft.client.camera;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.phonecraft.PhoneCraft;
import com.phonecraft.camera.CameraBlockEntity;
import com.phonecraft.camera.CameraLook;
import com.phonecraft.data.CasePattern;
import com.phonecraft.data.PhoneCase;
import com.phonecraft.data.PhoneCase.Back;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FaceInfo;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.FastColor;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;

/** The parts of a camera in the colors of its owner or with the texture of a block, shaded like blocks are. */
final class CameraShape {
    /** How far the pixels are in front of the sides, in sixteenths of a block, so that the two do not flicker. */
    private static final float IN_FRONT = 0.02F;
    private static final float PIXEL = 0.5F;
    /** The lid on top of the head. */
    private static final int LID_WIDTH = 10;
    private static final int LID_LENGTH = 18;

    /** A texture and the color to multiply it with. */
    private record Layer(TextureAtlasSprite sprite, int color) {}

    /** What each side is covered with. Some blocks have two textures there, such as grass. */
    private final Map<Direction, List<Layer>> covers = new EnumMap<>(Direction.class);
    /** Null in camouflage. */
    private final PhoneCase colors;

    private CameraShape(PhoneCase colors) {
        this.colors = colors;
    }

    static CameraShape of(CameraLook look, CameraBlockEntity camera) {
        CameraShape shape = new CameraShape(look.block().isPresent() ? null : look.colors());
        for (Direction side : Direction.values()) {
            shape.covers.put(side, look.block().map(block -> layers(block, side, camera)).orElseGet(() -> List.of(new Layer(white(), look.colors().color()))));
        }
        return shape;
    }

    private static TextureAtlasSprite white() {
        return Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(PhoneCraft.id("item/white"));
    }

    /** The textures on one side of a block, or the one that its particles have if there are none. */
    private static List<Layer> layers(BlockState block, Direction side, CameraBlockEntity camera) {
        Minecraft minecraft = Minecraft.getInstance();
        BakedModel model = minecraft.getBlockRenderer().getBlockModel(block);
        List<BakedQuad> quads = model.getQuads(block, side, RandomSource.create(0), ModelData.EMPTY, null);
        if (quads.isEmpty()) {
            quads = model.getQuads(block, null, RandomSource.create(0), ModelData.EMPTY, null).stream().filter(quad -> quad.getDirection() == side).limit(1).toList();
        }
        List<Layer> layers = new ArrayList<>();
        for (BakedQuad quad : quads) {
            int color = quad.isTinted() ? minecraft.getBlockColors().getColor(block, camera.getLevel(), camera.getBlockPos(), quad.getTintIndex()) : -1;
            Layer layer = new Layer(quad.getSprite(), color);
            if (!layers.contains(layer)) {
                layers.add(layer);
            }
        }
        return layers.isEmpty() ? List.of(new Layer(model.getParticleIcon(ModelData.EMPTY), -1)) : layers;
    }

    /** The plate and the post, in the block that the camera is in. The texture goes on where that of the wall ends. */
    void foot(PoseStack poses, VertexConsumer out, Direction facing, int light) {
        for (float[] part : new float[][] {{0, 1, 3}, {1, 7, 1}}) {
            float[] from = {8 - part[2], 8 - part[2], 8 - part[2]};
            float[] to = {8 + part[2], 8 + part[2], 8 + part[2]};
            int axis = facing.getAxis().ordinal();
            boolean forward = facing.getAxisDirection() == Direction.AxisDirection.POSITIVE;
            from[axis] = forward ? part[0] : 16 - part[1];
            to[axis] = forward ? part[1] : 16 - part[0];
            box(poses, out, light, from[0], from[1], from[2], to[0], to[1], to[2]);
        }
    }

    /** Around the origin, looking towards positive z. */
    void head(PoseStack poses, VertexConsumer out, int light) {
        poses.pushPose();
        poses.translate(-0.5F, -0.5F, -0.5F);
        box(poses, out, light, 6, 6, 4, 10, 10, 11);
        box(poses, out, light, 5.5F, 10, 4, 10.5F, 11, 13);
        if (colors != null) {
            pixels(poses, out, light);
        }
        poses.popPose();
    }

    /** The pattern and the drawing on both sides, each the right way round, and the pattern on the lid. */
    private void pixels(PoseStack poses, VertexConsumer out, int light) {
        Back back = Back.CAMERA;
        for (int y = 0; y < back.height; y++) {
            for (int x = 0; x < back.width; x++) {
                int color = colors.colorAt(back, x, y);
                if (color != colors.color()) {
                    float top = 10 - y * PIXEL;
                    float right = 11 - x * PIXEL;
                    float left = 4 + x * PIXEL;
                    pixel(poses, out, Direction.EAST, color, light, 10, top - PIXEL, right - PIXEL, 10 + IN_FRONT, top, right);
                    pixel(poses, out, Direction.WEST, color, light, 6 - IN_FRONT, top - PIXEL, left, 6, top, left + PIXEL);
                }
            }
        }
        CasePattern pattern = CasePattern.values()[colors.pattern()];
        for (int y = 0; y < LID_LENGTH; y++) {
            for (int x = 0; x < LID_WIDTH; x++) {
                if (pattern.covers(x, y, LID_WIDTH, LID_LENGTH)) {
                    float left = 5.5F + x * PIXEL;
                    float back0 = 4 + y * PIXEL;
                    pixel(poses, out, Direction.UP, colors.patternColor(), light, left, 11, back0, left + PIXEL, 11 + IN_FRONT, back0 + PIXEL);
                }
            }
        }
    }

    private static void pixel(PoseStack poses, VertexConsumer out, Direction side, int color, int light, float x0, float y0, float z0, float x1, float y1, float z1) {
        face(poses, out, side, new Layer(white(), color), light, x0, y0, z0, x1, y1, z1);
    }

    private void box(PoseStack poses, VertexConsumer out, int light, float x0, float y0, float z0, float x1, float y1, float z1) {
        covers.forEach((side, layers) -> layers.forEach(layer -> face(poses, out, side, layer, light, x0, y0, z0, x1, y1, z1)));
    }

    /** One side of a box in sixteenths of a block. */
    private static void face(PoseStack poses, VertexConsumer out, Direction side, Layer layer, int light, float x0, float y0, float z0, float x1, float y1, float z1) {
        float[] ends = new float[6];
        ends[FaceInfo.Constants.MIN_X] = x0;
        ends[FaceInfo.Constants.MIN_Y] = y0;
        ends[FaceInfo.Constants.MIN_Z] = z0;
        ends[FaceInfo.Constants.MAX_X] = x1;
        ends[FaceInfo.Constants.MAX_Y] = y1;
        ends[FaceInfo.Constants.MAX_Z] = z1;
        float shade = Minecraft.getInstance().level.getShade(side, true);
        PoseStack.Pose pose = poses.last();
        for (int i = 0; i < 4; i++) {
            FaceInfo.VertexInfo corner = FaceInfo.fromFacing(side).getVertexInfo(i);
            float x = ends[corner.xFace];
            float y = ends[corner.yFace];
            float z = ends[corner.zFace];
            // Where block models have their texture if they do not say otherwise.
            float u = switch (side) {
                case DOWN, UP, SOUTH -> x;
                case NORTH -> 16 - x;
                case WEST -> z;
                case EAST -> 16 - z;
            };
            float v = switch (side) {
                case DOWN -> 16 - z;
                case UP -> z;
                default -> 16 - y;
            };
            out.addVertex(pose, x / 16, y / 16, z / 16)
                    .setColor(FastColor.ARGB32.red(layer.color) * shade / 255, FastColor.ARGB32.green(layer.color) * shade / 255, FastColor.ARGB32.blue(layer.color) * shade / 255, 1)
                    .setUv(layer.sprite.getU(u / 16), layer.sprite.getV(v / 16))
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(light)
                    .setNormal(pose, side.getStepX(), side.getStepY(), side.getStepZ());
        }
    }
}
