package com.phonecraft.gametest;

import com.phonecraft.PhoneCraft;
import com.phonecraft.PhoneItem;
import com.phonecraft.data.PhoneCase;
import com.phonecraft.data.PhoneSettings;
import com.phonecraft.tv.ScreenBlockEntity;
import com.phonecraft.tv.TabletBlock;
import com.phonecraft.tv.TvSize;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(PhoneCraft.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TabletTests {
    private static final BlockPos WALL = new BlockPos(1, 1, 2);
    private static final BlockPos PLACE = WALL.north();

    private static ItemStack tablet(PhoneSettings settings) {
        ItemStack stack = new ItemStack(PhoneCraft.TABLET.get());
        stack.set(PhoneCraft.NUMBER.get(), "5550007");
        stack.set(PhoneCraft.SETTINGS.get(), settings);
        return stack;
    }

    private static InteractionResult use(GameTestHelper helper, Player player, Direction face) {
        BlockPos wall = helper.absolutePos(WALL);
        return player.getMainHandItem().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(wall.getCenter().relative(face, 0.5), face, wall, false)));
    }

    private static List<ItemStack> drops(GameTestHelper helper) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(PLACE)).inflate(2)).stream()
                .map(ItemEntity::getItem).filter(stack -> stack.is(PhoneCraft.TABLET.get())).toList();
    }

    /** A creative player would otherwise keep a second tablet with the same number, and lose the one on the wall. */
    private static void hangAndTakeBack(GameTestHelper helper, GameType mode) {
        PhoneSettings settings = new PhoneSettings(3, 1, 5, true, mode == GameType.CREATIVE, 150, 2, 0xE0485A,
                new PhoneCase(true, 0x123456, 3, 0xABCDEF, "3".repeat(PhoneCase.Back.PHONE.pixels())), Optional.of(UUID.randomUUID()));
        helper.setBlock(WALL, Blocks.STONE);
        Player player = helper.makeMockPlayer(mode);
        player.setItemInHand(InteractionHand.MAIN_HAND, tablet(settings));
        helper.assertTrue(use(helper, player, Direction.NORTH) == InteractionResult.PASS, "it hangs without sneaking");
        player.setShiftKeyDown(true);
        helper.assertTrue(use(helper, player, Direction.UP) == InteractionResult.PASS, "it lies on a block");
        helper.assertTrue(use(helper, player, Direction.NORTH).consumesAction() && player.getMainHandItem().isEmpty(), "it does not hang");
        helper.assertBlockProperty(PLACE, TabletBlock.FACING, Direction.NORTH);
        helper.assertBlockProperty(PLACE, TabletBlock.UPRIGHT, !settings.sideways());
        helper.assertBlockProperty(PLACE, TabletBlock.LIT, true);
        ScreenBlockEntity block = helper.getBlockEntity(PLACE);
        helper.assertTrue(block.number().equals("5550007") && block.settings().equals(settings) && block.isOrigin(), "it is another tablet");
        helper.assertTrue(block.size().equals(settings.sideways() ? TvSize.TABLET : TvSize.UPRIGHT_TABLET), "wrong size");
        if (mode == GameType.CREATIVE) {
            helper.getBlockState(PLACE).getBlock().playerWillDestroy(helper.getLevel(), helper.absolutePos(PLACE), helper.getBlockState(PLACE), player);
        } else {
            helper.setBlock(WALL, Blocks.AIR);
            helper.assertBlockNotPresent(PhoneCraft.TABLET_BLOCK.get(), PLACE);
        }
        List<ItemStack> drops = drops(helper);
        helper.assertTrue(drops.size() == 1 && ItemStack.isSameItemSameComponents(drops.getFirst(), tablet(settings)), "it came back as " + drops);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void tabletsFallWithTheirWall(GameTestHelper helper) {
        hangAndTakeBack(helper, GameType.SURVIVAL);
    }

    @GameTest(template = "empty")
    public static void tabletsAreNotCopiedInCreative(GameTestHelper helper) {
        hangAndTakeBack(helper, GameType.CREATIVE);
    }

    @GameTest(template = "empty")
    public static void newTabletsLieOnTheirSide(GameTestHelper helper) {
        helper.assertTrue(PhoneItem.settings(new ItemStack(PhoneCraft.TABLET.get())).sideways()
                && !PhoneItem.settings(new ItemStack(PhoneCraft.PHONE.get())).sideways(), "wrong way");
        helper.assertTrue(PhoneItem.is(new ItemStack(PhoneCraft.TABLET.get())), "not a phone");
        helper.succeed();
    }
}
