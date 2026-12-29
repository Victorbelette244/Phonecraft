package com.phonecraft.gametest;

import com.mojang.authlib.GameProfile;
import com.phonecraft.PhoneCraft;
import com.phonecraft.camera.MotionSensor;
import com.phonecraft.camera.Viewpoint;
import com.phonecraft.data.MotionAlerts;
import com.phonecraft.data.MotionAlerts.Alert;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaternionf;

@GameTestHolder(PhoneCraft.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MotionTests {
    /** High above the walls around the tests. */
    private static final int GROUND = 20;
    private static final BlockPos CAMERA = new BlockPos(0, GROUND + 2, 0);

    /** A camera that looks south along the ground. */
    private static Viewpoint.Place camera(GameTestHelper helper, float yaw, float zoom) {
        BlockPos block = helper.absolutePos(CAMERA);
        return new Viewpoint.Place(helper.getLevel(), block, null, block.getCenter(), new Quaternionf(), Direction.SOUTH, yaw, 10, zoom);
    }

    private static ServerPlayer walker(GameTestHelper helper, double x, double z) {
        ServerPlayer player = new ServerPlayer(helper.getLevel().getServer(), helper.getLevel(), new GameProfile(UUID.randomUUID(), "Walker"),
                ClientInformation.createDefault());
        player.setPos(helper.absoluteVec(new Vec3(x, GROUND, z)));
        return player;
    }

    private static boolean sees(Viewpoint.Place camera, ServerPlayer player) {
        return MotionSensor.notices(camera, player);
    }

    @GameTest(template = "empty")
    public static void camerasNoticeWhoIsInTheirPicture(GameTestHelper helper) {
        Viewpoint.Place camera = camera(helper, 0, 1);
        ServerPlayer player = walker(helper, 0.5, 6);
        helper.assertTrue(sees(camera, player), "does not see who is in front of it");
        helper.assertTrue(!sees(camera(helper, 180, 1), player), "sees who is behind it");
        helper.assertTrue(!sees(camera(helper, 90, 1), player), "sees who is beside it");
        player.setInvisible(true);
        helper.assertTrue(!sees(camera, player), "sees who is invisible");
        player.setInvisible(false);
        player.setPos(helper.absoluteVec(new Vec3(4.5, GROUND, 6)));
        helper.assertTrue(sees(camera, player), "does not see who is at the side of the picture");
        helper.assertTrue(!sees(camera(helper, 0, 4), player), "sees more when it is zoomed in");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void wallsHideButGlassDoesNot(GameTestHelper helper) {
        ServerPlayer player = walker(helper, 0.5, 4.5);
        for (Block block : new Block[] {Blocks.STONE, Blocks.GLASS}) {
            for (int x = -3; x <= 3; x++) {
                for (int y = GROUND; y <= GROUND + 4; y++) {
                    helper.setBlock(new BlockPos(x, y, 2), block);
                }
            }
            helper.assertTrue(sees(camera(helper, 0, 1), player) == (block == Blocks.GLASS), "wrong through " + block);
        }
        // The block of the camera is in the way of every line to it.
        helper.setBlock(CAMERA, PhoneCraft.CAMERA.get());
        helper.assertTrue(sees(camera(helper, 0, 1), player), "it hides everyone from itself");
        for (BlockPos pos : BlockPos.betweenClosed(-3, GROUND, 2, 3, GROUND + 4, 2)) {
            helper.setBlock(pos, Blocks.AIR);
        }
        helper.setBlock(CAMERA, Blocks.AIR);
        helper.succeed();
    }

    /** Also on a structure that is turned. */
    @GameTest(template = "empty")
    public static void photosHaveThePlayerInTheMiddle(GameTestHelper helper) {
        ServerPlayer player = walker(helper, 3.5, 9);
        BlockPos block = helper.absolutePos(CAMERA);
        for (Quaternionf turned : List.of(new Quaternionf(), new Quaternionf().rotateXYZ(0.3F, 1.2F, -0.4F))) {
            Viewpoint.Place photo = MotionSensor.lookingAt(new Viewpoint.Place(helper.getLevel(), block, null, block.getCenter(), turned, Direction.UP, 0, 0, 1), player);
            Viewpoint.Place narrow = new Viewpoint.Place(photo.level(), block, null, photo.eye(), turned, Direction.UP, photo.yaw(), photo.pitch(), 60);
            helper.assertTrue(MotionSensor.isInView(narrow, player.getBoundingBox().getCenter()), "the player is not in the middle");
            helper.assertTrue(MotionSensor.isInView(photo, player.position()) && MotionSensor.isInView(photo, player.getEyePosition()), "part of the player is missing");
            helper.assertTrue(photo.zoom() > 1, "it did not zoom in");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void alertsAreKeptForEachPlayer(GameTestHelper helper) {
        UUID player = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        UUID camera = UUID.randomUUID();
        MotionAlerts alerts = new MotionAlerts();
        helper.assertTrue(alerts.watched().isEmpty() && !alerts.isOn(player, camera), "alerts are on before anyone asked");
        alerts.set(player, camera, true);
        helper.assertTrue(alerts.watched().get(camera).equals(List.of(player)), "nobody is told");
        Alert first = new Alert(UUID.randomUUID(), "Door", "Bea", 1, true);
        alerts.add(player, first);
        helper.assertTrue(alerts.hasPhoto(player, first.id()) && !alerts.hasPhoto(other, first.id()), "the photo is not only theirs");
        for (int i = 1; i < MotionAlerts.MAX_ALERTS; i++) {
            helper.assertTrue(alerts.add(player, new Alert(UUID.randomUUID(), "Door", "Bea", i, false)).isEmpty(), "dropped too early");
        }
        MotionAlerts loaded = MotionAlerts.load(alerts.save(new CompoundTag(), helper.getLevel().registryAccess()), helper.getLevel().registryAccess());
        helper.assertTrue(loaded.alerts(player).equals(alerts.alerts(player)) && loaded.isOn(player, camera) && loaded.unseen(player) == MotionAlerts.MAX_ALERTS, "changed by saving");
        helper.assertTrue(loaded.add(player, new Alert(UUID.randomUUID(), "Door", "Cody", 99, false)).equals(List.of(first.id())), "the photo of the oldest stays");
        helper.assertTrue(loaded.alerts(player).getFirst().who().equals("Cody") && !loaded.isPhotoUsed(first.id()), "the oldest is still there");
        loaded.markSeen(player);
        helper.assertTrue(loaded.unseen(player) == 0, "still new after they were seen");
        loaded.set(player, camera, false);
        helper.assertTrue(loaded.watched().isEmpty(), "still told after it was turned off");
        helper.succeed();
    }
}
