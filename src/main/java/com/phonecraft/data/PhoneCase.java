package com.phonecraft.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.Arrays;
import net.minecraft.network.VarInt;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;

/**
 * The case around a phone or tablet: a color, a pattern in a second one, and on top of that what its owner drew. A drawing
 * has one character per pixel, row by row: a hexadecimal digit for a color of the palette, or a space where it is empty.
 */
public record PhoneCase(boolean on, int color, int pattern, int patternColor, String drawing) {
    /** The pixels on the back of a phone and of a tablet, seen from behind, and on each side of a camera. */
    public enum Back {
        PHONE(10, 20), TABLET(20, 14), CAMERA(14, 8);

        public final int width;
        public final int height;

        Back(int width, int height) {
            this.width = width;
            this.height = height;
        }

        public int pixels() {
            return width * height;
        }
    }

    public static final int[] PALETTE = {0x14161B, 0x5C667C, 0xB7BFD4, 0xFFFFFF, 0x7A3E2B, 0xC9404F, 0xF08A4A, 0xFFE26B,
            0x2F7A35, 0x66C84E, 0x2FA7A0, 0x8CC4FF, 0x3D6FB4, 0x7E57C2, 0xD85C9E, 0xFFC2D6};
    public static final char EMPTY = ' ';
    public static final PhoneCase NONE = new PhoneCase(false, 0xC9404F, 0, 0xFFFFFF, "");

    private static final int MAX_DRAWING = Back.TABLET.pixels();
    private static final StreamCodec<ByteBuf, String> DRAWING = ByteBufCodecs.stringUtf8(MAX_DRAWING);

    public static final Codec<PhoneCase> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.BOOL.optionalFieldOf("on", false).forGetter(PhoneCase::on),
            Codec.INT.optionalFieldOf("color", NONE.color).forGetter(PhoneCase::color),
            Codec.INT.optionalFieldOf("pattern", 0).forGetter(PhoneCase::pattern),
            Codec.INT.optionalFieldOf("pattern_color", NONE.patternColor).forGetter(PhoneCase::patternColor),
            Codec.STRING.optionalFieldOf("drawing", "").forGetter(PhoneCase::drawing)
    ).apply(instance, PhoneCase::new));

    public static final StreamCodec<ByteBuf, PhoneCase> STREAM_CODEC = StreamCodec.of((buffer, phoneCase) -> {
        buffer.writeBoolean(phoneCase.on);
        VarInt.write(buffer, phoneCase.color);
        VarInt.write(buffer, phoneCase.pattern);
        VarInt.write(buffer, phoneCase.patternColor);
        DRAWING.encode(buffer, phoneCase.drawing);
    }, buffer -> new PhoneCase(buffer.readBoolean(), VarInt.read(buffer), VarInt.read(buffer), VarInt.read(buffer), DRAWING.decode(buffer)));

    /** Corrects everything, because values arrive from other people's clients and from save files. */
    public PhoneCase {
        color &= 0xFFFFFF;
        patternColor &= 0xFFFFFF;
        pattern = Mth.clamp(pattern, 0, CasePattern.values().length - 1);
        if (!isDrawing(drawing)) {
            drawing = "";
        }
    }

    private static boolean isDrawing(String drawing) {
        return Arrays.stream(Back.values()).anyMatch(back -> drawing.length() == back.pixels()) && !drawing.isBlank()
                && drawing.chars().allMatch(pixel -> pixel == EMPTY || pixel >= '0' && pixel <= '9' || pixel >= 'a' && pixel <= 'f');
    }

    /** The color of a pixel of the back, as 0xRRGGBB. */
    public int colorAt(Back back, int x, int y) {
        char drawn = drawing.length() == back.pixels() ? drawing.charAt(y * back.width + x) : EMPTY;
        if (drawn != EMPTY) {
            return PALETTE[Character.digit(drawn, 16)];
        }
        return CasePattern.values()[pattern].covers(x, y, back.width, back.height) ? patternColor : color;
    }

    public PhoneCase withOn(boolean value) {
        return new PhoneCase(value, color, pattern, patternColor, drawing);
    }

    public PhoneCase withColor(int value) {
        return new PhoneCase(on, value, pattern, patternColor, drawing);
    }

    public PhoneCase withPattern(int value) {
        return new PhoneCase(on, color, value, patternColor, drawing);
    }

    public PhoneCase withPatternColor(int value) {
        return new PhoneCase(on, color, pattern, value, drawing);
    }

    public PhoneCase withDrawing(String value) {
        return new PhoneCase(on, color, pattern, patternColor, value);
    }
}
