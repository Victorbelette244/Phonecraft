package com.phonecraft.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.util.function.DoubleUnaryOperator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Quaternionf;
import org.joml.Vector2d;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

/**
 * A device as a solid model in front of the player, which turns a little to the mouse, with its interface on its display. Up is
 * positive, and (0, 0, 0) is the middle of the model.
 */
public final class ModelView {
    /** How it faces the player while the mouse is in the middle, and how much further it turns to the edges. In degrees. */
    private static final float YAW = -5;
    private static final float PITCH = 3;
    private static final float MORE_YAW = 14;
    private static final float MORE_PITCH = 6;
    /** How long it takes to follow most of the way to the mouse. */
    private static final float FOLLOW_MILLIS = 90;
    /** How far away it is seen from, compared to its longest side. */
    private static final float DISTANCE = 5;
    /** The part of the window that it may fill, and the space around it in the picture, compared to its longest side. */
    private static final float ROOM = 0.95F;
    private static final float AROUND = 0.12F;
    /** Everything is drawn larger and then made smaller, for smooth edges. A very fine window does not need that. */
    private static final int SMOOTHING = 2;
    private static final int FINE_WINDOW = 1600;
    private static final int MAX_DISPLAY_SCALE = 8;
    /** Where the light comes from, and how bright a side is that gets none. */
    private static final Vector3f LIGHT = new Vector3f(-0.35F, 0.55F, 0.76F).normalize();
    private static final float DARKEST = 0.45F;
    private static final float LIGHT_POWER = 0.7F;

    /** What is shown. All lengths are in units of the interface. */
    public interface Model {
        /** Of the whole device, the way it is seen. */
        float width();

        float height();

        /** How far the display, which is in the middle, is in front of the middle of the device. */
        float front();

        /** How far the middle of the display is above the middle of the device. */
        default float rise() {
            return 0;
        }

        int displayWidth();

        int displayHeight();

        void addFaces(Faces faces);
    }

    /** Draws an interface from (0, 0), with the mouse in the same coordinates. */
    public interface Display {
        void draw(GuiGraphics graphics, int mouseX, int mouseY, PhoneUi.Clip clip);
    }

    /** How a device is off from its place: on the screen, in degrees where the turn is clockwise, and in size. */
    public record Offset(float x, float y, float yaw, float pitch, float turn, float size) {}

    /** Collects the faces of a model, all with textures of blocks and items. */
    public static final class Faces {
        private final Matrix4f pose;
        private final Quaternionf facing;
        private final BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);

        private Faces(Matrix4f pose, Quaternionf facing) {
            this.pose = pose;
            this.facing = facing;
        }

        /**
         * Adds faces of a model that is measured in sixteenths of a block. It is turned and placed, after something may have
         * changed how high each point is.
         */
        public void add(Iterable<BakedQuad> quads, Matrix4f place, Quaternionf turn, DoubleUnaryOperator height) {
            Matrix4f placed = new Matrix4f(pose).mul(place);
            Quaternionf turned = new Quaternionf(facing).mul(turn);
            for (BakedQuad quad : quads) {
                float light = Math.min(1, DARKEST + LIGHT_POWER * Math.max(0, turned.transform(quad.getDirection().step()).dot(LIGHT)));
                int[] data = quad.getVertices();
                for (int i = 0; i < data.length; i += IQuadTransformer.STRIDE) {
                    int color = data[i + IQuadTransformer.COLOR];
                    buffer.addVertex(placed, sixteenths(data[i + IQuadTransformer.POSITION]),
                                    (float) height.applyAsDouble(sixteenths(data[i + IQuadTransformer.POSITION + 1])),
                                    sixteenths(data[i + IQuadTransformer.POSITION + 2]))
                            .setUv(Float.intBitsToFloat(data[i + IQuadTransformer.UV0]), Float.intBitsToFloat(data[i + IQuadTransformer.UV0 + 1]))
                            .setColor((color & 0xFF) / 255F * light, (color >> 8 & 0xFF) / 255F * light, (color >> 16 & 0xFF) / 255F * light, 1);
                }
            }
        }

        private static float sixteenths(int position) {
            return Float.intBitsToFloat(position) * 16;
        }
    }

    /** The interface, flat. */
    private RenderTarget display;
    /** The whole device as it is seen. */
    private RenderTarget picture;
    private float yaw = YAW;
    private float pitch = PITCH;
    private long lastFrame;
    /** From units of the display, starting in its middle with up being positive, to the picture. Null before the first one. */
    private Matrix4f shown;
    /** Where the middle of the picture is on the screen, and half its size there. */
    private float middleX;
    private float middleY;
    private float reachX;
    private float reachY;
    private int displayWidth;
    private int displayHeight;

    /** Draws it in the middle of the window above some space, not larger than a number of pixels of the screen per unit. */
    public void render(GuiGraphics graphics, Model model, Offset offset, float maxScale, int spaceBelow, int mouseX, int mouseY, Display content) {
        render(graphics, model, offset, maxScale, spaceBelow, mouseX, mouseY, false, content);
    }

    /** Where the interface draws nothing, the display can also be a hole through the device. */
    void render(GuiGraphics graphics, Model model, Offset offset, float maxScale, int spaceBelow, int mouseX, int mouseY, boolean seeThrough, Display content) {
        Minecraft minecraft = Minecraft.getInstance();
        int width = graphics.guiWidth();
        int height = graphics.guiHeight() - spaceBelow;
        follow((mouseX - width / 2F) / (width / 2F), (mouseY - height / 2F) / (height / 2F));
        displayWidth = model.displayWidth();
        displayHeight = model.displayHeight();
        float scale = Math.min(maxScale, ROOM * Math.min(width / model.width(), height / model.height()));
        float longest = Math.max(model.width(), model.height()) * scale;
        float distance = longest * DISTANCE;
        // While it is being turned on its side, it needs as much space in both directions.
        reachX = ((offset.turn == 0 ? model.width() * scale : longest) + longest * AROUND) / 2;
        reachY = ((offset.turn == 0 ? model.height() * scale : longest) + longest * AROUND) / 2;
        middleX = width / 2F + offset.x;
        middleY = height / 2F + offset.y;
        Quaternionf facing = new Quaternionf()
                .rotateX((pitch + offset.pitch) * Mth.DEG_TO_RAD)
                .rotateY((yaw + offset.yaw) * Mth.DEG_TO_RAD)
                .rotateZ(-offset.turn * Mth.DEG_TO_RAD);
        Matrix4f seen = new Matrix4f().setPerspective(2 * (float) Math.atan(reachY / distance), reachX / reachY, distance / 4, distance * 2);
        Matrix4f held = new Matrix4f().translate(0, 0, -distance).rotate(facing).scale(scale * offset.size);
        Matrix4f front = new Matrix4f(held).translate(0, model.rise(), model.front());
        shown = new Matrix4f(seen).mul(front);

        graphics.flush();
        double pixels = minecraft.getWindow().getGuiScale() * (minecraft.getWindow().getHeight() > FINE_WINDOW ? 1 : SMOOTHING);
        int displayScale = Math.clamp((int) Math.ceil(scale * pixels), 1, MAX_DISPLAY_SCALE);
        display = fit(display, displayWidth * displayScale, displayHeight * displayScale);
        Vector2d mouse = unit(mouseX, mouseY);
        FlatPicture.draw(display, displayScale, seeThrough, (flat, clip) -> content.draw(flat, (int) Math.floor(mouse.x), (int) Math.floor(mouse.y), clip));

        picture = fit(picture, pixels(2 * reachX * pixels), pixels(2 * reachY * pixels));
        picture.clear(Minecraft.ON_OSX);
        picture.bindWrite(true);
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(seen, VertexSorting.DISTANCE_TO_ORIGIN);
        Matrix4fStack view = RenderSystem.getModelViewStack();
        view.pushMatrix();
        view.identity();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(true);
        RenderSystem.disableCull();
        RenderSystem.disableBlend();
        Faces faces = new Faces(held, facing);
        model.addFaces(faces);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, InventoryMenu.BLOCK_ATLAS);
        draw(faces.buffer);
        if (seeThrough) {
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ZERO);
            drawHole(front, displayWidth / 2F, displayHeight / 2F);
            blendDarkened();
        }
        drawPicture(front, display, displayWidth / 2F, displayHeight / 2F);
        view.popMatrix();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.restoreProjectionMatrix();
        minecraft.getMainRenderTarget().bindWrite(true);

        RenderSystem.disableDepthTest();
        RenderSystem.enableBlend();
        blendDarkened();
        drawPicture(new Matrix4f(graphics.pose().last().pose()).translate(middleX, middleY, 0).scale(1, -1, 1), picture, reachX, reachY);
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();
    }

    /** Turns it to the mouse, whose place goes from -1 to 1. */
    private void follow(float x, float y) {
        long now = System.nanoTime();
        float part = lastFrame == 0 ? 1 : 1 - (float) Math.exp(-(now - lastFrame) / 1e6F / FOLLOW_MILLIS);
        lastFrame = now;
        yaw += (YAW + MORE_YAW * Mth.clamp(x, -1, 1) - yaw) * part;
        pitch += (PITCH + MORE_PITCH * Mth.clamp(y, -1, 1) - pitch) * part;
    }

    private static int pixels(double length) {
        return Math.min((int) Math.ceil(length), RenderSystem.maxSupportedTextureSize());
    }

    private static RenderTarget fit(RenderTarget target, int width, int height) {
        if (target != null && target.width == width && target.height == height) {
            return target;
        }
        if (target != null) {
            target.destroyBuffers();
        }
        RenderTarget made = new TextureTarget(width, height, true, Minecraft.ON_OSX);
        made.setFilterMode(GL11.GL_LINEAR);
        made.setClearColor(0, 0, 0, 0);
        return made;
    }

    /** For pictures whose colors are already darker by as much as they are see-through, such as at smooth edges. */
    private static void blendDarkened() {
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
    }

    private static void drawHole(Matrix4f pose, float x, float y) {
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        buffer.addVertex(pose, -x, -y, 0).setColor(-1);
        buffer.addVertex(pose, x, -y, 0).setColor(-1);
        buffer.addVertex(pose, x, y, 0).setColor(-1);
        buffer.addVertex(pose, -x, y, 0).setColor(-1);
        draw(buffer);
    }

    /** Draws what is on a target around the middle, reaching this far to each side. */
    private static void drawPicture(Matrix4f pose, RenderTarget picture, float x, float y) {
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, picture.getColorTextureId());
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        buffer.addVertex(pose, -x, -y, 0).setUv(0, 0);
        buffer.addVertex(pose, x, -y, 0).setUv(1, 0);
        buffer.addVertex(pose, x, y, 0).setUv(1, 1);
        buffer.addVertex(pose, -x, y, 0).setUv(0, 1);
        draw(buffer);
    }

    private static void draw(BufferBuilder buffer) {
        MeshData mesh = buffer.build();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }
    }

    /** Which place of the display is under a place on the screen. */
    public Vector2d unit(double x, double y) {
        if (shown == null) {
            return new Vector2d(PhoneUi.NOWHERE);
        }
        float pictureX = (float) (x - middleX) / reachX;
        float pictureY = (float) (middleY - y) / reachY;
        Matrix4f back = new Matrix4f(shown).invert();
        Vector3f near = back.transformProject(new Vector3f(pictureX, pictureY, -1));
        Vector3f far = back.transformProject(new Vector3f(pictureX, pictureY, 1));
        // Where the line of sight meets the display.
        near.lerp(far, near.z / (near.z - far.z));
        return new Vector2d(near.x + displayWidth / 2.0, displayHeight / 2.0 - near.y);
    }

    /** The other way around: where on the screen a place of the display is. */
    Vector2d onScreen(double x, double y) {
        Vector3f place = shown.transformProject(new Vector3f((float) (x - displayWidth / 2.0), (float) (displayHeight / 2.0 - y), 0));
        return new Vector2d(middleX + place.x * reachX, middleY - place.y * reachY);
    }

    public void close() {
        for (RenderTarget target : new RenderTarget[] {display, picture}) {
            if (target != null) {
                target.destroyBuffers();
            }
        }
        display = null;
        picture = null;
    }
}
