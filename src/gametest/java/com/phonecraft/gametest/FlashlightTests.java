package com.phonecraft.gametest;

import com.phonecraft.PhoneCraft;
import com.phonecraft.PhoneItem;
import com.phonecraft.network.Packets;
import com.phonecraft.network.PhoneService;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;

@GameTestHolder(PhoneCraft.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FlashlightTests {
    private FlashlightTests() {}

    private static ItemStack device(boolean tablet, String number) {
        ItemStack stack = (tablet ? PhoneCraft.TABLET : PhoneCraft.PHONE).get().getDefaultInstance();
        stack.set(PhoneCraft.NUMBER.get(), number);
        return stack;
    }

    @GameTest(template = "empty")
    public static void onlyTheDeviceInTheHandIsSwitched(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        ItemStack phone = device(false, "5550001");
        ItemStack tablet = device(true, "5550002");
        ItemStack pocket = device(false, "5550003");
        player.setItemInHand(InteractionHand.MAIN_HAND, phone);
        player.setItemInHand(InteractionHand.OFF_HAND, tablet);
        player.getInventory().setItem(20, pocket);
        PhoneService.setFlashlight(player, new Packets.SetFlashlight("5550002", true));
        helper.assertTrue(PhoneItem.isLit(tablet) && !PhoneItem.isLit(phone), "wrong device");
        PhoneService.setFlashlight(player, new Packets.SetFlashlight("5550003", true));
        helper.assertTrue(!PhoneItem.isLit(pocket), "switched in the pocket");
        PhoneService.setFlashlight(player, new Packets.SetFlashlight("5550002", false));
        helper.assertTrue(!PhoneItem.isLit(tablet) && ItemStack.isSameItemSameComponents(tablet, device(true, "5550002")), "something is left");
        player.server.getPlayerList().remove(player);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theLightIsSavedAndSent(GameTestHelper helper) {
        ItemStack phone = device(false, "5550001");
        PhoneItem.setLit(phone, true);
        var registries = helper.getLevel().registryAccess();
        ItemStack loaded = ItemStack.parse(registries, phone.save(registries)).orElseThrow();
        helper.assertTrue(PhoneItem.isLit(loaded), "lost by saving");
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), registries, ConnectionType.NEOFORGE);
        ItemStack.STREAM_CODEC.encode(buffer, phone);
        helper.assertTrue(PhoneItem.isLit(ItemStack.STREAM_CODEC.decode(buffer)), "lost by sending");
        helper.assertTrue(!phone.getItem().shouldCauseReequipAnimation(device(false, "5550001"), phone, false), "the hand bobs");
        helper.succeed();
    }
}
