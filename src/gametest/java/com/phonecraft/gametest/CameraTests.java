package com.phonecraft.gametest;

import com.phonecraft.PhoneCraft;
import com.phonecraft.camera.CameraBlock;
import com.phonecraft.camera.CameraBlockEntity;
import com.phonecraft.camera.CameraLook;
import com.phonecraft.camera.CameraRegistry;
import com.phonecraft.data.PhoneCase;
import com.phonecraft.data.PhoneCase.Back;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(PhoneCraft.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CameraTests {
    private static final BlockPos FIRST = new BlockPos(0, 1, 0);
    private static final BlockPos SECOND = new BlockPos(2, 1, 0);
    /** Longer than a camera takes to report where it is. */
    private static final int REPORTED = 25;

    private static CameraBlockEntity put(GameTestHelper helper, BlockPos pos, Direction facing, CompoundTag data) {
        helper.setBlock(pos, PhoneCraft.CAMERA.get().defaultBlockState().setValue(CameraBlock.FACING, facing));
        CameraBlockEntity camera = helper.getBlockEntity(pos);
        camera.loadWithComponents(data, helper.getLevel().registryAccess());
        return camera;
    }

    private static CompoundTag data(UUID id, UUID owner) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("camera", id);
        tag.putUUID("owner", owner);
        tag.putString("owner_name", "Alex");
        return tag;
    }

    private static CameraRegistry registry(GameTestHelper helper) {
        return CameraRegistry.get(helper.getLevel().getServer());
    }

    @GameTest(template = "empty")
    public static void onlyOwnerAndFriendsSeeACamera(GameTestHelper helper) {
        UUID owner = UUID.randomUUID();
        UUID friend = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();
        CameraRegistry.Camera camera = new CameraRegistry.Camera(UUID.randomUUID(), owner, "Alex", "Door", "ABCD-EFGH", true, false, Map.of(),
                Level.OVERWORLD, BlockPos.ZERO, Vec3.ZERO, 0, CameraLook.NEW);
        CameraRegistry registry = new CameraRegistry();
        registry.update(camera);
        helper.assertTrue(registry.visibleTo(owner).size() == 1, "The owner does not see it");
        helper.assertTrue(registry.visibleTo(friend).isEmpty(), "A friend sees it before it is shared");
        registry.update(camera.shared(false, Map.of(friend, "Bea")));
        helper.assertTrue(registry.visibleTo(friend).size() == 1, "The friend does not see it");
        helper.assertTrue(registry.visibleTo(stranger).isEmpty(), "A stranger sees it");
        registry.update(camera.shared(true, Map.of()));
        helper.assertTrue(registry.visibleTo(stranger).size() == 1, "It is not open to everyone");

        CameraRegistry loaded = CameraRegistry.load(registry.save(new CompoundTag(), helper.getLevel().registryAccess()),
                helper.getLevel().registryAccess());
        helper.assertTrue(loaded.visibleTo(stranger).equals(registry.visibleTo(stranger)), "It changed when it was saved");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void typingItsIdLinksACamera(GameTestHelper helper) {
        UUID id = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        UUID friend = UUID.randomUUID();
        put(helper, FIRST, Direction.UP, data(id, owner));
        helper.startSequence().thenIdle(REPORTED).thenExecute(() -> {
            CameraRegistry registry = registry(helper);
            helper.assertTrue(registry.visibleTo(owner).isEmpty(), "A new camera is linked already");
            String code = registry.find(id).code();
            helper.assertTrue(code.matches("[2-9A-HJ-NP-Z]{4}-[2-9A-HJ-NP-Z]{4}"), "Its ID is " + code);
            helper.assertTrue(registry.findByCode(" " + code.replace("-", "").toLowerCase(Locale.ROOT) + " ").id().equals(id), "Typing it plainly does not work");
            helper.assertTrue(registry.findByCode("") == null && registry.findByCode(code + "2") == null, "Another ID finds it");
            registry.link(registry.findByCode(code), owner, "Alex");
            registry.link(registry.findByCode(code), friend, "Bea");
            helper.assertTrue(registry.visibleTo(owner).size() == 1 && registry.visibleTo(friend).size() == 1, "It is not linked");
            registry.renewCode(registry.find(id));
            helper.assertTrue(registry.findByCode(code) == null, "The old ID still works");
            helper.assertTrue(registry.visibleTo(owner).size() == 1 && registry.visibleTo(friend).isEmpty(), "A new ID leaves others in");
            registry.unlink(registry.find(id), owner);
            helper.assertTrue(registry.visibleTo(owner).isEmpty(), "It is still linked");
        }).thenSucceed();
    }

    /** Before 0.24.0 cameras had no ID, and showed by themselves. */
    @GameTest(template = "empty")
    public static void olderCamerasStayLinkedAndGetAnId(GameTestHelper helper) {
        UUID owner = UUID.randomUUID();
        CameraRegistry registry = new CameraRegistry();
        registry.update(new CameraRegistry.Camera(UUID.randomUUID(), owner, "Alex", "Door", "ABCD-EFGH", true, false, Map.of(),
                Level.OVERWORLD, BlockPos.ZERO, Vec3.ZERO, 0, CameraLook.NEW));
        CompoundTag saved = registry.save(new CompoundTag(), helper.getLevel().registryAccess());
        CompoundTag camera = saved.getList("cameras", Tag.TAG_COMPOUND).getCompound(0);
        camera.remove("code");
        camera.remove("linked");
        CameraRegistry loaded = CameraRegistry.load(saved, helper.getLevel().registryAccess());
        helper.assertTrue(loaded.visibleTo(owner).size() == 1, "Its owner lost it");
        helper.assertTrue(!loaded.visibleTo(owner).getFirst().code().isEmpty() && loaded.isDirty(), "It has no ID to keep");
        helper.succeed();
    }

    /** What a contraption does with it when it starts to move. */
    @GameTest(template = "empty")
    public static void aMovedCameraKeepsItsNameAndFriends(GameTestHelper helper) {
        UUID id = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        CompoundTag data = data(id, owner);
        put(helper, FIRST, Direction.UP, data);
        helper.startSequence().thenIdle(REPORTED).thenExecute(() -> {
            CameraRegistry registry = registry(helper);
            registry.link(registry.find(id), owner, "Alex");
            registry.update(registry.find(id).named("Bow").shared(false, Map.of(new UUID(0, 1), "Bea")));
            helper.setBlock(FIRST, Blocks.AIR);
            helper.assertTrue(registry.find(id) == null && registry.visibleTo(owner).isEmpty(), "A broken camera is still listed");
            put(helper, SECOND, Direction.UP, data);
        }).thenIdle(REPORTED).thenExecute(() -> {
            CameraRegistry.Camera camera = registry(helper).find(id);
            helper.assertTrue(camera != null && camera.name().equals("Bow") && camera.shared().size() == 1, "It lost its name or friends");
            helper.assertTrue(camera.block().equals(helper.absolutePos(SECOND)), "It is not where its block is");
        }).thenSucceed();
    }

    @GameTest(template = "empty")
    public static void aCopiedCameraIsAnotherOne(GameTestHelper helper) {
        UUID id = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        put(helper, FIRST, Direction.UP, data(id, owner));
        helper.startSequence().thenIdle(REPORTED)
                .thenExecute(() -> {
                    registry(helper).link(registry(helper).find(id), owner, "Alex");
                    put(helper, SECOND, Direction.UP, data(id, owner));
                })
                .thenIdle(REPORTED).thenExecute(() -> {
                    CameraBlockEntity copy = helper.getBlockEntity(SECOND);
                    CameraRegistry.Camera second = registry(helper).find(copy.id());
                    helper.assertTrue(registry(helper).visibleTo(owner).size() == 1, "The copy linked itself");
                    helper.assertTrue(!second.code().equals(registry(helper).find(id).code()), "The copy has the same ID");
                    registry(helper).link(second, owner, "Alex");
                    List<CameraRegistry.Camera> cameras = registry(helper).visibleTo(owner);
                    helper.assertTrue(cameras.size() == 2, "There are " + cameras.size() + " cameras");
                    helper.assertTrue(!cameras.get(0).name().equals(cameras.get(1).name()), "Both have the same name");
                    helper.assertTrue(registry(helper).find(id).block().equals(helper.absolutePos(FIRST)), "The copy took the place of the first");
                }).thenSucceed();
    }

    @GameTest(template = "empty")
    public static void camerasTurnAsFarAsTheyGo(GameTestHelper helper) {
        CameraBlockEntity wall = put(helper, FIRST, Direction.SOUTH, new CompoundTag());
        wall.aim(170, 200, 100);
        helper.assertTrue(wall.yaw() == 100 && wall.pitch() == 85 && wall.zoom() == CameraBlockEntity.MAX_ZOOM,
                "Went to " + wall.yaw() + ", " + wall.pitch() + ", " + wall.zoom());
        wall.aim(Float.NaN, 0, 1);
        helper.assertTrue(wall.pitch() == 85, "Took an angle that is not a number");
        CameraBlockEntity ground = put(helper, SECOND, Direction.UP, new CompoundTag());
        ground.aim(170, -10, 2);
        helper.assertTrue(ground.yaw() == 170 && ground.pitch() == -10 && ground.zoom() == 2, "A camera on the ground does not turn all the way");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void looksSurviveSavingAndSending(GameTestHelper helper) {
        PhoneCase colors = new PhoneCase(true, 0x102030, 3, 0xA0B0C0, "f".repeat(Back.CAMERA.pixels()));
        BlockState log = Blocks.OAK_LOG.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X);
        CameraLook look = new CameraLook(colors, Optional.of(log));
        helper.assertTrue(look.block().isPresent() && look.colors().drawing().length() == Back.CAMERA.pixels(), "a good look was corrected");
        ByteBuf buffer = Unpooled.buffer();
        CameraLook.STREAM_CODEC.encode(buffer, look);
        helper.assertTrue(CameraLook.STREAM_CODEC.decode(buffer).equals(look), "changed by sending");
        for (Block block : new Block[] {Blocks.WATER, Blocks.CHEST, Blocks.BARRIER, Blocks.AIR, Blocks.POPPY}) {
            helper.assertTrue(look.withBlock(Optional.of(block.defaultBlockState())).block().isEmpty(), "camouflaged as " + block);
        }

        UUID owner = UUID.randomUUID();
        CameraRegistry registry = new CameraRegistry();
        registry.update(new CameraRegistry.Camera(UUID.randomUUID(), owner, "Alex", "Door", "ABCD-EFGH", true, false, Map.of(), Level.OVERWORLD, BlockPos.ZERO, Vec3.ZERO, 0, look));
        CompoundTag saved = registry.save(new CompoundTag(), helper.getLevel().registryAccess());
        helper.assertTrue(CameraRegistry.load(saved, helper.getLevel().registryAccess()).visibleTo(owner).getFirst().look().equals(look), "changed by saving");
        // The block of a mod that is gone.
        saved.getList("cameras", Tag.TAG_COMPOUND).getCompound(0).getCompound("look").getCompound("block").putString("Name", "gone:block");
        CameraLook left = CameraRegistry.load(saved, helper.getLevel().registryAccess()).visibleTo(owner).getFirst().look();
        helper.assertTrue(left.colors().equals(colors), "a missing block took the rest with it");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aCameraMatchesItsWallAndKeepsItWhenItMoves(GameTestHelper helper) {
        UUID id = UUID.randomUUID();
        BlockState log = Blocks.OAK_LOG.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X);
        helper.setBlock(FIRST.below(), log);
        put(helper, FIRST, Direction.UP, data(id, UUID.randomUUID()));
        helper.startSequence().thenIdle(REPORTED).thenExecute(() -> {
            CameraRegistry registry = registry(helper);
            helper.assertTrue(registry.matchWall(helper.getLevel().getServer(), registry.find(id)), "it did not match");
            helper.assertTrue(registry.find(id).look().block().equals(Optional.of(log)), "it is not turned like its wall");
            CameraBlockEntity camera = helper.getBlockEntity(FIRST);
            CompoundTag data = camera.saveWithFullMetadata(helper.getLevel().registryAccess());
            helper.setBlock(FIRST, Blocks.AIR);
            CameraBlockEntity moved = put(helper, SECOND, Direction.UP, data);
            helper.assertTrue(moved.look().block().equals(Optional.of(log)), "the moved one looks different");
        }).thenIdle(REPORTED).thenExecute(() ->
                helper.assertTrue(registry(helper).find(id).look().block().equals(Optional.of(log)), "the list forgot it")).thenSucceed();
    }
}
