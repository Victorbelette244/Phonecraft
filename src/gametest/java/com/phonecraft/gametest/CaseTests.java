package com.phonecraft.gametest;

import com.phonecraft.PhoneCraft;
import com.phonecraft.data.CasePattern;
import com.phonecraft.data.PhoneCase;
import com.phonecraft.data.PhoneCase.Back;
import com.phonecraft.data.PhoneSettings;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(PhoneCraft.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CaseTests {
    private CaseTests() {}

    private static String drawing(Back back, int pixel, char color) {
        StringBuilder drawing = new StringBuilder(" ".repeat(back.pixels()));
        drawing.setCharAt(pixel, color);
        return drawing.toString();
    }

    @GameTest(template = "empty")
    public static void casesSurviveSavingAndSending(GameTestHelper helper) {
        PhoneCase phoneCase = new PhoneCase(true, 0x102030, 4, 0xA0B0C0, drawing(Back.TABLET, 21, 'f'));
        PhoneSettings settings = PhoneSettings.DEFAULT.withPhoneCase(phoneCase).withTheme(2);
        helper.assertTrue(settings.phoneCase().equals(phoneCase), "lost with another setting");
        var saved = PhoneSettings.CODEC.encodeStart(NbtOps.INSTANCE, settings).getOrThrow();
        helper.assertTrue(PhoneSettings.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow().equals(settings), "changed by saving");
        ByteBuf buffer = Unpooled.buffer();
        PhoneSettings.STREAM_CODEC.encode(buffer, settings);
        helper.assertTrue(PhoneSettings.STREAM_CODEC.decode(buffer).equals(settings) && !buffer.isReadable(), "changed by sending");
        helper.assertTrue(PhoneSettings.CODEC.parse(NbtOps.INSTANCE, new CompoundTag()).getOrThrow().equals(PhoneSettings.DEFAULT), "older phones do not load");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theDrawingIsOnTopOfThePattern(GameTestHelper helper) {
        PhoneCase phoneCase = new PhoneCase(true, 1, CasePattern.STRIPES.ordinal(), 2, drawing(Back.PHONE, 13, 'a'));
        helper.assertTrue(phoneCase.colorAt(Back.PHONE, 3, 1) == PhoneCase.PALETTE[10], "drawing missing");
        helper.assertTrue(phoneCase.colorAt(Back.PHONE, 4, 1) == 2 && phoneCase.colorAt(Back.PHONE, 4, 2) == 1, "wrong pattern");
        helper.assertTrue(phoneCase.colorAt(Back.TABLET, 13, 0) == 2, "the drawing of a phone on a tablet");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void brokenCasesAreCorrected(GameTestHelper helper) {
        for (String drawing : new String[] {"3", "z".repeat(Back.PHONE.pixels()), " ".repeat(Back.PHONE.pixels())}) {
            helper.assertTrue(new PhoneCase(true, 0, 0, 0, drawing).drawing().isEmpty(), "accepted a drawing of " + drawing.length());
        }
        PhoneCase phoneCase = new PhoneCase(true, 0xFF123456, 99, -1, "");
        helper.assertTrue(phoneCase.color() == 0x123456 && phoneCase.patternColor() == 0xFFFFFF && phoneCase.pattern() == CasePattern.values().length - 1, "not corrected");
        helper.succeed();
    }
}
