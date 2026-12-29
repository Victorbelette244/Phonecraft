package com.phonecraft.camera;

import com.mojang.authlib.GameProfile;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.phonecraft.tv.MovingStructures;
import java.security.SecureRandom;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

/** Every camera of the server, also those in chunks that are not loaded: where it is and who may watch it. */
public final class CameraRegistry extends SavedData {
    public static final int MAX_PER_PLAYER = 64;
    public static final int MAX_NAME = 24;
    public static final int MAX_SHARED = 64;

    /** Without those that look like another one. */
    private static final String CODE_CHARACTERS = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final int CODE_LENGTH = 8;
    private static final SecureRandom RANDOM = new SecureRandom();

    private static final String FILE = "phonecraft_cameras";
    /** How long a camera whose block is gone is remembered, in case the block turns up elsewhere. */
    private static final long KEEP_LOST_MILLIS = 3_600_000;

    /**
     * A camera. The block is where it is stored, which on a moving structure is not where it appears; that is the place.
     * The time at which its block went missing is 0 while it is there. Whoever types in the code, which players know as
     * the ID of the camera, is linked to it: its owner by the flag, and others by being among those it is shared with.
     */
    public record Camera(UUID id, UUID owner, String ownerName, String name, String code, boolean linked, boolean everyone, Map<UUID, String> shared,
            ResourceKey<Level> dimension, BlockPos block, Vec3 place, long lostAt, CameraLook look) {
        static final Codec<Camera> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("id").forGetter(Camera::id),
                UUIDUtil.CODEC.fieldOf("owner").forGetter(Camera::owner),
                Codec.STRING.fieldOf("owner_name").forGetter(Camera::ownerName),
                Codec.STRING.fieldOf("name").forGetter(Camera::name),
                Codec.STRING.optionalFieldOf("code", "").forGetter(Camera::code),
                Codec.BOOL.optionalFieldOf("linked", true).forGetter(Camera::linked), // Those of older versions were linked by placing them.
                Codec.BOOL.fieldOf("everyone").forGetter(Camera::everyone),
                Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.STRING).fieldOf("shared").forGetter(Camera::shared),
                ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(Camera::dimension),
                BlockPos.CODEC.fieldOf("block").forGetter(Camera::block),
                Vec3.CODEC.fieldOf("place").forGetter(Camera::place),
                Codec.LONG.fieldOf("lost_at").forGetter(Camera::lostAt),
                CameraLook.CODEC.lenientOptionalFieldOf("look", CameraLook.NEW).forGetter(Camera::look)
        ).apply(instance, Camera::new));

        public Camera {
            shared = Map.copyOf(shared);
        }

        /** Its owner sees it once they link it, like anyone else. */
        public boolean isFor(UUID player) {
            return owner.equals(player) ? linked : everyone || shared.containsKey(player);
        }

        public Camera named(String newName) {
            return new Camera(id, owner, ownerName, newName, code, linked, everyone, shared, dimension, block, place, lostAt, look);
        }

        public Camera shared(boolean withEveryone, Map<UUID, String> with) {
            return new Camera(id, owner, ownerName, name, code, linked, withEveryone, with, dimension, block, place, lostAt, look);
        }

        /** With another code for linking it, or for its owner linked or not. */
        Camera linked(String newCode, boolean byOwner) {
            return new Camera(id, owner, ownerName, name, newCode, byOwner, everyone, shared, dimension, block, place, lostAt, look);
        }

        Camera looking(CameraLook newLook) {
            return new Camera(id, owner, ownerName, name, code, linked, everyone, shared, dimension, block, place, lostAt, newLook);
        }

        Camera at(ResourceKey<Level> newDimension, BlockPos newBlock, Vec3 newPlace, long newLostAt) {
            return new Camera(id, owner, ownerName, name, code, linked, everyone, shared, newDimension, newBlock, newPlace, newLostAt, look);
        }

        boolean isAt(ResourceKey<Level> otherDimension, BlockPos pos) {
            return dimension.equals(otherDimension) && block.equals(pos);
        }
    }

    private final Map<UUID, Camera> cameras = new HashMap<>();

    public static CameraRegistry get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(CameraRegistry::new, CameraRegistry::load), FILE);
    }

    /** Null if there is none, or if its block is gone. */
    public Camera find(UUID id) {
        Camera camera = cameras.get(id);
        return camera == null || camera.lostAt != 0 ? null : camera;
    }

    /** The cameras that a player may watch, their own first. */
    public List<Camera> visibleTo(UUID player) {
        return cameras.values().stream().filter(camera -> camera.lostAt == 0 && camera.isFor(player))
                .sorted(Comparator.comparing((Camera camera) -> !camera.owner.equals(player)).thenComparing(Camera::ownerName)
                        .thenComparing(Camera::name, String.CASE_INSENSITIVE_ORDER).thenComparing(Camera::id)).toList();
    }

    private long count(UUID owner) {
        return cameras.values().stream().filter(camera -> camera.lostAt == 0 && camera.owner.equals(owner)).count();
    }

    boolean hasRoom(UUID owner) {
        return count(owner) < MAX_PER_PLAYER;
    }

    Camera place(CameraBlockEntity block, GameProfile owner) {
        return add(block, owner.getId(), owner.getName());
    }

    private Camera add(CameraBlockEntity block, UUID owner, String ownerName) {
        int number = 1;
        while (isNameUsed(owner, "Camera " + number)) {
            number++;
        }
        Camera camera = new Camera(block.id(), owner, ownerName, "Camera " + number, newCode(), false, false, Map.of(),
                block.getLevel().dimension(), block.getBlockPos(), placeOf(block), 0, block.look());
        update(camera);
        return camera;
    }

    private String newCode() {
        while (true) {
            StringBuilder code = new StringBuilder();
            for (int i = 0; i < CODE_LENGTH; i++) {
                code.append(i == CODE_LENGTH / 2 ? "-" : "").append(CODE_CHARACTERS.charAt(RANDOM.nextInt(CODE_CHARACTERS.length())));
            }
            if (cameras.values().stream().noneMatch(camera -> camera.code.contentEquals(code))) {
                return code.toString();
            }
        }
    }

    /** The camera with this code, however it is typed, or null. */
    public Camera findByCode(String typed) {
        String code = typed.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        return code.length() != CODE_LENGTH ? null : cameras.values().stream()
                .filter(camera -> camera.lostAt == 0 && camera.code.replace("-", "").equals(code)).findFirst().orElse(null);
    }

    /** Shows a camera in the app of a player from now on. Returns false if too many others have it already. */
    public boolean link(Camera camera, UUID player, String playerName) {
        if (camera.owner.equals(player)) {
            update(camera.linked(camera.code, true));
            return true;
        }
        if (camera.shared.size() >= MAX_SHARED && !camera.shared.containsKey(player)) {
            return false;
        }
        Map<UUID, String> shared = new HashMap<>(camera.shared);
        shared.put(player, playerName);
        update(camera.shared(camera.everyone, shared));
        return true;
    }

    public void unlink(Camera camera, UUID player) {
        if (camera.owner.equals(player)) {
            update(camera.linked(camera.code, false));
        } else {
            Map<UUID, String> shared = new HashMap<>(camera.shared);
            shared.remove(player);
            update(camera.shared(camera.everyone, shared));
        }
    }

    /** Gives it a new code, and takes it away from everyone but its owner. */
    public void renewCode(Camera camera) {
        update(camera.shared(false, Map.of()).linked(newCode(), camera.linked));
    }

    private boolean isNameUsed(UUID owner, String name) {
        return cameras.values().stream().anyMatch(camera -> camera.lostAt == 0 && camera.owner.equals(owner) && camera.name.equals(name));
    }

    public void update(Camera camera) {
        cameras.put(camera.id, camera);
        setDirty();
    }

    /** Forgets a camera. If its block is still somewhere, that adds it again when it is loaded. */
    public void remove(UUID id) {
        if (cameras.remove(id) != null) {
            setDirty();
        }
    }

    private static Vec3 placeOf(CameraBlockEntity block) {
        return MovingStructures.toWorld(block.getLevel(), block.getBlockPos().getCenter());
    }

    /** A loaded block says that it is there. */
    void report(CameraBlockEntity block) {
        Camera known = cameras.get(block.id());
        ServerLevel level = (ServerLevel) block.getLevel();
        if (known != null && known.lostAt == 0 && !known.isAt(level.dimension(), block.getBlockPos()) && isThere(level.getServer(), known)) {
            block.renew(); // It was copied with its data, by a schematic for example.
            known = null;
        }
        if (known == null) {
            if (hasRoom(block.owner())) {
                add(block, block.owner(), block.ownerName());
            }
            return;
        }
        if (!known.look.equals(block.look())) {
            known = known.looking(block.look());
            update(known);
        }
        Vec3 place = placeOf(block);
        if (known.lostAt != 0 || !known.isAt(level.dimension(), block.getBlockPos()) || known.place.distanceToSqr(place) > 0.25) {
            update(known.at(level.dimension(), block.getBlockPos(), place, 0));
        }
    }

    /** Changes how a camera looks, or returns false if its block cannot be found. */
    public boolean setLook(MinecraftServer server, Camera camera, UnaryOperator<CameraLook> change) {
        CameraBlockEntity block = blockOf(server, camera);
        if (block == null) {
            return false;
        }
        block.setLook(change.apply(block.look()));
        update(camera.looking(block.look()));
        return true;
    }

    /** Gives it the texture of the block that it hangs on. Returns false if that has none, or if the camera cannot be found. */
    public boolean matchWall(MinecraftServer server, Camera camera) {
        CameraBlockEntity block = blockOf(server, camera);
        Optional<BlockState> wall = block == null ? Optional.empty() : block.wall().filter(CameraLook::canBe);
        return wall.isPresent() && setLook(server, camera, look -> look.withBlock(wall));
    }

    /** Loads the chunk if it has to. */
    private static CameraBlockEntity blockOf(MinecraftServer server, Camera camera) {
        ServerLevel level = server.getLevel(camera.dimension);
        return level != null && level.getBlockEntity(camera.block) instanceof CameraBlockEntity block && camera.id.equals(block.id()) ? block : null;
    }

    private static boolean isThere(MinecraftServer server, Camera camera) {
        ServerLevel level = server.getLevel(camera.dimension);
        return level != null && level.isLoaded(camera.block)
                && level.getBlockEntity(camera.block) instanceof CameraBlockEntity block && camera.id.equals(block.id());
    }

    void lose(UUID id, ResourceKey<Level> dimension, BlockPos pos) {
        Camera camera = cameras.get(id);
        if (camera != null && camera.isAt(dimension, pos)) {
            update(camera.at(dimension, pos, camera.place, System.currentTimeMillis()));
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("cameras", Camera.CODEC.listOf().encodeStart(NbtOps.INSTANCE, List.copyOf(cameras.values())).getOrThrow());
        return tag;
    }

    public static CameraRegistry load(CompoundTag tag, HolderLookup.Provider registries) {
        CameraRegistry registry = new CameraRegistry();
        long now = System.currentTimeMillis();
        for (Camera camera : Camera.CODEC.listOf().parse(NbtOps.INSTANCE, tag.get("cameras")).getOrThrow()) {
            if (camera.lostAt == 0 || now - camera.lostAt < KEEP_LOST_MILLIS) {
                if (camera.code.isEmpty()) {
                    camera = camera.linked(registry.newCode(), camera.linked);
                    registry.setDirty();
                }
                registry.cameras.put(camera.id, camera);
            }
        }
        return registry;
    }
}
