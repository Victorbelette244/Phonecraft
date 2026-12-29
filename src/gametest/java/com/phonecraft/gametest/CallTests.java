package com.phonecraft.gametest;

import com.phonecraft.PhoneCraft;
import com.phonecraft.call.VoiceCleaner;
import com.phonecraft.call.VoiceCodec;
import com.phonecraft.data.CallLog;
import com.phonecraft.data.CallLog.Entry;
import com.phonecraft.data.PhoneMessage;
import com.phonecraft.data.PhoneStorage;
import com.phonecraft.data.VoiceNote;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(PhoneCraft.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CallTests {
    private CallTests() {}

    /** Something like a voice: a few tones that get louder and softer. */
    private static short[] voice(int frame, double loudness) {
        short[] samples = new short[VoiceCodec.FRAME];
        for (int i = 0; i < samples.length; i++) {
            double time = (frame * VoiceCodec.FRAME + i) / (double) VoiceCodec.SAMPLE_RATE;
            double sound = Math.sin(time * 1300) + 0.5 * Math.sin(time * 4400) + 0.25 * Math.sin(time * 15000);
            samples[i] = (short) (sound * loudness * (0.6 + 0.4 * Math.sin(time * 20)));
        }
        return samples;
    }

    @GameTest(template = "empty")
    public static void aVoiceSurvivesTheTrip(GameTestHelper helper) {
        VoiceCodec codec = new VoiceCodec();
        double signal = 0;
        double noise = 0;
        for (int frame = 0; frame < 50; frame++) {
            short[] sent = voice(frame, 8000);
            byte[] packet = codec.encode(sent);
            helper.assertTrue(packet.length == VoiceCodec.PACKET, "wrong size");
            short[] heard = VoiceCodec.decode(packet);
            for (int i = 0; i < sent.length && frame > 2; i++) {
                signal += sent[i] * (double) sent[i];
                noise += Math.pow(sent[i] - heard[i], 2);
            }
        }
        double decibels = 10 * Math.log10(signal / noise);
        helper.assertTrue(decibels > 20, "too much noise: " + decibels);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void brokenVoicesAreRefused(GameTestHelper helper) {
        helper.assertTrue(VoiceCodec.decode(new byte[0]) == null, "nothing");
        byte[] packet = new VoiceCodec().encode(voice(0, 32767));
        packet[2] = 89;
        helper.assertTrue(VoiceCodec.decode(packet) == null, "a step that does not exist");
        packet[2] = -1;
        helper.assertTrue(VoiceCodec.decode(packet) == null, "a negative step");
        new Random(1).nextBytes(packet);
        packet[2] = 88;
        helper.assertTrue(VoiceCodec.decode(packet).length == VoiceCodec.FRAME, "noise is still sound");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void quietVoicesGetLouderAndSilenceIsNotSent(GameTestHelper helper) {
        VoiceCleaner cleaner = new VoiceCleaner();
        Random random = new Random(1);
        short[] hiss = new short[VoiceCodec.FRAME];
        boolean sent = true;
        for (int frame = 0; frame < 100; frame++) {
            for (int i = 0; i < hiss.length; i++) {
                hiss[i] = (short) (random.nextGaussian() * 60);
            }
            sent = cleaner.clean(hiss);
        }
        helper.assertTrue(!sent, "sends hiss");
        int loudest = 0;
        for (int frame = 0; frame < 100; frame++) {
            short[] quiet = voice(frame, 700);
            helper.assertTrue(cleaner.clean(quiet), "a quiet voice is not sent");
            for (int i = 0; i < quiet.length && frame >= 80; i++) {
                loudest = Math.max(loudest, Math.abs(quiet[i]));
            }
        }
        helper.assertTrue(loudest > 5000 && loudest < 32767, "wrong loudness: " + loudest);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theLogKeepsTheLastCalls(GameTestHelper helper) {
        CallLog log = new CallLog();
        for (int i = 0; i < CallLog.MAX_ENTRIES + 5; i++) {
            log.add("2000001", new Entry("2000002", true, i % 2 == 0, i % 3, i, false));
        }
        log.add("2000003", new Entry("2000001", false, false, 0, 7, true));
        CallLog loaded = CallLog.load(log.save(new CompoundTag(), helper.getLevel().registryAccess()), helper.getLevel().registryAccess());
        helper.assertTrue(loaded.calls("2000001").equals(log.calls("2000001")) && loaded.calls("2000003").size() == 1, "not the same after loading");
        helper.assertTrue(loaded.calls("2000001").size() == CallLog.MAX_ENTRIES, "wrong length");
        helper.assertTrue(loaded.calls("2000001").getFirst().time() == CallLog.MAX_ENTRIES + 4, "the last is not first");
        loaded.markSeen("2000001");
        helper.assertTrue(loaded.calls("2000001").stream().allMatch(Entry::seen), "still new");
        loaded.clear("2000001");
        helper.assertTrue(loaded.calls("2000001").isEmpty(), "not cleared");
        helper.succeed();
    }

    private static byte[] recording(int frames) {
        VoiceCodec codec = new VoiceCodec();
        ByteArrayOutputStream sound = new ByteArrayOutputStream();
        for (int frame = 0; frame < frames; frame++) {
            sound.writeBytes(codec.encode(voice(frame, frame < frames / 2 ? 1000 : 10000)));
        }
        return sound.toByteArray();
    }

    @GameTest(template = "empty")
    public static void voiceMessagesAreMeasured(GameTestHelper helper) {
        UUID id = UUID.randomUUID();
        VoiceNote note = VoiceNote.of(id, recording(100));
        helper.assertTrue(note.frames() == 100 && note.seconds() == 4 && note.bars().length() == VoiceNote.BARS, "wrong: " + note);
        helper.assertTrue(note.bar(3) < 0.3F && note.bar(20) > 0.7F, "bars do not follow the sound: " + note);
        helper.assertTrue(!VoiceNote.of(id, recording(VoiceNote.MIN_FRAMES)).bars().contains("0"), "a short one has holes");
        helper.assertTrue(VoiceNote.of(id, recording(VoiceNote.MAX_FRAMES)) != null, "a whole minute is refused");
        helper.assertTrue(VoiceNote.of(id, recording(VoiceNote.MAX_FRAMES + 1)) == null, "too long");
        helper.assertTrue(VoiceNote.of(id, recording(VoiceNote.MIN_FRAMES - 1)) == null, "too short");
        byte[] broken = recording(20);
        broken[VoiceCodec.PACKET + 2] = 100;
        helper.assertTrue(VoiceNote.of(id, broken) == null && VoiceNote.of(id, new byte[7000]) == null, "takes what is no sound");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void voiceMessagesAreOnlyForTheConversation(GameTestHelper helper) {
        PhoneStorage storage = new PhoneStorage();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        storage.addMessage("222", new PhoneMessage("111", "", Optional.empty(), Optional.of(VoiceNote.of(first, recording(30))), 0, 1));
        String group = storage.createGroup("Miners", List.of("111", "222"), 10);
        storage.addMessage(group, new PhoneMessage("111", "", Optional.empty(), Optional.of(VoiceNote.of(second, recording(30))), 0, 20));
        storage.addMember(group, "333", 30);
        PhoneStorage loaded = PhoneStorage.load(storage.save(new CompoundTag(), helper.getLevel().registryAccess()), helper.getLevel().registryAccess());
        helper.assertTrue(loaded.thread("222", "111").equals(storage.thread("222", "111")), "not saved whole");
        helper.assertTrue(loaded.canHear("222", first) && loaded.canHear("111", first) && loaded.canHear("222", second), "they can not hear it");
        helper.assertTrue(!loaded.canHear("333", first) && !loaded.canHear("333", second), "someone else hears it");
        loaded.removeMember(group, "111");
        loaded.removeMember(group, "222");
        helper.assertTrue(loaded.removeMember(group, "333").equals(List.of(second)), "its file stays");
        helper.succeed();
    }
}
