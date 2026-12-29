package com.phonecraft.gametest;

import com.phonecraft.PhoneCraft;
import com.phonecraft.map.Land;
import com.phonecraft.map.PathSearch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Each map is a small world: digits are heights in blocks, ~ is water, ? is unknown, and # and everything around is lava. */
@GameTestHolder(PhoneCraft.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PathTests {
    private PathTests() {}

    private static Land.Source world(String... rows) {
        return (x, z) -> {
            char kind = z < 0 || z >= rows.length || x < 0 || x >= rows[z].length() ? '#' : rows[z].charAt(x);
            return switch (kind) {
                case '?' -> Land.UNKNOWN;
                case '~' -> Land.pack(Land.WATER, 0);
                case '#' -> Land.pack(Land.DANGER, 0);
                default -> Land.pack(Land.GROUND, 2 * (kind - '0'));
            };
        };
    }

    /** Goes from the top left corner to a place, and checks the result, how many steps it takes and every step. */
    private static void check(GameTestHelper helper, String name, PathSearch.Result expected, int steps, int x, int z, String... rows) {
        Land.Source land = world(rows);
        PathSearch search = new PathSearch(land, 0, 0, x, z);
        PathSearch.Result result = search.run(5_000_000_000L);
        helper.assertTrue(result == expected, name + ": " + result);
        long[] path = search.path();
        helper.assertTrue(path.length - 1 == steps, name + ": " + (path.length - 1) + " steps");
        for (int i = 1; i < path.length; i++) {
            helper.assertTrue(Land.canStep(land.at(ChunkPos.getX(path[i - 1]), ChunkPos.getZ(path[i - 1])),
                    land.at(ChunkPos.getX(path[i]), ChunkPos.getZ(path[i]))), name + ": bad step " + i);
        }
    }

    @GameTest(template = "empty")
    public static void pathsAvoidWalls(GameTestHelper helper) {
        check(helper, "straight", PathSearch.Result.FOUND, 4, 4, 0, "00000", "00000");
        check(helper, "over 1 block", PathSearch.Result.FOUND, 4, 4, 0, "00100", "00100", "00000");
        check(helper, "around 2 blocks", PathSearch.Result.FOUND, 6, 4, 0, "00200", "00200", "00000");
        check(helper, "up the stairs", PathSearch.Result.FOUND, 4, 4, 0, "01234", "00004");
        check(helper, "no way up", PathSearch.Result.WALLED_OFF, 1, 3, 0, "0022", "0022");
        check(helper, "no way up from open land", PathSearch.Result.WALLED_OFF, 2, 3, 0, "00020?", "00000?");
        check(helper, "jump down 3 blocks", PathSearch.Result.FOUND, 3, 3, 0, "3300", "3300");
        check(helper, "not down 4 blocks", PathSearch.Result.WALLED_OFF, 1, 3, 0, "4400", "4400");
        check(helper, "around lava", PathSearch.Result.FOUND, 6, 4, 0, "00#00", "00#00", "00000");
        check(helper, "through water", PathSearch.Result.FOUND, 4, 4, 0, "00~00", "00~00", "00~00");
        check(helper, "into the unknown", PathSearch.Result.UNEXPLORED, 4, 12, 0, "00000????????", "00000????????");
        helper.succeed();
    }
}
