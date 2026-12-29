package com.phonecraft.client.game;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.phonecraft.game.Shape;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;

/** A shape on the graphics card. */
final class Mesh implements AutoCloseable {
    private final boolean textured;
    private final VertexBuffer.Usage usage;
    /** Null while there is nothing in it. */
    private VertexBuffer buffer;
    private boolean empty = true;

    Mesh(boolean textured, VertexBuffer.Usage usage) {
        this.textured = textured;
        this.usage = usage;
    }

    void set(Shape shape) {
        empty = shape.corners() == 0;
        if (empty) {
            return;
        }
        BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,
                textured ? DefaultVertexFormat.POSITION_TEX_COLOR : DefaultVertexFormat.POSITION_COLOR);
        float[] data = shape.data();
        int[] colors = shape.colors();
        for (int i = 0; i < shape.corners(); i++) {
            int at = i * Shape.STRIDE;
            builder.addVertex(data[at], data[at + 1], data[at + 2]);
            if (textured) {
                builder.setUv(data[at + 3], data[at + 4]);
            }
            builder.setColor(colors[i]);
        }
        if (buffer == null) {
            buffer = new VertexBuffer(usage);
        }
        buffer.bind();
        buffer.upload(builder.buildOrThrow());
        VertexBuffer.unbind();
    }

    void draw(Matrix4f view, Matrix4f projection) {
        if (!empty) {
            buffer.bind();
            buffer.drawWithShader(view, projection, textured ? GameRenderer.getPositionTexColorShader() : GameRenderer.getPositionColorShader());
            VertexBuffer.unbind();
        }
    }

    /** Everything that is drawn next gets this light. */
    static void light(float red, float green, float blue) {
        RenderSystem.setShaderColor(red, green, blue, 1);
    }

    @Override
    public void close() {
        if (buffer != null) {
            buffer.close();
            buffer = null;
        }
        empty = true;
    }
}
