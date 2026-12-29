package com.phonecraft.data;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/** Reads and writes the images of photos. */
public final class Jpeg {
    /** The best quality comes first. The others are for pictures that would get too large. */
    private static final float[] QUALITIES = {0.9F, 0.8F, 0.6F, 0.4F, 0.2F, 0.05F};
    private static final String METADATA = "javax_imageio_jpeg_image_1.0";

    private Jpeg() {}

    /** Takes 0xRRGGBB pixels by row. */
    public static byte[] encode(int[] pixels, int width, int height, int maxBytes) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_3BYTE_BGR);
        byte[] bytes = ((DataBufferByte) image.getRaster().getDataBuffer()).getData();
        for (int i = 0; i < pixels.length; i++) {
            bytes[i * 3] = (byte) pixels[i];
            bytes[i * 3 + 1] = (byte) (pixels[i] >> 8);
            bytes[i * 3 + 2] = (byte) (pixels[i] >> 16);
        }
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        try {
            for (float quality : QUALITIES) {
                byte[] encoded = write(writer, image, quality);
                if (encoded.length <= maxBytes) {
                    return encoded;
                }
            }
            throw new IllegalArgumentException("a picture of " + width + " x " + height + " does not fit in " + maxBytes + " bytes");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            writer.dispose();
        }
    }

    private static byte[] write(ImageWriter writer, BufferedImage image, float quality) throws IOException {
        ImageWriteParam settings = writer.getDefaultWriteParam();
        settings.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        settings.setCompressionQuality(quality);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (MemoryCacheImageOutputStream out = new MemoryCacheImageOutputStream(bytes)) {
            writer.setOutput(out);
            writer.write(null, new IIOImage(image, null, fullColor(writer, image, settings)), settings);
        }
        return bytes.toByteArray();
    }

    /** By default, colors get half the resolution of the brightness, which smears the hard edges between blocks. */
    private static IIOMetadata fullColor(ImageWriter writer, BufferedImage image, ImageWriteParam settings) throws IOException {
        IIOMetadata metadata = writer.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(image), settings);
        Node root = metadata.getAsTree(METADATA);
        NodeList channels = ((Element) root).getElementsByTagName("componentSpec");
        for (int i = 0; i < channels.getLength(); i++) {
            ((Element) channels.item(i)).setAttribute("HsamplingFactor", "1");
            ((Element) channels.item(i)).setAttribute("VsamplingFactor", "1");
        }
        metadata.setFromTree(METADATA, root);
        return metadata;
    }

    /** The pixels as 0xRRGGBB by row, or null if they cannot be read. */
    static int[] decode(byte[] jpeg, Photo.Size size) {
        try {
            BufferedImage image = ImageIO.read(new MemoryCacheImageInputStream(new ByteArrayInputStream(jpeg)));
            if (image == null || image.getWidth() != size.width() || image.getHeight() != size.height()) {
                return null;
            }
            int[] pixels = image.getRGB(0, 0, size.width(), size.height(), null, 0, size.width());
            Arrays.setAll(pixels, i -> pixels[i] & 0xFFFFFF);
            return pixels;
        } catch (IOException | RuntimeException e) {
            return null; // Someone else's game may have sent anything.
        }
    }

    /** Finds the size without decoding, or gives null if this is not a JPEG image. */
    static Photo.Size size(byte[] bytes) {
        if (bytes.length < 4 || at(bytes, 0) != 0xFF || at(bytes, 1) != 0xD8) {
            return null;
        }
        int position = 2;
        while (position + 9 <= bytes.length && at(bytes, position) == 0xFF) {
            int marker = at(bytes, position + 1);
            boolean isFrame = marker >= 0xC0 && marker <= 0xC2;
            if (isFrame) {
                Photo.Size size = new Photo.Size(at(bytes, position + 7) << 8 | at(bytes, position + 8), at(bytes, position + 5) << 8 | at(bytes, position + 6));
                return size.width() == 0 || size.height() == 0 ? null : size;
            }
            position += 2 + (at(bytes, position + 2) << 8 | at(bytes, position + 3));
        }
        return null;
    }

    private static int at(byte[] bytes, int index) {
        return bytes[index] & 0xFF;
    }
}
