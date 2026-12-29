package com.phonecraft.gametest;

import com.phonecraft.PhoneCraft;
import com.phonecraft.PhoneItem;
import com.phonecraft.data.PhoneSettings;
import com.phonecraft.laptop.LaptopBlock;
import com.phonecraft.laptop.WindowBox;
import com.phonecraft.laptop.WindowBox.Snap;
import com.phonecraft.tv.PictureBlock;
import com.phonecraft.tv.ScreenBlock;
import com.phonecraft.tv.ScreenBlockEntity;
import com.phonecraft.tv.ScreenLayout;
import com.phonecraft.tv.TvSize;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(PhoneCraft.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LaptopTests {
    private static final int DESK_WIDTH = 448;
    private static final int DESK_HEIGHT = 260;

    private static WindowBox window() {
        return new WindowBox(DESK_WIDTH, DESK_HEIGHT, 100, 20, 156, 204);
    }

    private static void check(GameTestHelper helper, WindowBox box, int x, int y, int width, int height, String what) {
        helper.assertTrue(box.x() == x && box.y() == y && box.width() == width && box.height() == height,
                what + ": " + box.x() + ", " + box.y() + ", " + box.width() + " by " + box.height());
    }

    @GameTest(template = "empty")
    public static void windowsMoveAndResize(GameTestHelper helper) {
        WindowBox box = window();
        box.moveTo(140.4, 30.6);
        check(helper, box, 140, 31, 156, 204, "moved");
        box.moveTo(-50, 900);
        check(helper, box, 0, DESK_HEIGHT - 204, 156, 204, "stays on the desktop");
        box = window();
        box.resizeTo(1, 1, 300, 240);
        check(helper, box, 100, 20, 200, 220, "right and bottom");
        box.resizeTo(-1, 0, 60, 0);
        check(helper, box, 60, 20, 240, 220, "left");
        box.resizeTo(-1, 0, 299, 0);
        check(helper, box, 300 - WindowBox.MIN_WIDTH, 20, WindowBox.MIN_WIDTH, 220, "never too narrow, and its right side stays");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void windowsSnapToTheEdges(GameTestHelper helper) {
        helper.assertTrue(WindowBox.snapAt(200, 0, DESK_WIDTH) == Snap.FULL && WindowBox.snapAt(1, 100, DESK_WIDTH) == Snap.LEFT
                && WindowBox.snapAt(447, 100, DESK_WIDTH) == Snap.RIGHT && WindowBox.snapAt(200, 100, DESK_WIDTH) == Snap.NONE, "edges");
        WindowBox box = window();
        box.snap(Snap.FULL);
        check(helper, box, 0, 0, DESK_WIDTH, DESK_HEIGHT, "full");
        helper.assertTrue(box.edgesAt(0, 100)[0] == 0, "a full window has no edges to drag");
        box.snap(Snap.RIGHT);
        check(helper, box, 224, 0, 224, DESK_HEIGHT, "right half");
        box.snap(Snap.NONE);
        check(helper, box, 100, 20, 156, 204, "back");
        box.snap(Snap.FULL);
        box.tearOff(224, 5);
        helper.assertTrue(box.width() == 156 && box.x() == 146 && box.contains(224, 5), "torn off under the mouse, at " + box.x());
        helper.succeed();
    }

    /** Whatever the mouse does, a window stays on the desktop with room for its app. */
    @GameTest(template = "empty")
    public static void windowsAlwaysFit(GameTestHelper helper) {
        Random random = new Random(5);
        WindowBox box = window();
        for (int i = 0; i < 20000; i++) {
            double x = random.nextDouble() * 700 - 120;
            double y = random.nextDouble() * 500 - 120;
            switch (random.nextInt(4)) {
                case 0 -> box.moveTo(x, y);
                case 1 -> box.resizeTo(random.nextInt(3) - 1, random.nextInt(3) - 1, x, y);
                case 2 -> box.snap(Snap.values()[random.nextInt(4)]);
                default -> box.tearOff(x, y);
            }
            helper.assertTrue(box.x() >= 0 && box.y() >= 0 && box.x() + box.width() <= DESK_WIDTH && box.y() + box.height() <= DESK_HEIGHT
                    && box.contentWidth() >= 122 && box.contentHeight() >= 180, "step " + i);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void edgesAreFound(GameTestHelper helper) {
        WindowBox box = window();
        int[] corner = box.edgesAt(255, 223);
        int[] left = box.edgesAt(99, 100);
        int[] inside = box.edgesAt(150, 100);
        helper.assertTrue(corner[0] == 1 && corner[1] == 1, "bottom right");
        helper.assertTrue(left[0] == -1 && left[1] == 0, "left");
        helper.assertTrue(inside[0] == 0 && inside[1] == 0, "inside");
        helper.succeed();
    }

    /** It is a device with a number, which stays with it when it is picked up and put down. */
    @GameTest(template = "empty")
    public static void laptopsKeepTheirNumber(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 2, 1);
        helper.setBlock(pos, PhoneCraft.LAPTOP.get().defaultBlockState().setValue(LaptopBlock.FACING, Direction.EAST));
        ScreenBlockEntity laptop = helper.getBlockEntity(pos);
        helper.assertTrue(laptop.isLaptop() && laptop.size().equals(TvSize.LAPTOP) && !laptop.isOn(), "a new laptop");
        PhoneSettings settings = PhoneSettings.DEFAULT.withCursor(4);
        PictureBlock.change(helper.getLevel(), laptop, "5550009", settings, false);
        ItemStack drop = Block.getDrops(helper.getBlockState(pos), helper.getLevel(), helper.absolutePos(pos), laptop).getFirst();
        helper.assertTrue(drop.is(PhoneCraft.LAPTOP_ITEM.get()) && PhoneItem.number(drop).orElse("").equals("5550009")
                && PhoneItem.settings(drop).equals(settings), "the item");

        helper.setBlock(pos, Blocks.AIR);
        helper.setBlock(pos.below(), Blocks.STONE);
        Player player = helper.makeMockPlayer(GameType.CREATIVE);
        player.setItemInHand(InteractionHand.MAIN_HAND, drop);
        BlockPos below = helper.absolutePos(pos.below());
        drop.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(below.getCenter().add(0, 0.5, 0), Direction.UP, below, false)));
        ScreenBlockEntity again = helper.getBlockEntity(pos);
        helper.assertTrue(again.number().equals("5550009") && again.settings().cursor() == 4, "put down again");
        helper.assertTrue(player.getMainHandItem().isEmpty(), "there would be two with this number");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theCursorIsStored(GameTestHelper helper) {
        PhoneSettings settings = PhoneSettings.DEFAULT.withCursor(3).withDesktop(true).withTheme(2).withVolume(4);
        helper.assertTrue(settings.cursor() == 3 && settings.desktop(), "another setting changed it");
        ByteBuf buffer = Unpooled.buffer();
        PhoneSettings.STREAM_CODEC.encode(buffer, settings);
        helper.assertTrue(PhoneSettings.STREAM_CODEC.decode(buffer).equals(settings) && !buffer.isReadable(), "sent");
        var saved = PhoneSettings.CODEC.encodeStart(NbtOps.INSTANCE, settings).getOrThrow();
        helper.assertTrue(PhoneSettings.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow().equals(settings), "saved");
        helper.assertTrue(PhoneSettings.DEFAULT.withCursor(99).cursor() == PhoneSettings.CURSORS - 1, "from a bad client");
        helper.succeed();
    }

    /** Every television has room for the menu with all apps, and fills up unless its shape is extreme. */
    @GameTest(template = "empty")
    public static void everyTelevisionHasRoomForWindows(GameTestHelper helper) {
        for (int columns = 1; columns <= ScreenLayout.MAX_COLUMNS; columns++) {
            for (int rows = 1; rows <= ScreenLayout.MAX_ROWS; rows++) {
                TvSize size = TvSize.desktop(columns, rows);
                helper.assertTrue(size.width() >= 210 && size.height() >= 250 && size.width() <= TvSize.MAX_DESKTOP_WIDTH
                        && size.height() <= TvSize.MAX_HEIGHT && size.width() % 2 == 0 && size.height() % 2 == 0,
                        columns + " by " + rows + " gives " + size);
                double scale = TvSize.desktopScale(columns, rows);
                if (columns <= 2 * rows && rows <= columns) {
                    helper.assertTrue(Math.abs(size.width() - (columns * 16 - 2) * scale) <= 1 && Math.abs(size.height() - (rows * 16 - 2) * scale) <= 1,
                            columns + " by " + rows + " is not filled: " + size);
                }
            }
        }
        helper.succeed();
    }

    /** Only screens can switch. A laptop always has windows, and a tablet on a wall never does. */
    @GameTest(template = "empty")
    public static void televisionsSwitchToWindows(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 2, 1);
        PhoneSettings windows = PhoneSettings.DEFAULT.withDesktop(true);
        helper.setBlock(pos, PhoneCraft.SCREEN.get().defaultBlockState().setValue(ScreenBlock.FACING, Direction.NORTH));
        helper.runAfterDelay(3, () -> {
            ScreenBlockEntity screen = helper.getBlockEntity(pos);
            helper.assertTrue(screen.canSwitch() && !screen.hasDesktop() && screen.size().equals(TvSize.of(1, 1)), "starts as a phone");
            PictureBlock.change(helper.getLevel(), screen, "5550010", windows, false);
            helper.assertTrue(screen.hasDesktop() && screen.size().equals(TvSize.desktop(1, 1)) && screen.scale() == TvSize.desktopScale(1, 1), "windows");
            ItemStack drop = Block.getDrops(helper.getBlockState(pos), helper.getLevel(), helper.absolutePos(pos), screen).getFirst();
            helper.assertTrue(PhoneItem.settings(drop).desktop(), "the item forgot it");
            PictureBlock.change(helper.getLevel(), screen, "5550010", windows.withDesktop(false), false);
            helper.assertTrue(!screen.hasDesktop() && screen.size().equals(TvSize.of(1, 1)), "back to a phone");

            helper.setBlock(pos, PhoneCraft.TABLET_BLOCK.get().defaultBlockState());
            ScreenBlockEntity tablet = helper.getBlockEntity(pos);
            tablet.identify("5550011", windows);
            helper.assertTrue(!tablet.canSwitch() && !tablet.hasDesktop(), "a tablet");
            helper.setBlock(pos, PhoneCraft.LAPTOP.get().defaultBlockState());
            ScreenBlockEntity laptop = helper.getBlockEntity(pos);
            helper.assertTrue(!laptop.canSwitch() && laptop.hasDesktop(), "a laptop");
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void windowsFollowTheDesktop(GameTestHelper helper) {
        WindowBox box = window();
        box.resizeDesk(210, 230);
        check(helper, box, 54, 20, 156, 204, "smaller");
        box.snap(Snap.FULL);
        box.resizeDesk(560, 250);
        check(helper, box, 0, 0, 560, 250, "still full");
        box.snap(Snap.NONE);
        check(helper, box, 54, 20, 156, 204, "back");
        helper.succeed();
    }

    private static void sneakClick(GameTestHelper helper, ServerPlayer player, BlockPos pos) {
        BlockPos at = helper.absolutePos(pos);
        player.gameMode.useItemOn(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(at.getCenter(), Direction.UP, at, false));
    }

    /** Sneaking takes an open laptop as well, with an empty hand or a full one, and there is never a second one. */
    @GameTest(template = "empty")
    @SuppressWarnings("removal")
    public static void sneakingPicksTheLaptopUp(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 2, 1);
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        for (ItemStack held : new ItemStack[] {ItemStack.EMPTY, new ItemStack(Items.STONE, 5)}) {
            player.getInventory().clearContent();
            player.setItemInHand(InteractionHand.MAIN_HAND, held.copy());
            helper.setBlock(pos, PhoneCraft.LAPTOP.get().defaultBlockState());
            ScreenBlockEntity laptop = helper.getBlockEntity(pos);
            PictureBlock.change(helper.getLevel(), laptop, "5550012", PhoneSettings.DEFAULT.withCursor(2), true);
            player.setGameMode(GameType.ADVENTURE);
            player.setShiftKeyDown(true);
            sneakClick(helper, player, pos);
            helper.assertBlockPresent(PhoneCraft.LAPTOP.get(), pos);
            player.setGameMode(GameType.SURVIVAL);
            player.setShiftKeyDown(false);
            sneakClick(helper, player, pos);
            helper.assertBlockPresent(PhoneCraft.LAPTOP.get(), pos);
            player.setShiftKeyDown(true);
            sneakClick(helper, player, pos);
            helper.assertBlockNotPresent(PhoneCraft.LAPTOP.get(), pos);
            var taken = player.getInventory().items.stream().filter(item -> item.is(PhoneCraft.LAPTOP_ITEM.get())).toList();
            helper.assertTrue(taken.size() == 1 && PhoneItem.number(taken.getFirst()).orElse("").equals("5550012")
                    && PhoneItem.settings(taken.getFirst()).cursor() == 2, "taken: " + taken);
            helper.assertTrue(held.isEmpty() ? player.getMainHandItem().is(PhoneCraft.LAPTOP_ITEM.get()) : player.getMainHandItem().getCount() == 5,
                    "in the hand: " + player.getMainHandItem());
        }
        player.discard();
        helper.succeed();
    }
}
