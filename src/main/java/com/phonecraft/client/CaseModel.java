package com.phonecraft.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.phonecraft.PhoneCraft;
import com.phonecraft.PhoneItem;
import com.phonecraft.data.PhoneCase;
import com.phonecraft.data.PhoneCase.Back;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FaceInfo;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.QuadTransformers;
import net.neoforged.neoforge.client.model.pipeline.QuadBakingVertexConsumer;

/** Puts the case of each phone and tablet around its item model, and a photo that is its wallpaper on the screen. The colors are in the corners of the faces, on a white texture. */
final class CaseModel {
    private static final ResourceLocation WHITE = PhoneCraft.id("item/white");
    private static final int KEPT = 100;
    /** How thick the sides are, and how much is missing at each corner, in sixteenths of a block like the models. */
    static final float WALL = 0.5F;
    /** How far the pixels are in front of the back, so that the two do not flicker. */
    private static final float IN_FRONT = 0.02F;

    /** Where the body is in the model: its back faces north. The front of the case comes out a little further than the screen. */
    record Body(Back back, float left, float bottom, float right, float top, float caseBack, float bodyBack, float front, float lampX, float lampY, Screen screen) {}

    /**
     * The display of the model and how many pixels it has. The icons are the first pixels of small squares, by column and row, that
     * are drawn over a wallpaper like in the textures of the others.
     */
    record Screen(float left, float bottom, float right, float top, float front, int width, int height, int iconSize, int... icons) {}

    static final Body PHONE = new Body(Back.PHONE, 4.5F, 1, 11.5F, 15, 6.5F, 7, 9.2F, 9.75F, 10.2F,
            new Screen(5, 2, 11, 14, 9.05F, 12, 24, 2, 1, 8, 5, 8, 9, 8, 1, 12));
    static final Body TABLET = new Body(Back.TABLET, 0, 2.5F, 16, 13.5F, 6.95F, 7.25F, 8.95F, 11.2F, 11.3F,
            new Screen(1, 3.2F, 15, 12.8F, 8.8F, 28, 20, 3, 1, 8, 5, 8, 9, 8, 15, 8, 19, 8, 23, 8, 1, 13));
    private static final int[] ICON_COLORS = {0x4CB85C, 0xE8ECF5, 0xF08A4A, 0xE0567A, 0x3D8EE0, 0x7A5FD0};
    private static final int LAST_ICON = 0x97A3BA;

    private CaseModel() {}

    static void addTo(ModelEvent.ModifyBakingResult event) {
        event.getModels().computeIfPresent(ModelResourceLocation.inventory(PhoneCraft.id("phone")), (id, model) -> new Caseable(model, PHONE));
        event.getModels().computeIfPresent(ModelResourceLocation.inventory(PhoneCraft.id("tablet")), (id, model) -> new Caseable(model, TABLET));
    }

    /** The model of the item, which picks one with the right wallpaper and case for each stack. */
    private static final class Caseable extends BakedModelWrapper<BakedModel> {
        private record Key(BakedModel inside, PhoneCase phoneCase, Optional<UUID> photo, boolean lit) {}

        private final ItemOverrides overrides;

        Caseable(BakedModel model, Body body) {
            super(model);
            Map<Key, BakedModel> made = new LinkedHashMap<>(16, 0.75F, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<Key, BakedModel> eldest) {
                    return size() > KEPT;
                }
            };
            overrides = new ItemOverrides() {
                @Override
                public BakedModel resolve(BakedModel self, ItemStack stack, ClientLevel level, LivingEntity holder, int seed) {
                    BakedModel inside = originalModel.getOverrides().resolve(originalModel, stack, level, holder, seed);
                    PhoneCase phoneCase = PhoneItem.settings(stack).phoneCase();
                    Optional<UUID> photo = PhoneItem.settings(stack).photo().filter(PhotoTextures::hasWallpaper);
                    boolean lit = PhoneItem.isLit(stack);
                    if (!phoneCase.on() && photo.isEmpty() && !lit) {
                        return inside;
                    }
                    return made.computeIfAbsent(new Key(inside, phoneCase, photo, lit), key -> {
                        List<BakedQuad> quads = phoneCase.on() ? quads(body, phoneCase) : new ArrayList<>();
                        photo.map(id -> PhotoTextures.tinyWallpaper(id, body.screen.width, body.screen.height))
                                .ifPresent(pixels -> addScreen(quads, body.screen, pixels));
                        if (lit) {
                            addLamp(quads, body, phoneCase.on());
                        }
                        return new Cased(inside, quads);
                    });
                }
            };
        }

        @Override
        public ItemOverrides getOverrides() {
            return overrides;
        }
    }

    private static final class Cased extends BakedModelWrapper<BakedModel> {
        private final List<BakedQuad> quads = new ArrayList<>();

        Cased(BakedModel inside, List<BakedQuad> phoneCase) {
            super(inside);
            quads.addAll(inside.getQuads(null, null, RandomSource.create()));
            quads.addAll(phoneCase);
        }

        @Override
        public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource random) {
            return side == null ? quads : super.getQuads(state, side, random);
        }

        @Override
        public BakedModel applyTransform(ItemDisplayContext context, PoseStack poses, boolean leftHand) {
            super.applyTransform(context, poses, leftHand);
            return this;
        }

        @Override
        public List<BakedModel> getRenderPasses(ItemStack stack, boolean fabulous) {
            return List.of(this);
        }
    }

    // The shape

    private static List<BakedQuad> quads(Body body, PhoneCase phoneCase) {
        List<BakedQuad> quads = new ArrayList<>();
        int color = phoneCase.color();
        float left = body.left;
        float right = body.right;
        float bottom = body.bottom;
        float top = body.top;
        // The back, in three boxes that leave steps at the corners.
        box(quads, color, left - WALL, bottom + WALL, body.caseBack, right + WALL, top - WALL, body.bodyBack);
        box(quads, color, left, bottom, body.caseBack, right, top, body.bodyBack);
        box(quads, color, left + WALL, bottom - WALL, body.caseBack, right - WALL, top + WALL, body.bodyBack);
        // The sides, and what fills the corners of the body.
        box(quads, color, left - WALL, bottom + WALL, body.bodyBack, left, top - WALL, body.front);
        box(quads, color, right, bottom + WALL, body.bodyBack, right + WALL, top - WALL, body.front);
        box(quads, color, left + WALL, bottom - WALL, body.bodyBack, right - WALL, bottom, body.front);
        box(quads, color, left + WALL, top, body.bodyBack, right - WALL, top + WALL, body.front);
        for (float x : new float[] {left, right - WALL}) {
            box(quads, color, x, bottom, body.bodyBack, x + WALL, bottom + WALL, body.front);
            box(quads, color, x, top - WALL, body.bodyBack, x + WALL, top, body.front);
        }
        Back back = body.back;
        float width = (right - left) / back.width;
        float height = (top - bottom) / back.height;
        for (int y = 0; y < back.height; y++) {
            for (int start = 0, end; start < back.width; start = end) {
                int pixel = phoneCase.colorAt(back, start, y);
                end = start + 1;
                while (end < back.width && phoneCase.colorAt(back, end, y) == pixel) {
                    end++;
                }
                if (pixel != color) {
                    // Seen from behind, the left is where x is high.
                    face(quads, Direction.NORTH, pixel, right - end * width, top - (y + 1) * height, body.caseBack - IN_FRONT,
                            right - start * width, top - y * height, body.caseBack);
                }
            }
        }
        return quads;
    }

    /** The lamp of the flashlight on the back, below the cameras. It glows in the dark. */
    private static void addLamp(List<BakedQuad> quads, Body body, boolean inCase) {
        List<BakedQuad> lamp = new ArrayList<>();
        float back = inCase ? body.caseBack : body.bodyBack;
        float x = body.lampX;
        float y = body.lampY;
        face(lamp, Direction.NORTH, 0xFFE9A8, x - 0.9F, y - 0.9F, back - 2 * IN_FRONT, x + 0.9F, y + 0.9F, back);
        face(lamp, Direction.NORTH, 0xFFFFFF, x - 0.5F, y - 0.5F, back - 3 * IN_FRONT, x + 0.5F, y + 0.5F, back);
        QuadTransformers.settingMaxEmissivity().processInPlace(lamp);
        quads.addAll(lamp);
    }

    /** The wallpaper with a clock, icons and the line at the bottom. */
    private static void addScreen(List<BakedQuad> quads, Screen screen, int[] pixels) {
        for (int y = 2; y <= 4; y++) {
            for (int x : new int[] {screen.width / 2 - 3, screen.width / 2 - 2, screen.width / 2 + 1, screen.width / 2 + 2}) {
                pixels[y * screen.width + x] = 0xFFFFFF;
            }
        }
        for (int x = screen.width / 2 - screen.width / 8 - 1; x < screen.width / 2 + screen.width / 8 + 1; x++) {
            pixels[(screen.height - 2) * screen.width + x] = 0xFFFFFF;
        }
        for (int i = 0; i < screen.icons.length; i += 2) {
            for (int pixel = 0; pixel < screen.iconSize * screen.iconSize; pixel++) {
                int x = screen.icons[i] + pixel % screen.iconSize;
                int y = screen.icons[i + 1] + pixel / screen.iconSize;
                pixels[y * screen.width + x] = i + 2 == screen.icons.length ? LAST_ICON : ICON_COLORS[i / 2];
            }
        }
        float width = (screen.right - screen.left) / screen.width;
        float height = (screen.top - screen.bottom) / screen.height;
        for (int y = 0; y < screen.height; y++) {
            for (int start = 0, end; start < screen.width; start = end) {
                end = start + 1;
                while (end < screen.width && pixels[y * screen.width + end] == pixels[y * screen.width + start]) {
                    end++;
                }
                face(quads, Direction.SOUTH, pixels[y * screen.width + start], screen.left + start * width, screen.top - (y + 1) * height,
                        screen.front, screen.left + end * width, screen.top - y * height, screen.front + IN_FRONT);
            }
        }
    }

    private static void box(List<BakedQuad> quads, int color, float x0, float y0, float z0, float x1, float y1, float z1) {
        for (Direction side : Direction.values()) {
            face(quads, side, color, x0, y0, z0, x1, y1, z1);
        }
    }

    /** One side of a box. */
    private static void face(List<BakedQuad> quads, Direction side, int color, float x0, float y0, float z0, float x1, float y1, float z1) {
        float[] ends = new float[6];
        ends[FaceInfo.Constants.MIN_X] = x0;
        ends[FaceInfo.Constants.MIN_Y] = y0;
        ends[FaceInfo.Constants.MIN_Z] = z0;
        ends[FaceInfo.Constants.MAX_X] = x1;
        ends[FaceInfo.Constants.MAX_Y] = y1;
        ends[FaceInfo.Constants.MAX_Z] = z1;
        TextureAtlasSprite white = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(WHITE);
        QuadBakingVertexConsumer baker = new QuadBakingVertexConsumer();
        baker.setDirection(side);
        baker.setSprite(white);
        baker.setShade(true);
        for (int i = 0; i < 4; i++) {
            FaceInfo.VertexInfo corner = FaceInfo.fromFacing(side).getVertexInfo(i);
            baker.addVertex(ends[corner.xFace] / 16, ends[corner.yFace] / 16, ends[corner.zFace] / 16)
                    .setColor(0xFF000000 | color)
                    .setUv(white.getU(0.5F), white.getV(0.5F))
                    .setNormal(side.getStepX(), side.getStepY(), side.getStepZ());
        }
        quads.add(baker.bakeQuad());
    }
}
