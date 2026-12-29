package com.phonecraft.client.camera;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.phonecraft.camera.CameraWatch;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

/** Draws what is around a camera into a texture, in the way that the game draws its own world but without any of its parts for that. */
final class SceneRenderer {
    static final float FIELD_OF_VIEW = 70;
    private static final float NEAR = 0.05F;
    private static final float FAR = 512;
    private static final float FOG_START = 0.75F;
    /** The least light in a photo for an alert, so that whoever walks by in the dark can be seen. */
    private static final float NIGHT_VISION = 0.35F;
    private static final float WATER_SIGHT = 32;
    private static final int SKY_SIDES = 16;
    private static final int[] SKY_HEIGHTS = {-90, -5, 3, 12, 25, 45, 90};
    /** How much of the color of the sky there is at each of those heights. The rest is fog. */
    private static final float[] SKY_SHARE = {0, 0, 0.1F, 0.5F, 0.85F, 1, 1};
    private static final int STARS = 600;
    private static final float SKY_DISTANCE = 100;
    private static final ResourceLocation LIGHT_MAP = ResourceLocation.withDefaultNamespace("dynamic/light_map_1");
    private static final ResourceLocation SUN = ResourceLocation.withDefaultNamespace("textures/environment/sun.png");
    private static final ResourceLocation MOON = ResourceLocation.withDefaultNamespace("textures/environment/moon_phases.png");

    private static final Set<BlockEntityType<?>> BROKEN = new HashSet<>();

    /** Tells the renderers of creatures and blocks from where they are seen. */
    private static final class Eye extends Camera {
        Eye(Vec3 position, Quaternionf rotation) {
            setPosition(position);
            rotation().set(rotation);
        }
    }

    /** The colors of the sky and of what is far away, and how far one can see. */
    private record Air(Vec3 sky, Vec3 fog, float sight) {}

    /**
     * What Sable adds to the shader for blocks, to dim those of its structures. It is only set while Sable draws, and with Iris
     * never, and then the light of the sky counts for nothing. Without Sable there is no such thing, and the place is -1.
     */
    private record Extra(int place, float old) {
        static Extra set(ShaderInstance shader, String name, float value) {
            int place = GL20.glGetUniformLocation(shader.getId(), name);
            if (place < 0) {
                return new Extra(place, 0);
            }
            Extra extra = new Extra(place, GL20.glGetUniformf(shader.getId(), place));
            GL20.glUniform1f(place, value);
            return extra;
        }

        void restore() {
            if (place >= 0) {
                GL20.glUniform1f(place, old);
            }
        }
    }

    private SceneRenderer() {}

    static void draw(Scene scene, TextureTarget target, Vec3 eye, Quaternionf rotation, float zoom, float part) {
        Minecraft minecraft = Minecraft.getInstance();
        float fogStart = RenderSystem.getShaderFogStart();
        float fogEnd = RenderSystem.getShaderFogEnd();
        float[] fogColor = RenderSystem.getShaderFogColor().clone();
        FogShape fogShape = RenderSystem.getShaderFogShape();

        Air air = air(scene, eye);
        RenderSystem.clearColor((float) air.fog.x, (float) air.fog.y, (float) air.fog.z, 1);
        target.setClearColor((float) air.fog.x, (float) air.fog.y, (float) air.fog.z, 1);
        target.clear(Minecraft.ON_OSX);
        target.bindWrite(true);
        minecraft.gameRenderer.setPanoramicMode(true); // Keeps see-through things from going to other targets.
        light(scene);

        Matrix4f projection = new Matrix4f().setPerspective((float) Math.toRadians(FIELD_OF_VIEW) / zoom, (float) target.width / target.height, NEAR, FAR);
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(projection, VertexSorting.DISTANCE_TO_ORIGIN);
        Matrix4f view = new Matrix4f().rotation(rotation.conjugate(new Quaternionf()));
        Matrix4fStack views = RenderSystem.getModelViewStack();
        views.pushMatrix();
        views.set(view);
        RenderSystem.applyModelViewMatrix();

        sky(scene, air);

        RenderSystem.setShaderFogStart(air.sight * FOG_START);
        RenderSystem.setShaderFogEnd(air.sight);
        RenderSystem.setShaderFogColor((float) air.fog.x, (float) air.fog.y, (float) air.fog.z);
        RenderSystem.setShaderFogShape(FogShape.CYLINDER);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        for (RenderType layer : List.of(RenderType.solid(), RenderType.cutoutMipped(), RenderType.cutout())) {
            blocks(scene, layer, eye, view, projection, part);
        }
        things(scene, eye, rotation, part);
        blocks(scene, RenderType.translucent(), eye, view, projection, part);
        blocks(scene, RenderType.tripwire(), eye, view, projection, part);

        // The picture as a whole must not be see-through.
        RenderSystem.colorMask(false, false, false, true);
        RenderSystem.clearColor(0, 0, 0, 1);
        RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT, Minecraft.ON_OSX);
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.clearColor(0, 0, 0, 0);

        views.popMatrix();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.restoreProjectionMatrix();
        RenderSystem.setShaderFogStart(fogStart);
        RenderSystem.setShaderFogEnd(fogEnd);
        RenderSystem.setShaderFogColor(fogColor[0], fogColor[1], fogColor[2], fogColor[3]);
        RenderSystem.setShaderFogShape(fogShape);
        minecraft.gameRenderer.setPanoramicMode(false);
        minecraft.gameRenderer.lightTexture().tick(); // Makes the game work out its own light again.
        minecraft.getMainRenderTarget().bindWrite(true);
    }

    // Blocks

    private static void blocks(Scene scene, RenderType layer, Vec3 eye, Matrix4f view, Matrix4f projection, float part) {
        layer.setupRenderState();
        ShaderInstance shader = RenderSystem.getShader();
        for (SceneGroup group : scene.groups.values()) {
            SceneGroup.Placement placement = SceneGroup.Placement.between(group.before, group.after, part);
            Vector3d from = placement.toBlocks(eye);
            Matrix4f turned = new Matrix4f(view).rotate(placement.rotation()).scale(placement.scale());
            Frustum frustum = new Frustum(turned, projection);
            frustum.prepare(from.x, from.y, from.z);
            List<Section> sections = group.sections.values().stream().filter(section -> section.meshes.containsKey(layer) && frustum.isVisible(box(section.position)))
                    .sorted(Comparator.comparingDouble(section -> distance(section, from) * (layer == RenderType.translucent() ? -1 : 1))).toList();
            if (sections.isEmpty()) {
                continue;
            }
            shader.setDefaultUniforms(VertexFormat.Mode.QUADS, turned, projection, Minecraft.getInstance().getWindow());
            shader.apply();
            Extra skyLight = Extra.set(shader, "SableSkyLightScale", 1);
            Extra sideLight = Extra.set(shader, "SableEnableNormalLighting", 0);
            for (Section section : sections) {
                if (shader.CHUNK_OFFSET != null) {
                    shader.CHUNK_OFFSET.set((float) (section.position.minBlockX() - from.x), (float) (section.position.minBlockY() - from.y),
                            (float) (section.position.minBlockZ() - from.z));
                    shader.CHUNK_OFFSET.upload();
                }
                VertexBuffer buffer = section.meshes.get(layer);
                buffer.bind();
                buffer.draw();
            }
            if (shader.CHUNK_OFFSET != null) {
                shader.CHUNK_OFFSET.set(0F, 0F, 0F);
            }
            skyLight.restore();
            sideLight.restore();
            shader.clear();
            VertexBuffer.unbind();
        }
        layer.clearRenderState();
    }

    private static AABB box(SectionPos pos) {
        return new AABB(pos.minBlockX(), pos.minBlockY(), pos.minBlockZ(), pos.maxBlockX() + 1, pos.maxBlockY() + 1, pos.maxBlockZ() + 1);
    }

    private static double distance(Section section, Vector3d from) {
        return from.distanceSquared(section.position.minBlockX() + 8, section.position.minBlockY() + 8, section.position.minBlockZ() + 8);
    }

    // Creatures, and blocks that are drawn like them

    private static void things(Scene scene, Vec3 eye, Quaternionf rotation, float part) {
        Minecraft minecraft = Minecraft.getInstance();
        Eye camera = new Eye(eye, rotation);
        minecraft.getEntityRenderDispatcher().prepare(minecraft.level, camera, null);
        minecraft.getBlockEntityRenderDispatcher().prepare(minecraft.level, camera, null);
        if (scene.effects.constantAmbientLight()) {
            Lighting.setupNetherLevel();
        } else {
            Lighting.setupLevel();
        }
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        scene.groups.forEach((index, group) -> {
            SceneGroup.Placement placement = SceneGroup.Placement.between(group.before, group.after, part);
            Vector3d from = placement.toBlocks(eye);
            PoseStack poses = new PoseStack();
            poses.mulPose(placement.rotation());
            poses.scale(placement.scale(), placement.scale(), placement.scale());
            scene.entities.render(index, group, new Vec3(from.x, from.y, from.z), part, poses, buffers);
            for (Section section : group.sections.values()) {
                for (BlockEntity blockEntity : section.blockEntities) {
                    if (!scene.isOwnBlock(blockEntity.getBlockPos())) {
                        render(blockEntity, group, from, part, poses, buffers);
                    }
                }
            }
        });
        buffers.endBatch();
    }

    private static <T extends BlockEntity> void render(T blockEntity, SceneGroup group, Vector3d from, float part, PoseStack poses, MultiBufferSource buffers) {
        BlockEntityRenderer<T> renderer = Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(blockEntity);
        if (renderer == null || BROKEN.contains(blockEntity.getType())) {
            return;
        }
        BlockPos pos = blockEntity.getBlockPos();
        // A copy, because a renderer that fails can leave the poses in disorder.
        PoseStack own = new PoseStack();
        own.last().pose().set(poses.last().pose());
        own.last().normal().set(poses.last().normal());
        own.translate(pos.getX() - from.x, pos.getY() - from.y, pos.getZ() - from.z);
        try {
            renderer.render(blockEntity, part, own, buffers, group.light(pos), OverlayTexture.NO_OVERLAY);
        } catch (RuntimeException e) {
            BROKEN.add(blockEntity.getType()); // One from another mod that needs to be in the world.
        }
    }

    // Light and air

    /** From -1 at midnight to 1 at noon. */
    private static float sunHeight(Scene scene) {
        return Mth.cos(scene.dimension.timeOfDay(scene.dayTime) * Mth.TWO_PI);
    }

    /**
     * Replaces the light of the world that this game shows by that where the camera is, which can be another dimension.
     * The same as what the game does, without what the player's own eyes add.
     */
    private static void light(Scene scene) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!(minecraft.getTextureManager().getTexture(LIGHT_MAP) instanceof DynamicTexture texture) || texture.getPixels() == null) {
            return;
        }
        NativeImage pixels = texture.getPixels();
        float day = Math.clamp(sunHeight(scene) * 2 + 0.2F, 0, 1) * (1 - scene.rain * 5 / 16) * (1 - scene.thunder * 5 / 16) * 0.8F + 0.2F;
        Vector3f skyColor = new Vector3f(day, day, 1).lerp(new Vector3f(1), 0.35F);
        float gamma = minecraft.options.gamma().get().floatValue();
        for (int sky = 0; sky < 16; sky++) {
            for (int block = 0; block < 16; block++) {
                float fromSky = LightTexture.getBrightness(scene.dimension, sky) * (day * 0.95F + 0.05F);
                float fromBlock = LightTexture.getBrightness(scene.dimension, block) * 1.5F;
                Vector3f color = new Vector3f(fromBlock, fromBlock * ((fromBlock * 0.6F + 0.4F) * 0.6F + 0.4F), fromBlock * (fromBlock * fromBlock * 0.6F + 0.4F));
                if (scene.effects.forceBrightLightmap()) {
                    color.lerp(new Vector3f(0.99F, 1.12F, 1), 0.25F);
                } else {
                    color.add(new Vector3f(skyColor).mul(fromSky)).lerp(new Vector3f(0.75F), 0.04F);
                }
                color.min(new Vector3f(1)).max(new Vector3f(0));
                color.lerp(new Vector3f(brighter(color.x), brighter(color.y), brighter(color.z)), gamma).lerp(new Vector3f(0.75F), 0.04F);
                color.max(new Vector3f(scene.isComplete() ? NIGHT_VISION : 0)).min(new Vector3f(1)).mul(255);
                pixels.setPixelRGBA(block, sky, 0xFF000000 | (int) color.z << 16 | (int) color.y << 8 | (int) color.x);
            }
        }
        texture.upload();
    }

    private static float brighter(float value) {
        float dark = 1 - value;
        return 1 - dark * dark * dark * dark;
    }

    private static Air air(Scene scene, Vec3 eye) {
        BlockPos pos = BlockPos.containing(eye);
        Section section = scene.groups.get(0).sections.get(SectionPos.asLong(pos));
        if (section == null) {
            return new Air(Vec3.ZERO, Vec3.ZERO, (float) CameraWatch.SIGHT);
        }
        Biome biome = section.blocks.getNoiseBiome((pos.getX() & 15) >> 2, (pos.getY() & 15) >> 2, (pos.getZ() & 15) >> 2).value();
        float brightness = Math.clamp(sunHeight(scene) * 2 + 0.5F, 0, 1);
        if (section.block(pos).getFluidState().is(FluidTags.WATER)) {
            Vec3 water = Vec3.fromRGB24(biome.getWaterFogColor());
            return new Air(water, water, WATER_SIGHT);
        }
        if (scene.dimension.hasSkyLight() && !isUnderSky(scene.groups.get(0), pos)) {
            return new Air(Vec3.ZERO, Vec3.ZERO, (float) CameraWatch.SIGHT); // In a cave, what is far away is dark.
        }
        Vec3 fog = scene.effects.getBrightnessDependentFogColor(Vec3.fromRGB24(biome.getFogColor()), brightness);
        if (scene.effects.skyType() != DimensionSpecialEffects.SkyType.NORMAL) {
            return new Air(fog, scene.effects.skyType() == DimensionSpecialEffects.SkyType.END ? fog.scale(0.15) : fog, (float) CameraWatch.SIGHT);
        }
        return new Air(dull(Vec3.fromRGB24(biome.getSkyColor()).scale(brightness), scene), dull(fog, scene), (float) CameraWatch.SIGHT);
    }

    /** From within a block, which is dark itself, what counts is what is around it. */
    private static boolean isUnderSky(SceneGroup world, BlockPos pos) {
        return LightTexture.sky(world.light(pos)) > 0 || world.sections.get(SectionPos.asLong(pos)).block(pos).canOcclude()
                && Direction.stream().anyMatch(side -> LightTexture.sky(world.light(pos.relative(side))) > 0);
    }

    /** What rain and thunder make of a color. */
    private static Vec3 dull(Vec3 color, Scene scene) {
        double gray = (color.x * 0.3 + color.y * 0.59 + color.z * 0.11) * 0.6;
        Vec3 rainy = color.lerp(new Vec3(gray, gray, gray), scene.rain * 0.75);
        return rainy.scale(1 - scene.thunder * 0.5);
    }

    // The sky

    private static void sky(Scene scene, Air air) {
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.disableBlend();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder dome = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (int ring = 0; ring + 1 < SKY_HEIGHTS.length; ring++) {
            for (int side = 0; side < SKY_SIDES; side++) {
                skyCorner(dome, air, ring, side);
                skyCorner(dome, air, ring, side + 1);
                skyCorner(dome, air, ring + 1, side + 1);
                skyCorner(dome, air, ring + 1, side);
            }
        }
        BufferUploader.drawWithShader(dome.buildOrThrow());
        if (scene.effects.skyType() == DimensionSpecialEffects.SkyType.NORMAL && air.sky != air.fog && air.sight > WATER_SIGHT) {
            float clear = 1 - scene.rain;
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE,
                    GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
            Matrix4f turned = new Matrix4f().rotateY(-Mth.HALF_PI).rotateX(scene.dimension.timeOfDay(scene.dayTime) * Mth.TWO_PI);
            float night = Math.clamp(0.75F - sunHeight(scene) * 2, 0, 1);
            if (night > 0 && clear > 0) {
                stars(turned, night * night * 0.5F * clear);
            }
            RenderSystem.setShaderColor(1, 1, 1, clear);
            disk(turned, SUN, 30, SKY_DISTANCE, 0, 0, 1, 1);
            int phase = scene.dimension.moonPhase(scene.dayTime);
            disk(turned, MOON, 20, -SKY_DISTANCE, phase % 4 / 4F, phase / 4 / 2F, (phase % 4 + 1) / 4F, (phase / 4 + 1) / 2F);
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
        }
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }

    private static void skyCorner(BufferBuilder dome, Air air, int ring, int side) {
        double height = Math.toRadians(SKY_HEIGHTS[ring]);
        double around = Math.PI * 2 * side / SKY_SIDES;
        Vec3 color = air.fog.lerp(air.sky, SKY_SHARE[ring]);
        dome.addVertex((float) (Math.cos(height) * Math.cos(around) * SKY_DISTANCE), (float) (Math.sin(height) * SKY_DISTANCE),
                (float) (Math.cos(height) * Math.sin(around) * SKY_DISTANCE)).setColor((float) color.x, (float) color.y, (float) color.z, 1F);
    }

    private static void disk(Matrix4f turned, ResourceLocation texture, float size, float y, float left, float top, float right, float bottom) {
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, texture);
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        buffer.addVertex(turned, -size, y, -size).setUv(left, top);
        buffer.addVertex(turned, size, y, -size).setUv(right, top);
        buffer.addVertex(turned, size, y, size).setUv(right, bottom);
        buffer.addVertex(turned, -size, y, size).setUv(left, bottom);
        BufferUploader.drawWithShader(buffer.buildOrThrow());
    }

    private static void stars(Matrix4f turned, float brightness) {
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        RandomSource random = RandomSource.create(10842);
        for (int i = 0; i < STARS; i++) {
            Vector3f middle = new Vector3f(random.nextFloat() * 2 - 1, random.nextFloat() * 2 - 1, random.nextFloat() * 2 - 1).normalize(SKY_DISTANCE);
            float size = 0.15F + random.nextFloat() * 0.15F;
            Vector3f right = new Vector3f(middle).cross(0.3F, 1, 0.2F).normalize(size);
            Vector3f up = new Vector3f(right).cross(middle).normalize(size);
            for (int corner = 0; corner < 4; corner++) {
                float across = corner == 0 || corner == 3 ? -1 : 1;
                float along = corner < 2 ? -1 : 1;
                buffer.addVertex(turned, middle.x + right.x * across + up.x * along, middle.y + right.y * across + up.y * along,
                        middle.z + right.z * across + up.z * along).setColor(1, 1, 1, brightness);
            }
        }
        BufferUploader.drawWithShader(buffer.buildOrThrow());
    }
}
