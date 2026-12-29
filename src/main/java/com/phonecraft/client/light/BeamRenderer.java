package com.phonecraft.client.light;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.Lighting;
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
import com.mojang.logging.LogUtils;
import com.phonecraft.PhoneCraft;
import com.phonecraft.client.ClientConfig;
import com.phonecraft.client.light.LitBlocks.Lit;
import com.phonecraft.client.light.LitBlocks.Placement;
import com.phonecraft.tv.MovingStructures;
import com.phonecraft.tv.ScreenBlockEntity;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.TheEndPortalBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.common.util.TriState;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;
import org.slf4j.Logger;

/**
 * Adds the light of flashlights to the finished picture of the world, so it works the same with the shaders of the game and with
 * those of a pack. What is near the lights is drawn twice more by ourselves: seen by the player, which gives the color of each
 * surface without any light, and seen by the lamp, which gives the shadows.
 */
final class BeamRenderer {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int SHADOW_SIZE = 1024;
    private static final float NEAR = 0.05F;
    private static final float STRENGTH = 1.5F;
    private static final float NO_FOG = 1.0E6F;
    /** How far the light can be seen through water, lava and powder snow, and by someone who is blind. */
    private static final float WATER_SIGHT = 28;
    private static final float LAVA_SIGHT = 1.5F;
    private static final float SNOW_SIGHT = 2;
    private static final float BLIND_SIGHT = 5;
    private static final float DARKNESS_SIGHT = 18;

    private static ShaderInstance blocksShader;
    private static ShaderInstance beamShader;
    private static ShaderInstance addShader;

    /** What the player sees near the lights, in its own colors. */
    private static TextureTarget surfaces;
    private static TextureTarget shadows;
    private static TextureTarget light;

    private static final Set<EntityType<?>> BROKEN = new HashSet<>();
    private static final Set<BlockEntityType<?>> BROKEN_BLOCKS = new HashSet<>();
    private static boolean drawing;
    private static boolean failed;

    private BeamRenderer() {}

    static void registerShaders(RegisterShadersEvent event) {
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), PhoneCraft.id("flashlight_blocks"), DefaultVertexFormat.BLOCK), shader -> blocksShader = shader);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), PhoneCraft.id("flashlight_beam"), DefaultVertexFormat.POSITION), shader -> beamShader = shader);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), PhoneCraft.id("flashlight_add"), DefaultVertexFormat.POSITION), shader -> addShader = shader);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Names are not things that light falls on. */
    static void onNameTag(RenderNameTagEvent event) {
        if (drawing) {
            event.setCanRender(TriState.FALSE);
        }
    }

    static void render(List<Beam> beams, Camera camera, Matrix4f view, Matrix4f projection, float part) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (beams.isEmpty() || level == null || failed || blocksShader == null || beamShader == null || addShader == null) {
            return;
        }
        RenderTarget main = minecraft.getMainRenderTarget();
        if (surfaces == null || surfaces.width != main.width || surfaces.height != main.height) {
            close();
            surfaces = target(main.width, main.height, true);
            light = target(main.width, main.height, false);
            shadows = target(SHADOW_SIZE, SHADOW_SIZE, true);
            compareDepth(shadows);
        }
        float fogStart = RenderSystem.getShaderFogStart();
        float fogEnd = RenderSystem.getShaderFogEnd();
        FogShape fogShape = RenderSystem.getShaderFogShape();
        minecraft.getProfiler().popPush("phonecraft_flashlights");
        minecraft.gameRenderer.setPanoramicMode(true); // Keeps see-through things from going to other targets.
        RenderSystem.backupProjectionMatrix();
        RenderSystem.getModelViewStack().pushMatrix();
        drawing = true;
        EntityRenderDispatcher entities = minecraft.getEntityRenderDispatcher();
        boolean hitBoxes = entities.shouldRenderHitBoxes();
        entities.setRenderHitBoxes(false);
        entities.setRenderShadow(false);
        try {
            // A shader pack leaves these off, and then not even clearing works.
            RenderSystem.depthMask(true);
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderFogStart(NO_FOG);
            RenderSystem.setShaderFogEnd(NO_FOG * 2);
            RenderSystem.setShaderColor(1, 1, 1, 1);
            draw(level, beams, camera, view, projection, part);
        } catch (RuntimeException e) {
            // Better a dark flashlight than a game that stops.
            failed = true;
            LOGGER.error("Flashlights are off, because drawing them failed", e);
        } finally {
            drawing = false;
            entities.setRenderShadow(minecraft.options.entityShadows().get());
            entities.setRenderHitBoxes(hitBoxes);
            RenderSystem.getModelViewStack().popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
            minecraft.gameRenderer.setPanoramicMode(false);
            RenderSystem.setShaderFogStart(fogStart);
            RenderSystem.setShaderFogEnd(fogEnd);
            RenderSystem.setShaderFogShape(fogShape);
            RenderSystem.setShaderColor(1, 1, 1, 1);
            setupLevelLights(level);
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.disableBlend();
            RenderSystem.blendEquation(GL14.GL_FUNC_ADD);
            RenderSystem.defaultBlendFunc();
            RenderSystem.enableCull();
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(true);
            main.bindWrite(true);
        }
    }

    private static void draw(ClientLevel level, List<Beam> beams, Camera camera, Matrix4f view, Matrix4f projection, float part) {
        Vec3 eye = camera.getPosition();
        List<Lit> sections = LitBlocks.INSTANCE.near(level, beams, part);
        List<Entity> creatures = new ArrayList<>();
        for (Entity entity : level.entitiesForRendering()) {
            Vec3 place = MovingStructures.toWorld(level, entity.position());
            double radius = Math.max(entity.getBbWidth(), entity.getBbHeight()) + 1;
            if (beams.stream().anyMatch(beam -> beam.reaches(place, radius))) {
                creatures.add(entity);
            }
        }
        List<BlockEntity> things = blockEntities(level, beams, sections);

        surfaces.clear(Minecraft.ON_OSX);
        surfaces.bindWrite(true);
        setMatrices(view, projection);
        Vector3f toEye = camera.getLookVector().negate(new Vector3f());
        RenderSystem.setShaderLights(toEye, toEye);
        // A structure is not where its sections are stored, so its distance is checked by the lights alone.
        List<Lit> seen = sections.stream().filter(lit -> beams.stream().anyMatch(beam -> isLit(lit, beam))).toList();
        blocks(seen, eye, view, projection, List.of(RenderType.solid(), RenderType.cutoutMipped(), RenderType.cutout()));
        Entity self = camera.isDetached() ? null : camera.getEntity();
        creatures(level, creatures, self, null, eye, view, projection, part);
        things(things, null, eye, part);
        seeThrough(seen, eye, view, projection);

        light.clear(Minecraft.ON_OSX);
        Matrix4f fromScreen = new Matrix4f(new org.joml.Matrix4d(projection).mul(new org.joml.Matrix4d(view)).invert());
        for (Beam beam : beams) {
            boolean casts = ClientConfig.FLASHLIGHT_SHADOWS.get();
            Matrix4f lampView = new Matrix4f().setLookAlong(vector(beam.direction()), Math.abs(beam.direction().y) > 0.99 ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0));
            float angle = (float) Math.toRadians(beam.outer() + 1.5) * 2;
            Matrix4f lampProjection = new Matrix4f().setPerspective(angle, 1, NEAR, Beam.RANGE + 1);
            if (casts) {
                shadows.clear(Minecraft.ON_OSX);
                shadows.bindWrite(true);
                setMatrices(lampView, lampProjection);
                blocks(sections.stream().filter(lit -> isLit(lit, beam)).toList(), beam.from(), lampView, lampProjection,
                        List.of(RenderType.solid(), RenderType.cutoutMipped(), RenderType.cutout()));
                creatures(level, creatures.stream().filter(entity -> beam.reaches(MovingStructures.toWorld(level, entity.position()), Math.max(entity.getBbWidth(), entity.getBbHeight()) + 1)).toList(),
                        beam.holder(), beam, beam.from(), lampView, lampProjection, part);
                things(things, beam, beam.from(), part);
            }
            Vec3 lamp = beam.from().subtract(eye);
            Matrix4f toShadow = new Matrix4f(lampProjection).mul(lampView).translate(vector(lamp.scale(-1)));
            shine(beam, vector(lamp), fromScreen, toShadow, casts ? 2 * (float) Math.tan(angle / 2) / SHADOW_SIZE : 0, sight(camera));
        }
        add();
    }

    private static boolean isLit(Lit lit, Beam beam) {
        Vec3 middle = lit.placement.toWorld(Vec3.atLowerCornerOf(lit.position.origin()).add(8, 8, 8));
        return beam.reaches(middle, 14 * lit.placement.scale());
    }

    // Blocks

    private static void blocks(List<Lit> sections, Vec3 eye, Matrix4f view, Matrix4f projection, List<RenderType> layers) {
        for (RenderType layer : layers) {
            layer.setupRenderState();
            RenderSystem.disableBlend();
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            blocksShader.safeGetUniform("SeeThrough").set(0);
            blocksShader.safeGetUniform("AlphaCutoff").set(layer == RenderType.solid() ? 0 : layer == RenderType.cutoutMipped() ? 0.5F : 0.1F);
            sections(sections, layer, eye, view, projection);
            layer.clearRenderState();
        }
    }

    /** Only notes where water or glass is in front of what was drawn. */
    private static void seeThrough(List<Lit> sections, Vec3 eye, Matrix4f view, Matrix4f projection) {
        RenderType layer = RenderType.translucent();
        layer.setupRenderState();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.colorMask(false, false, false, true);
        RenderSystem.enableBlend();
        RenderSystem.blendEquation(GL14.GL_MAX);
        blocksShader.safeGetUniform("SeeThrough").set(1);
        blocksShader.safeGetUniform("AlphaCutoff").set(0F);
        sections(sections, layer, eye, view, projection);
        RenderSystem.blendEquation(GL14.GL_FUNC_ADD);
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.depthMask(true);
        layer.clearRenderState();
    }

    private static void sections(List<Lit> sections, RenderType layer, Vec3 eye, Matrix4f view, Matrix4f projection) {
        Placement before = null;
        Vec3 from = eye;
        Frustum frustum = null;
        for (Lit lit : sections) {
            VertexBuffer mesh = lit.meshes.get(layer);
            if (mesh == null) {
                continue;
            }
            if (lit.placement != before) {
                before = lit.placement;
                from = before.toBlocks(eye);
                Matrix4f turned = new Matrix4f(view).rotate(before.rotation()).scale(before.scale());
                frustum = new Frustum(turned, projection);
                frustum.prepare(from.x, from.y, from.z);
                blocksShader.safeGetUniform("Upright").set(before.isWorld() ? 1 : 0);
                blocksShader.setDefaultUniforms(VertexFormat.Mode.QUADS, turned, projection, Minecraft.getInstance().getWindow());
                blocksShader.apply();
            }
            BlockPos corner = lit.position.origin();
            if (!frustum.isVisible(new AABB(corner.getX(), corner.getY(), corner.getZ(), corner.getX() + 16, corner.getY() + 16, corner.getZ() + 16))) {
                continue;
            }
            blocksShader.CHUNK_OFFSET.set((float) (corner.getX() - from.x), (float) (corner.getY() - from.y), (float) (corner.getZ() - from.z));
            blocksShader.CHUNK_OFFSET.upload();
            mesh.bind();
            mesh.draw();
        }
        if (before != null) {
            blocksShader.clear();
            VertexBuffer.unbind();
        }
    }

    // Creatures, and blocks that are drawn like them

    private static void creatures(ClientLevel level, List<Entity> creatures, Entity hidden, Beam beam, Vec3 eye, Matrix4f view, Matrix4f projection, float part) {
        Minecraft minecraft = Minecraft.getInstance();
        EntityRenderDispatcher renderers = minecraft.getEntityRenderDispatcher();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        Frustum frustum = new Frustum(view, projection);
        frustum.prepare(eye.x, eye.y, eye.z);
        for (Entity entity : creatures) {
            if (entity == hidden || BROKEN.contains(entity.getType()) || entity.isInvisible() || entity.isSpectator()) {
                continue;
            }
            float ownPart = level.tickRateManager().isEntityFrozen(entity) ? 1 : part;
            Vec3 stored = new Vec3(Mth.lerp(ownPart, entity.xOld, entity.getX()), Mth.lerp(ownPart, entity.yOld, entity.getY()), Mth.lerp(ownPart, entity.zOld, entity.getZ()));
            Vec3 at = MovingStructures.toWorld(level, stored);
            double radius = Math.max(entity.getBbWidth(), entity.getBbHeight()) + 1;
            if (!frustum.isVisible(AABB.ofSize(at, radius * 2, radius * 2, radius * 2))) {
                continue;
            }
            try {
                renderers.render(entity, at.x - eye.x, at.y - eye.y, at.z - eye.z, Mth.lerp(ownPart, entity.yRotO, entity.getYRot()), ownPart,
                        new PoseStack(), buffers, LightTexture.FULL_BRIGHT);
            } catch (RuntimeException e) {
                BROKEN.add(entity.getType()); // One from another mod that needs to be drawn as part of the world.
            }
        }
        buffers.endBatch();
    }

    private static List<BlockEntity> blockEntities(ClientLevel level, List<Beam> beams, List<Lit> sections) {
        List<BlockEntity> found = new ArrayList<>();
        Set<Long> chunks = new HashSet<>();
        for (Lit lit : sections) {
            if (!lit.placement.isWorld() || !chunks.add(net.minecraft.world.level.ChunkPos.asLong(lit.position.x(), lit.position.z()))) {
                continue;
            }
            LevelChunk chunk = level.getChunkSource().getChunkNow(lit.position.x(), lit.position.z());
            if (chunk == null) {
                continue;
            }
            for (BlockEntity thing : chunk.getBlockEntities().values()) {
                // Televisions shine themselves, and drawing them again would cost a lot.
                if (!(thing instanceof ScreenBlockEntity) && !(thing instanceof BeaconBlockEntity) && !(thing instanceof TheEndPortalBlockEntity)
                        && !BROKEN_BLOCKS.contains(thing.getType()) && beams.stream().anyMatch(beam -> beam.reaches(thing.getBlockPos().getCenter(), 2))) {
                    found.add(thing);
                }
            }
        }
        return found;
    }

    /** With a beam only those in its light. */
    private static void things(List<BlockEntity> things, Beam beam, Vec3 eye, float part) {
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        for (BlockEntity thing : things) {
            if (beam == null || beam.reaches(thing.getBlockPos().getCenter(), 2)) {
                render(thing, eye, part, buffers);
            }
        }
        buffers.endBatch();
    }

    private static <T extends BlockEntity> void render(T thing, Vec3 eye, float part, MultiBufferSource buffers) {
        BlockEntityRenderer<T> renderer = Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(thing);
        if (renderer == null || !thing.hasLevel() || !thing.getType().isValid(thing.getBlockState())) {
            return;
        }
        BlockPos pos = thing.getBlockPos();
        PoseStack poses = new PoseStack();
        poses.translate(pos.getX() - eye.x, pos.getY() - eye.y, pos.getZ() - eye.z);
        try {
            renderer.render(thing, part, poses, buffers, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        } catch (RuntimeException e) {
            BROKEN_BLOCKS.add(thing.getType());
        }
    }

    // Light

    private static void shine(Beam beam, Vector3f lamp, Matrix4f fromScreen, Matrix4f toShadow, float shadowTexel, float sight) {
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        light.bindWrite(true);
        beamShader.setSampler("SceneColor", main.getColorTextureId());
        beamShader.setSampler("SceneDepth", main.getDepthTextureId());
        beamShader.setSampler("SurfaceColor", surfaces.getColorTextureId());
        beamShader.setSampler("SurfaceDepth", surfaces.getDepthTextureId());
        beamShader.setSampler("ShadowDepth", shadows.getDepthTextureId());
        beamShader.safeGetUniform("FromScreen").set(fromScreen);
        beamShader.safeGetUniform("ToShadow").set(toShadow);
        beamShader.safeGetUniform("LampPosition").set(lamp);
        beamShader.safeGetUniform("LampDirection").set(vector(beam.direction()));
        beamShader.safeGetUniform("Cone").set((float) Math.cos(Math.toRadians(beam.inner())), (float) Math.cos(Math.toRadians(beam.outer())));
        beamShader.safeGetUniform("Range").set(Beam.RANGE);
        beamShader.safeGetUniform("Strength").set(STRENGTH);
        beamShader.safeGetUniform("Sight").set(sight);
        beamShader.safeGetUniform("ShadowTexel").set(shadowTexel);
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
        fill(beamShader);
    }

    /** Puts all light on the picture. Together they never get brighter than white. */
    private static void add() {
        Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
        RenderSystem.colorMask(true, true, true, false);
        addShader.setSampler("Light", light.getColorTextureId());
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR);
        fill(addShader);
        RenderSystem.colorMask(true, true, true, true);
    }

    private static void fill(ShaderInstance shader) {
        RenderSystem.enableBlend();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        shader.apply();
        BufferBuilder corners = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        corners.addVertex(-1, -1, 0);
        corners.addVertex(1, -1, 0);
        corners.addVertex(1, 1, 0);
        corners.addVertex(-1, 1, 0);
        BufferUploader.draw(corners.buildOrThrow());
        shader.clear();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
    }

    /** How far one can see through what the camera is in. */
    private static float sight(Camera camera) {
        float sight = switch (camera.getFluidInCamera()) {
            case WATER -> WATER_SIGHT;
            case LAVA -> LAVA_SIGHT;
            case POWDER_SNOW -> SNOW_SIGHT;
            default -> Minecraft.getInstance().options.getEffectiveRenderDistance() * 16;
        };
        if (camera.getEntity() instanceof LivingEntity living) {
            if (living.hasEffect(MobEffects.BLINDNESS)) {
                sight = Math.min(sight, BLIND_SIGHT);
            }
            if (living.hasEffect(MobEffects.DARKNESS)) {
                sight = Math.min(sight, DARKNESS_SIGHT);
            }
        }
        return sight;
    }

    // Small things

    private static Vector3f vector(Vec3 vec) {
        return new Vector3f((float) vec.x, (float) vec.y, (float) vec.z);
    }

    private static void setMatrices(Matrix4f view, Matrix4f projection) {
        RenderSystem.setProjectionMatrix(projection, VertexSorting.DISTANCE_TO_ORIGIN);
        Matrix4fStack views = RenderSystem.getModelViewStack();
        views.set(view);
        RenderSystem.applyModelViewMatrix();
    }

    private static void setupLevelLights(ClientLevel level) {
        if (level.effects().constantAmbientLight()) {
            Lighting.setupNetherLevel();
        } else {
            Lighting.setupLevel();
        }
    }

    private static TextureTarget target(int width, int height, boolean depth) {
        TextureTarget target = new TextureTarget(width, height, depth, Minecraft.ON_OSX);
        target.setClearColor(0, 0, 0, 0);
        return target;
    }

    /** Lets the graphics card say how much of a place is behind the shadow map, with soft edges. */
    private static void compareDepth(TextureTarget target) {
        RenderSystem.bindTexture(target.getDepthTextureId());
        RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL30.GL_COMPARE_REF_TO_TEXTURE);
        RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_FUNC, GL11.GL_LEQUAL);
        RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        RenderSystem.bindTexture(0);
    }

    static void close() {
        for (TextureTarget target : new TextureTarget[] {surfaces, light, shadows}) {
            if (target != null) {
                target.destroyBuffers();
            }
        }
        surfaces = null;
        light = null;
        shadows = null;
    }
}
