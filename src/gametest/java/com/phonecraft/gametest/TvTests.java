package com.phonecraft.gametest;

import com.phonecraft.PhoneCraft;
import com.phonecraft.PhoneItem;
import com.phonecraft.data.PhoneCase;
import com.phonecraft.data.PhoneSettings;
import com.phonecraft.network.Packets;
import com.phonecraft.tv.ScreenBlock;
import com.phonecraft.tv.ScreenBlockEntity;
import com.phonecraft.tv.ScreenLayout;
import com.phonecraft.tv.ScreenLayout.Cell;
import com.phonecraft.tv.ScreenLayout.Tv;
import com.phonecraft.tv.TvSize;
import com.phonecraft.tv.TvTiles;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(PhoneCraft.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TvTests {
    /** The rows are written from top to bottom. A letter stands for a number, + for a new screen. */
    private static List<Tv> divide(String... rows) {
        Map<Cell, String> cells = new HashMap<>();
        for (int row = 0; row < rows.length; row++) {
            String line = rows[rows.length - 1 - row];
            for (int column = 0; column < line.length(); column++) {
                char cell = line.charAt(column);
                if (cell != '.') {
                    cells.put(new Cell(column, row), cell == '+' ? "" : String.valueOf(cell));
                }
            }
        }
        return ScreenLayout.divide(cells);
    }

    @GameTest(template = "empty")
    public static void screensJoinIntoRectangles(GameTestHelper helper) {
        helper.assertTrue(divide("+").equals(List.of(new Tv(0, 0, 1, 1, ""))), "one");
        helper.assertTrue(divide("+++", "+a+").equals(List.of(new Tv(0, 0, 3, 2, "a"))), "three by two");
        helper.assertTrue(divide("++.", "aa+").equals(List.of(new Tv(0, 0, 2, 2, "a"), new Tv(2, 0, 1, 1, ""))), "a corner");
        List<Tv> split = divide("aa.a", "aa.a");
        helper.assertTrue(split.equals(List.of(new Tv(0, 0, 2, 2, "a"), new Tv(3, 0, 1, 2, ""))), "a number was used twice: " + split);
        List<Tv> wall = divide("+".repeat(70));
        helper.assertTrue(wall.stream().allMatch(tv -> tv.columns() <= ScreenLayout.MAX_COLUMNS)
                && wall.stream().mapToInt(Tv::columns).sum() == 70, "a long row");
        String[] field = new String[36];
        Arrays.fill(field, "+".repeat(64));
        long start = System.nanoTime();
        List<Tv> four = divide(field);
        long millis = (System.nanoTime() - start) / 1_000_000;
        helper.assertTrue(four.size() == 4 && four.stream().allMatch(tv -> tv.columns() == 32 && tv.rows() == 18), "four of the largest: " + four);
        helper.assertTrue(millis < 1500, "a wall of screens took " + millis + " ms");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void everyTelevisionHasRoomForApps(GameTestHelper helper) {
        for (int columns = 1; columns <= ScreenLayout.MAX_COLUMNS; columns++) {
            for (int rows = 1; rows <= ScreenLayout.MAX_ROWS; rows++) {
                TvSize size = TvSize.of(columns, rows);
                helper.assertTrue(size.width() >= 122 && size.height() >= 206 && size.width() <= TvSize.MAX_WIDTH
                        && size.height() <= TvSize.MAX_HEIGHT && size.width() % 2 == 0 && size.height() % 2 == 0,
                        columns + " by " + rows + " gives " + size);
            }
        }
        helper.succeed();
    }

    private static ScreenBlockEntity screen(GameTestHelper helper, int x, int y) {
        return helper.getBlockEntity(new BlockPos(x, y, 1));
    }

    /** The screens face north, so that their right is where x is smaller. */
    @GameTest(template = "empty")
    public static void televisionsKeepTheirNumber(GameTestHelper helper) {
        Block block = PhoneCraft.SCREEN.get();
        PhoneSettings settings = new PhoneSettings(2, 1, 5, true, false, 150, 2, 0xE0485A, PhoneCase.NONE, Optional.empty());
        for (int x = 0; x < 2; x++) {
            for (int y = 1; y < 3; y++) {
                helper.setBlock(new BlockPos(x, y, 1), block.defaultBlockState().setValue(ScreenBlock.FACING, Direction.NORTH));
            }
        }
        helper.runAfterDelay(3, () -> {
            ScreenBlockEntity corner = screen(helper, 1, 1);
            helper.assertTrue(corner.isOrigin() && corner.columns() == 2 && corner.rows() == 2, "not joined");
            helper.assertTrue(screen(helper, 0, 2).origin().equals(corner.getBlockPos()), "wrong corner");
            helper.assertBlockProperty(new BlockPos(1, 1, 1), ScreenBlock.LEFT, false);
            helper.assertBlockProperty(new BlockPos(1, 1, 1), ScreenBlock.RIGHT, true);
            helper.assertBlockProperty(new BlockPos(1, 1, 1), ScreenBlock.UP, true);
            ScreenBlock.change(helper.getLevel(), corner, "5550001", settings, false);

            helper.setBlock(new BlockPos(1, 1, 1), Blocks.AIR);
            ScreenBlockEntity left = screen(helper, 0, 1);
            ScreenBlockEntity over = screen(helper, 1, 2);
            helper.assertTrue(left.number().equals("5550001") != over.number().equals("5550001"), "not exactly one kept the number");
            helper.setBlock(new BlockPos(1, 2, 1), Blocks.AIR);
            helper.setBlock(new BlockPos(0, 2, 1), Blocks.AIR);
            ItemStack drop = Block.getDrops(helper.getBlockState(new BlockPos(0, 1, 1)), helper.getLevel(),
                    helper.absolutePos(new BlockPos(0, 1, 1)), screen(helper, 0, 1)).getFirst();
            boolean kept = screen(helper, 0, 1).number().equals("5550001");
            helper.assertTrue(PhoneItem.number(drop).isPresent() == kept && (!kept || PhoneItem.settings(drop).equals(settings)),
                    "the item does not match the block");
            helper.succeed();
        });
    }

    /** Everything arrives in the end, in parts that fit in a packet, and nothing is sent when nothing changes. */
    @GameTest(template = "empty")
    public static void picturesArrive(GameTestHelper helper) {
        int width = 310;
        int height = 206;
        Random random = new Random(1);
        short[] picture = new short[width * height];
        short[] seen = new short[width * height];
        TvTiles.Encoder encoder = new TvTiles.Encoder(width, height);
        for (int i = 0; i < picture.length; i++) {
            picture[i] = (short) random.nextInt(); // The worst case: nothing to compress.
        }
        int packets = 0;
        for (byte[] tiles = encoder.encode(picture); tiles != null; tiles = encoder.encode(picture)) {
            helper.assertTrue(tiles.length <= Packets.MAX_TILES && ++packets < 20, "too much: " + tiles.length);
            TvTiles.decode(tiles, width, height, (x, y, color) -> seen[y * width + x] = color);
        }
        helper.assertTrue(Arrays.equals(picture, seen), "the pictures differ");
        picture[0]++;
        byte[] small = encoder.encode(picture);
        helper.assertTrue(small.length < 700 && encoder.encode(picture) == null, "more was sent than what changed");
        TvTiles.decode(new byte[] {1, 2, 3}, width, height, (x, y, color) -> helper.fail("read nonsense"));
        helper.succeed();
    }
}
