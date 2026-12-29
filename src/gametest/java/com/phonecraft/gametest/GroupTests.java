package com.phonecraft.gametest;

import com.phonecraft.PhoneCraft;
import com.phonecraft.data.Conversation;
import com.phonecraft.data.Group;
import com.phonecraft.data.PhoneMessage;
import com.phonecraft.data.PhoneMessage.GroupEvent;
import com.phonecraft.data.PhoneStorage;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(PhoneCraft.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GroupTests {
    private static final String A = "2000001";
    private static final String B = "2000002";
    private static final String C = "2000003";

    private static PhoneMessage text(String from, String text, UUID photo, long at) {
        return new PhoneMessage(from, text, Optional.ofNullable(photo), Optional.empty(), 0, at);
    }

    @GameTest(template = "empty")
    public static void everyoneInAGroupGetsItsTexts(GameTestHelper helper) {
        PhoneStorage storage = new PhoneStorage();
        String id = storage.createGroup("Miners", List.of(A, B), 10);
        storage.addMessage(id, PhoneMessage.event(GroupEvent.CREATED, A, 0, 10));
        helper.assertTrue(storage.conversations(B).size() == 1 && storage.conversations(B).getFirst().unread() == 0, "an event counts as unread");
        UUID photo = UUID.randomUUID();
        storage.addMessage(id, text(A, "hi", photo, 20));
        Conversation seen = storage.conversations(B).getFirst();
        helper.assertTrue(seen.peer().equals(id) && seen.name().equals("Miners") && seen.unread() == 1, "B sees " + seen);
        helper.assertTrue(storage.conversations(A).getFirst().unread() == 0, "own text is unread");
        helper.assertTrue(storage.canSee(B, photo) && !storage.canSee(C, photo), "who sees the photo");
        helper.assertTrue(storage.thread(C, id).isEmpty(), "C reads a group it is not in");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void newMembersSeeNoOlderTexts(GameTestHelper helper) {
        PhoneStorage storage = new PhoneStorage();
        String id = storage.createGroup("Miners", List.of(A, B), 10);
        UUID photo = UUID.randomUUID();
        storage.addMessage(id, text(A, "secret", photo, 20));
        storage.addMember(id, C, 30);
        storage.addMessage(id, text(B, "welcome", null, 40));
        helper.assertTrue(storage.thread(C, id).stream().map(PhoneMessage::text).toList().equals(List.of("welcome")), "older texts show");
        helper.assertTrue(!storage.canSee(C, photo) && storage.thread(A, id).size() == 2, "older photo shows");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void leavingAGroup(GameTestHelper helper) {
        PhoneStorage storage = new PhoneStorage();
        String id = storage.createGroup("Miners", List.of(A, B), 10);
        UUID photo = UUID.randomUUID();
        storage.addMessage(id, text(A, "", photo, 20));
        helper.assertTrue(storage.removeMember(id, A).isEmpty(), "photos dropped too early");
        helper.assertTrue(storage.conversations(A).isEmpty() && storage.thread(A, id).isEmpty(), "A still sees it");
        helper.assertTrue(storage.group(id).filter(group -> group.isOwner(B)).isPresent(), "B is not the owner now");
        helper.assertTrue(storage.removeMember(id, B).equals(List.of(photo)) && storage.group(id).isEmpty(), "an empty group stays");
        helper.assertTrue(!storage.isPhotoUsed(photo), "its photo stays");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void groupsAreSaved(GameTestHelper helper) {
        PhoneStorage storage = new PhoneStorage();
        String id = storage.createGroup("Miners", List.of(A, B), 10);
        storage.addMessage(id, text(A, "hi", null, 20));
        storage.addMessage(B, text(A, "just you", null, 30));
        CompoundTag tag = storage.save(new CompoundTag(), helper.getLevel().registryAccess());
        PhoneStorage read = PhoneStorage.load(tag, helper.getLevel().registryAccess());
        helper.assertTrue(read.conversations(B).equals(storage.conversations(B)) && read.conversations(B).size() == 2, "changed by saving");
        helper.assertTrue(!read.createGroup("Other", List.of(A, C), 40).equals(id), "an id was used twice");
        tag.remove("groups");
        tag.remove("groups_made");
        helper.assertTrue(PhoneStorage.load(tag, helper.getLevel().registryAccess()).thread(B, A).size() == 1, "a world from before groups");
        helper.assertTrue(Group.isId(id) && !Group.isId(A), "ids");
        helper.succeed();
    }
}
