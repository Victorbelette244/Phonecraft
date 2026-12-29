package com.phonecraft.client.map;

import com.mojang.logging.LogUtils;
import com.phonecraft.PhoneItem;
import com.phonecraft.map.Land;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.loading.FMLPaths;
import org.slf4j.Logger;

/**
 * The ground seen from above, wherever the player went with a phone. It is kept on the player's own computer, in one
 * file for each square of 256 by 256 blocks. Every block is a byte in the format of the game's own maps, 0 if unknown.
 * A second file has the outside of the chunks, for the view from the side and for finding a way.
 */
public final class ExploredMap {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int SIZE = 256;
    private static final int CHUNKS = SIZE / 16;
    private static final int MAX_LOADED = 80;
    private static final int CHUNKS_PER_TICK = 3;
    private static final int MAX_DISTANCE = 10;
    private static final int TICKS_BETWEEN_SAVES = 600;
    /** How far above the player's feet the search for the floor starts in the Nether, which has a roof. */
    private static final int HEADROOM = 6;

    private static final class Region {
        final byte[] colors = new byte[SIZE * SIZE];
        final ChunkModel[] chunks = new ChunkModel[CHUNKS * CHUNKS];
        boolean changed;
        long used;
    }

    private static final Map<ChunkPos, Region> REGIONS = new HashMap<>();
    private static Region recent;
    private static int recentX;
    private static int recentZ;
    private static Path folder;
    private static int step;
    private static int ticks;

    private ExploredMap() {}

    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null || !player.getInventory().contains(stack -> stack.getItem() instanceof PhoneItem)) {
            return;
        }
        openFolder(minecraft);
        int distance = Math.min(MAX_DISTANCE, minecraft.options.getEffectiveRenderDistance());
        int width = 2 * distance + 1;
        for (int i = 0, scanned = 0; i < width * width && scanned < CHUNKS_PER_TICK; i++) {
            step = (step + 1) % (width * width);
            int x = player.chunkPosition().x + step % width - distance;
            int z = player.chunkPosition().z + step / width - distance;
            LevelChunk chunk = minecraft.level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
            if (chunk != null) {
                scan(minecraft.level, chunk, player.getBlockY() + HEADROOM);
                scanned++;
            }
        }
        Navigator.tick(player);
        if (++ticks % TICKS_BETWEEN_SAVES == 0) {
            save();
        }
    }

    /** Switches files when the player enters another world or dimension. */
    private static void openFolder(Minecraft minecraft) {
        String world = minecraft.getSingleplayerServer() != null
                ? "local-" + minecraft.getSingleplayerServer().getWorldPath(LevelResource.ROOT).normalize().getFileName()
                : "server-" + (minecraft.getCurrentServer() == null ? "unknown" : minecraft.getCurrentServer().ip);
        Path wanted = FMLPaths.GAMEDIR.get().resolve("phonecraft").resolve("maps").resolve(safeName(world))
                .resolve(safeName(minecraft.level.dimension().location().toString()));
        if (!wanted.equals(folder)) {
            close();
            folder = wanted;
        }
    }

    private static String safeName(String name) {
        return name.replaceAll("[^A-Za-z0-9_-]", "_");
    }

    // Reading the world

    private static void scan(ClientLevel level, LevelChunk chunk, int startUnderRoof) {
        int left = chunk.getPos().getMinBlockX();
        int top = chunk.getPos().getMinBlockZ();
        LevelChunk north = level.getChunkSource().getChunk(chunk.getPos().x, chunk.getPos().z - 1, ChunkStatus.FULL, false);
        BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();
        Region region = region(Math.floorDiv(left, SIZE), Math.floorDiv(top, SIZE));
        for (int x = left; x < left + 16; x++) {
            int previous = north == null ? Integer.MIN_VALUE : findGround(level, north, position.set(x, 0, top - 1), startUnderRoof);
            for (int z = top; z < top + 16; z++) {
                int height = findGround(level, chunk, position.set(x, 0, z), startUnderRoof);
                byte color = color(level, chunk, position, previous == Integer.MIN_VALUE ? 0 : height - previous);
                previous = height;
                int index = Math.floorMod(z, SIZE) * SIZE + Math.floorMod(x, SIZE);
                if (color != 0 && region.colors[index] != color) {
                    region.colors[index] = color;
                    region.changed = true;
                }
            }
        }
        ChunkModel model = ChunkScanner.scan(level, chunk, startUnderRoof);
        int place = (chunk.getPos().z & CHUNKS - 1) * CHUNKS + (chunk.getPos().x & CHUNKS - 1);
        if (!model.isSameAs(region.chunks[place])) {
            region.chunks[place] = model;
            region.changed = true;
        }
    }

    /** Moves the position down to the highest block that shows on a map, and returns its height. */
    private static int findGround(ClientLevel level, LevelChunk chunk, BlockPos.MutableBlockPos position, int startUnderRoof) {
        int lowest = level.getMinBuildHeight();
        moveToTop(level, chunk, position, startUnderRoof);
        while (position.getY() > lowest && chunk.getBlockState(position).getMapColor(level, position) == MapColor.NONE) {
            position.move(0, -1, 0);
        }
        return position.getY();
    }

    /** Moves the position to the highest block, or in a dimension with a roof to air near the player's height. */
    static void moveToTop(ClientLevel level, LevelChunk chunk, BlockPos.MutableBlockPos position, int startUnderRoof) {
        int lowest = level.getMinBuildHeight();
        position.setY(chunk.getHeight(Heightmap.Types.WORLD_SURFACE, position.getX(), position.getZ()));
        if (level.dimensionType().hasCeiling()) {
            position.setY(Math.min(position.getY(), startUnderRoof));
            while (position.getY() > lowest && !chunk.getBlockState(position).isAir()) {
                position.move(0, -1, 0);
            }
            if (position.getY() == lowest) {
                position.setY(lowest - 1); // Solid all the way down, so there is no floor to show here.
            }
        }
    }

    /** Shades the ground by its slope and water by its depth, as the game's own maps do. */
    private static byte color(ClientLevel level, LevelChunk chunk, BlockPos.MutableBlockPos position, int slope) {
        BlockState state = chunk.getBlockState(position);
        MapColor color = state.getMapColor(level, position);
        if (color == MapColor.NONE) {
            return 0;
        }
        int checker = position.getX() + position.getZ() & 1;
        double light;
        if (color == MapColor.WATER) {
            int depth = 0;
            while (depth < 10 && position.getY() > level.getMinBuildHeight() && !chunk.getFluidState(position).isEmpty()) {
                position.move(0, -1, 0);
                depth++;
            }
            light = 2.1 - depth * 0.3 - checker * 0.6;
        } else {
            light = slope * 0.8 + (checker - 0.5) * 0.4;
        }
        MapColor.Brightness brightness = light > 0.6 ? MapColor.Brightness.HIGH
                : light < -0.6 ? MapColor.Brightness.LOW : MapColor.Brightness.NORMAL;
        return color.getPackedId(brightness);
    }

    // Regions

    /** The color of a block, or 0 if the player has not been near it. */
    static byte colorAt(int x, int z) {
        return folder == null ? 0 : region(Math.floorDiv(x, SIZE), Math.floorDiv(z, SIZE))
                .colors[Math.floorMod(z, SIZE) * SIZE + Math.floorMod(x, SIZE)];
    }

    /** The outside of the chunk with this block, or null if the player has not been near it. */
    static ChunkModel chunkAt(int x, int z) {
        return folder == null ? null : region(x >> 8, z >> 8).chunks[(z >> 4 & CHUNKS - 1) * CHUNKS + (x >> 4 & CHUNKS - 1)];
    }

    static int landAt(int x, int z) {
        ChunkModel chunk = chunkAt(x, z);
        return chunk == null ? Land.UNKNOWN : chunk.land[(z & 15) * 16 + (x & 15)];
    }

    private static Region region(int x, int z) {
        if (recent != null && recentX == x && recentZ == z) {
            return recent;
        }
        ChunkPos key = new ChunkPos(x, z);
        Region region = REGIONS.get(key);
        if (region == null) {
            region = load(key);
            if (REGIONS.size() >= MAX_LOADED) {
                save();
                REGIONS.entrySet().stream().min(Map.Entry.comparingByValue((a, b) -> Long.compare(a.used, b.used)))
                        .map(Map.Entry::getKey).ifPresent(REGIONS::remove);
            }
            REGIONS.put(key, region);
        }
        region.used = ticks;
        recent = region;
        recentX = x;
        recentZ = z;
        return region;
    }

    private static Path file(ChunkPos region) {
        return folder.resolve(region.x + "_" + region.z + ".map");
    }

    private static Path modelFile(ChunkPos region) {
        return folder.resolve(region.x + "_" + region.z + ".model");
    }

    private static Region load(ChunkPos key) {
        Region region = new Region();
        Path file = file(key);
        if (Files.exists(file)) {
            try (InputStream in = new GZIPInputStream(Files.newInputStream(file))) {
                in.readNBytes(region.colors, 0, region.colors.length);
            } catch (IOException e) {
                LOGGER.error("Could not read map {}", file, e);
            }
        }
        file = modelFile(key);
        if (Files.exists(file)) {
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file))))) {
                for (int i = 0; i < region.chunks.length; i++) {
                    region.chunks[i] = in.readBoolean() ? ChunkModel.read(in) : null;
                }
            } catch (IOException e) {
                LOGGER.error("Could not read map {}", file, e);
            }
        }
        return region;
    }

    private static void save() {
        REGIONS.forEach((key, region) -> {
            if (!region.changed) {
                return;
            }
            region.changed = false;
            try {
                Files.createDirectories(folder);
                try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(file(key)))) {
                    out.write(region.colors);
                }
                try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(
                        new GZIPOutputStream(Files.newOutputStream(modelFile(key)))))) {
                    for (ChunkModel chunk : region.chunks) {
                        out.writeBoolean(chunk != null);
                        if (chunk != null) {
                            chunk.write(out);
                        }
                    }
                }
            } catch (IOException e) {
                LOGGER.error("Could not save map {}", file(key), e);
            }
        });
    }

    /** Saves and forgets everything, when the player leaves the world. */
    public static void close() {
        save();
        REGIONS.clear();
        recent = null;
        Navigator.stop();
        BlockLooks.clear();
        folder = null;
    }
}
