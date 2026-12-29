package com.phonecraft.gametest;

import com.phonecraft.PhoneCraft;
import com.phonecraft.PhoneItem;
import com.phonecraft.client.Ringtone;
import com.phonecraft.data.Conversation;
import com.phonecraft.data.PhoneCase;
import com.phonecraft.data.PhoneDirectory;
import com.phonecraft.data.PhoneMessage;
import com.phonecraft.data.PhoneSettings;
import com.phonecraft.data.PhoneStorage;
import com.phonecraft.data.Photo;
import com.phonecraft.data.PhotoFiles;
import com.phonecraft.network.PhoneService;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.VarInt;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(PhoneCraft.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PhoneTests {
    private static ItemStack newPhone(GameTestHelper helper, Player holder) {
        ItemStack phone = PhoneCraft.PHONE.get().getDefaultInstance();
        phone.inventoryTick(helper.getLevel(), holder, 0, false);
        return phone;
    }

    @GameTest(template = "empty")
    public static void numbersAreNeverReused(GameTestHelper helper) {
        PhoneDirectory directory = new PhoneDirectory();
        Set<String> numbers = new HashSet<>();
        for (int i = 0; i < 5000; i++) {
            String number = directory.issueNumber();
            helper.assertTrue(numbers.add(number), "duplicate number");
            helper.assertTrue(number.matches("[2-9]\\d{6}"), "bad number " + number);
        }
        CompoundTag tag = directory.save(new CompoundTag(), helper.getLevel().registryAccess());
        PhoneDirectory loaded = PhoneDirectory.load(tag, helper.getLevel().registryAccess());
        helper.assertTrue(numbers.stream().allMatch(loaded::isIssued), "numbers lost on save");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void eachPhoneHasItsOwnNumber(GameTestHelper helper) {
        Player first = helper.makeMockPlayer(GameType.SURVIVAL);
        Player second = helper.makeMockPlayer(GameType.SURVIVAL);
        ItemStack phone = newPhone(helper, first);
        ItemStack other = newPhone(helper, first);
        String number = PhoneItem.number(phone).orElseThrow();
        helper.assertTrue(!number.equals(PhoneItem.number(other).orElseThrow()), "two phones share a number");
        phone.inventoryTick(helper.getLevel(), second, 0, false);
        helper.assertTrue(PhoneItem.number(phone).orElseThrow().equals(number), "number changed with its holder");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void onlyAHeldPhoneCanBeUsed(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        ItemStack held = newPhone(helper, player);
        ItemStack stored = newPhone(helper, player);
        player.setItemInHand(InteractionHand.OFF_HAND, held);
        player.getInventory().setItem(20, stored);
        helper.assertTrue(PhoneService.heldPhone(player, PhoneItem.number(held).orElseThrow()) == held, "held phone refused");
        helper.assertTrue(PhoneService.heldPhone(player, PhoneItem.number(stored).orElseThrow()).isEmpty(), "stored phone allowed");
        helper.assertTrue(PhoneService.heldPhone(player, "").isEmpty(), "empty number allowed");
        held.set(PhoneCraft.SETTINGS.get(), new PhoneSettings(3, 2, 0, false, false, 75, 1, 0x00FF7F, PhoneCase.NONE, Optional.empty()));
        ItemStack reloaded = ItemStack.parse(helper.getLevel().registryAccess(),
                held.save(helper.getLevel().registryAccess())).orElseThrow();
        helper.assertTrue(ItemStack.isSameItemSameComponents(held, reloaded), "phone data lost on save");
        helper.succeed();
    }

    private static PhoneMessage text(String from, String text, UUID photo, long sentAt) {
        return new PhoneMessage(from, text, Optional.ofNullable(photo), Optional.empty(), 6000, sentAt);
    }

    @GameTest(template = "empty")
    public static void conversationsAreStoredPerPhone(GameTestHelper helper) {
        PhoneStorage storage = new PhoneStorage();
        storage.addMessage("222", text("111", "hello", null, 1));
        storage.addMessage("222", text("333", "later", null, 2));
        storage.addMessage("111", text("222", "hi", null, 3));
        storage.setContact("222", "111", " Alex ");
        CompoundTag tag = storage.save(new CompoundTag(), helper.getLevel().registryAccess());
        PhoneStorage loaded = PhoneStorage.load(tag, helper.getLevel().registryAccess());

        List<Conversation> list = loaded.conversations("222");
        helper.assertTrue(list.size() == 2 && list.get(0).peer().equals("111") && list.get(1).peer().equals("333"), "wrong order " + list);
        helper.assertTrue(list.get(0).name().equals("Alex") && list.get(0).unread() == 1, "wrong contact " + list);
        helper.assertTrue(loaded.thread("111", "222").equals(loaded.thread("222", "111"))
                && loaded.thread("111", "222").size() == 2, "thread differs between the two phones");
        helper.assertTrue(loaded.contactName("111", "222").isEmpty(), "contact leaked to the other phone");
        helper.assertTrue(loaded.thread("333", "111").isEmpty(), "text leaked to a third phone");
        loaded.markRead("222", "111");
        helper.assertTrue(loaded.conversations("222").getFirst().unread() == 0, "still unread");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void photosAreSharedAndCleanedUp(GameTestHelper helper) {
        PhoneStorage storage = new PhoneStorage();
        UUID photo = UUID.randomUUID();
        storage.addPhoto("111", photo);
        helper.assertTrue(!storage.canSee("222", photo), "photo visible before it was sent");
        storage.addMessage("222", text("111", "", photo, 1));
        helper.assertTrue(storage.canSee("222", photo) && !storage.canSee("333", photo), "wrong access");
        storage.removePhoto("111", photo);
        helper.assertTrue(storage.isPhotoUsed(photo), "file dropped while a text still shows it");
        List<UUID> dropped = new ArrayList<>();
        for (int i = 0; i < PhoneStorage.MAX_MESSAGES; i++) {
            dropped.addAll(storage.addMessage("222", text("111", "text " + i, null, i)));
        }
        helper.assertTrue(dropped.equals(List.of(photo)), "file not dropped with its text: " + dropped);
        helper.assertTrue(storage.thread("111", "222").size() == PhoneStorage.MAX_MESSAGES, "thread not trimmed");
        for (int i = 0; i < PhoneStorage.MAX_PHOTOS; i++) {
            helper.assertTrue(storage.addPhoto("111", UUID.randomUUID()), "gallery full too early");
        }
        helper.assertTrue(!storage.addPhoto("111", UUID.randomUUID()), "gallery has no limit");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void photoFilesSurviveSaving(GameTestHelper helper) {
        for (int width : new int[] {Photo.WIDTH, 288, Photo.MAX_WIDTH}) {
            byte[] data = new byte[Photo.oldBytes(width)];
            new Random(1).nextBytes(data);
            UUID id = UUID.randomUUID();
            helper.assertTrue(Photo.isValid(data) && Photo.size(data).shownWidth() == width, "wrong width");
            helper.assertTrue(PhotoFiles.write(helper.getLevel().getServer(), id, data), "not written");
            helper.assertTrue(Arrays.equals(PhotoFiles.read(helper.getLevel().getServer(), id).orElseThrow(), data), "photo changed");
            PhotoFiles.delete(helper.getLevel().getServer(), id);
            helper.assertTrue(PhotoFiles.read(helper.getLevel().getServer(), id).isEmpty(), "not deleted");
        }
        for (int bytes : new int[] {0, Photo.oldBytes(Photo.WIDTH - 1), Photo.oldBytes(Photo.WIDTH) + 1, Photo.oldBytes(Photo.MAX_WIDTH + 1)}) {
            helper.assertTrue(!Photo.isValid(new byte[bytes]), "accepted " + bytes + " bytes");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void badSettingsFromClientsAreClamped(GameTestHelper helper) {
        ByteBuf buffer = Unpooled.buffer();
        for (int value : new int[] {9999, -4, 500}) {
            VarInt.write(buffer, value);
        }
        buffer.writeBoolean(true);
        buffer.writeBoolean(true);
        for (int value : new int[] {5000, 77, -1}) {
            VarInt.write(buffer, value);
        }
        PhoneCase.STREAM_CODEC.encode(buffer, PhoneCase.NONE);
        buffer.writeBoolean(false);
        VarInt.write(buffer, 77);
        buffer.writeBoolean(true);
        PhoneSettings read = PhoneSettings.STREAM_CODEC.decode(buffer);
        helper.assertTrue(read.equals(new PhoneSettings(PhoneSettings.WALLPAPERS - 1, 0, PhoneSettings.MAX_VOLUME, true, true, PhoneSettings.MAX_BROWSER_SIZE,
                PhoneSettings.THEMES - 1, 0xFFFFFF, PhoneCase.NONE, Optional.empty(), PhoneSettings.CURSORS - 1, true)),
                "not clamped: " + read);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void everyRingtoneIndexExists(GameTestHelper helper) {
        helper.assertTrue(Ringtone.values().length == PhoneSettings.RINGTONES, "ringtone count differs");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void phoneCanBeCrafted(GameTestHelper helper) {
        ItemStack iron = new ItemStack(Items.IRON_INGOT);
        CraftingInput grid = CraftingInput.of(3, 3, List.of(
                iron, new ItemStack(Items.GLASS_PANE), iron,
                iron, new ItemStack(Items.REDSTONE), iron,
                iron, new ItemStack(Items.COPPER_INGOT), iron));
        ItemStack result = helper.getLevel().getRecipeManager()
                .getRecipeFor(RecipeType.CRAFTING, grid, helper.getLevel()).orElseThrow()
                .value().assemble(grid, helper.getLevel().registryAccess());
        helper.assertTrue(result.is(PhoneCraft.PHONE.get()), "crafted " + result);
        helper.succeed();
    }
}
