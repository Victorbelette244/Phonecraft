package com.phonecraft.client.game;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.phonecraft.PhoneCraft;
import com.phonecraft.client.AppArea;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.game.Shape;
import com.phonecraft.game.party.PartyGame;
import com.phonecraft.game.sky.Block;
import com.phonecraft.game.sky.IslandShape;
import com.phonecraft.game.sky.Islands;
import com.phonecraft.game.sky.SkyGame;
import com.phonecraft.game.sky.SkyParty;
import com.phonecraft.game.sky.SkyPictures;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

/** Skylots: digging, building and gliding on islands in the sky. */
public final class SkylotsView extends GameView implements SkyGame.Events {
    private static final int ACROSS = Islands.SIZE / IslandShape.CUBE;
    private static final int UP = (Islands.HEIGHT + IslandShape.CUBE - 1) / IslandShape.CUBE;
    private static final int CUBES_PER_FRAME = 12;
    private static final int SLOT = 14;
    private static final int CLOUDS = 130;
    private static final int CLOUD_FIELD = 420;
    /** On so many islands of others, what the player has there is kept. */
    private static final int MAX_VISITS = 6;

    private static final int DAY_TOP = 0xFF3FA7E8;
    private static final int DAY_LOW = 0xFFCDF1F5;
    private static final int DUSK_TOP = 0xFF6A5BC2;
    private static final int DUSK_LOW = 0xFFFFA98A;
    private static final int NIGHT_TOP = 0xFF0E1236;
    private static final int NIGHT_LOW = 0xFF3A3A7C;

    private enum Page { MAIN, CRAFT, NEW }

    private static final class Bit {
        float x, y, z, speedX, speedY, speedZ, age;
        int color;
    }

    private final ResourceLocation picturesId = PhoneCraft.id("skylots_blocks_" + id);
    private SkyGame game;
    /** The others on these islands, or null. */
    private SkyParty party;
    /** The player's own islands, while they visit those of someone else. */
    private SkyGame ownGame;
    /** What the player has on the islands of others, by their seed. The last visit is the last one. */
    private final Map<Long, String> visits = new LinkedHashMap<>();
    private Page page = Page.MAIN;
    private DynamicTexture pictures;
    private int[] pixels;
    private final Mesh[] day = new Mesh[ACROSS * ACROSS * UP];
    private final Mesh[] night = new Mesh[day.length];
    /** Which cubes look different from their mesh. */
    private final BitSet old = new BitSet();
    private List<IslandShape.Glow> glows = List.of();
    private final Shape shape = new Shape();
    private final Shape nightShape = new Shape();
    private final Mesh moving = new Mesh(false, VertexBuffer.Usage.DYNAMIC);
    private final Mesh hand = new Mesh(true, VertexBuffer.Usage.DYNAMIC);
    private final Mesh sky = new Mesh(false, VertexBuffer.Usage.DYNAMIC);
    private final Mesh clouds = new Mesh(false, VertexBuffer.Usage.STATIC);
    private boolean hasClouds;
    private final List<Bit> bits = new ArrayList<>();
    private final Random random = new Random();
    private double clock;
    private float swing;
    private float untilDigSound;

    public SkylotsView(String name) {
        super(name);
    }

    // The game

    @Override
    void load(Map<String, String> saved) {
        for (String visit : saved.getOrDefault("visits", "").split(";")) {
            String[] parts = visit.split(":");
            if (parts.length == 2 && parts[0].matches("-?\\d{1,18}")) {
                visits.put(Long.parseLong(parts[0]), parts[1]);
            }
        }
        start(SkyGame.load(saved, this));
    }

    private void start(SkyGame next) {
        game = next == null ? new SkyGame(random.nextInt(1_000_000), false, this) : next;
        old.set(0, day.length);
        findGlows();
        bits.clear();
    }

    @Override
    Map<String, String> save() {
        if (ownGame != null && party != null && party.isReady()) {
            visits.remove(game.world.seed);
            visits.put(game.world.seed, game.belongings());
            if (visits.size() > MAX_VISITS) {
                visits.remove(visits.keySet().iterator().next());
            }
        }
        Map<String, String> saved = (ownGame == null ? game : ownGame).save();
        if (saved != null && !visits.isEmpty()) {
            List<String> all = new ArrayList<>();
            visits.forEach((seed, belongings) -> all.add(seed + ":" + belongings));
            saved.put("visits", String.join(";", all));
        }
        return saved;
    }

    // With others

    @Override
    PartyGame partyGame() {
        return PartyGame.SKYLOTS;
    }

    @Override
    void partyStarted() {
        if (together.isHost()) {
            party = new SkyParty(together, game, this, null);
        } else {
            ownGame = game;
            page = Page.MAIN;
            pause();
            show(Component.translatable("phonecraft.party.coming"));
            party = new SkyParty(together, null, this, this::arrive);
        }
    }

    private void arrive(long seed, boolean free, String changes, float time, int stars) {
        if (party.isReady()) {
            store(); // The host has made a new world. This keeps what the player had in the one before.
        }
        start(SkyGame.visit(seed, free, changes, time, stars, visits.getOrDefault(seed, ""), together.self(), this));
        party.use(game);
        play();
    }

    @Override
    void friendCame(int index) {
        party.came(index);
    }

    @Override
    void friendWent(int index) {
        party.went(index);
    }

    @Override
    void partyEnded() {
        pause();
        store();
        party.close();
        party = null;
        page = Page.MAIN;
        if (ownGame != null) {
            SkyGame own = ownGame;
            ownGame = null;
            start(own);
        }
    }

    @Override
    void heard(int from, byte[] data) {
        party.hear(from, data);
    }

    @Override
    public void gift(int from, Block block, int count) {
        RingtonePlayer.note("bell", 14);
        show(Component.translatable("phonecraft.skylots.gift", together.name(from), count, blockName(block)));
    }

    private void give() {
        SkyParty.Friend friend = party == null ? null : party.friendInView();
        Block block = game.inHand();
        int count = friend == null ? 0 : party.give();
        if (count > 0) {
            RingtonePlayer.note("pling", 10);
            show(Component.translatable("phonecraft.skylots.gave", together.name(friend.index), count, blockName(block)));
        }
    }

    @Override
    void step(float seconds) {
        if (party != null && !party.isReady()) {
            return;
        }
        game.away = !isPlaying();
        SkyGame.Wishes wishes = game.wishes;
        wishes.forward = (isDown(GLFW.GLFW_KEY_W, GLFW.GLFW_KEY_UP) ? 1 : 0) - (isDown(GLFW.GLFW_KEY_S, GLFW.GLFW_KEY_DOWN) ? 1 : 0);
        wishes.right = (isDown(GLFW.GLFW_KEY_D, GLFW.GLFW_KEY_RIGHT) ? 1 : 0) - (isDown(GLFW.GLFW_KEY_A, GLFW.GLFW_KEY_LEFT) ? 1 : 0);
        wishes.jump = isDown(GLFW.GLFW_KEY_SPACE);
        wishes.down = isDown(GLFW.GLFW_KEY_LEFT_SHIFT);
        wishes.run = isDown(GLFW.GLFW_KEY_LEFT_CONTROL, GLFW.GLFW_KEY_LEFT_SHIFT);
        game.step(seconds);
        if (party != null) {
            party.step(seconds);
        }
        swing = wishes.dig || swing > 0 ? swing + seconds * 4 : 0;
        if (swing > 1) {
            swing = wishes.dig ? swing - 1 : 0;
        }
        untilDigSound -= seconds;
        if (game.dug() > 0.01F && untilDigSound < 0) {
            untilDigSound = 0.25F;
            RingtonePlayer.sound(SoundEvents.AMETHYST_BLOCK_HIT, 0.7F, 0.25F);
        }
        for (Bit bit : bits) {
            bit.age += seconds;
            bit.speedY -= 14 * seconds;
            bit.x += bit.speedX * seconds;
            bit.y += bit.speedY * seconds;
            bit.z += bit.speedZ * seconds;
        }
        bits.removeIf(bit -> bit.age > 0.7F);
    }

    @Override
    void look(float right, float down) {
        game.turn(right, down);
    }

    @Override
    void button(int button, boolean down) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            game.wishes.dig = down;
        } else if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            game.wishes.build = down;
        }
    }

    @Override
    void key(int key) {
        if (key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_9) {
            game.choose(key - GLFW.GLFW_KEY_1);
        } else if (key == GLFW.GLFW_KEY_E) {
            page = Page.CRAFT;
            pause();
        } else if (key == GLFW.GLFW_KEY_G) {
            give();
        }
    }

    @Override
    void scroll(int by) {
        game.choose(game.chosen - by);
    }

    // What happens in it

    private void markAround(int x, int y, int z) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    markOld(Math.floorDiv(x + dx, IslandShape.CUBE), Math.floorDiv(y + dy, IslandShape.CUBE), Math.floorDiv(z + dz, IslandShape.CUBE));
                }
            }
        }
    }

    private void markOld(int cubeX, int cubeY, int cubeZ) {
        if (cubeX >= 0 && cubeY >= 0 && cubeZ >= 0 && cubeX < ACROSS && cubeY < UP && cubeZ < ACROSS) {
            old.set((cubeY * ACROSS + cubeZ) * ACROSS + cubeX);
        }
    }

    private void findGlows() {
        List<IslandShape.Glow> found = new ArrayList<>();
        for (int y = 0; y < Islands.HEIGHT; y++) {
            for (int z = 0; z < Islands.SIZE; z++) {
                for (int x = 0; x < Islands.SIZE; x++) {
                    if (game.world.get(x, y, z).glows()) {
                        found.add(new IslandShape.Glow(x + 0.5F, y + 0.5F, z + 0.5F));
                    }
                }
            }
        }
        glows = found;
    }

    /** Light reaches into the cubes around. */
    private void changed(Block block, int x, int y, int z) {
        markAround(x, y, z);
        if (block.glows()) {
            findGlows();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        markOld(x / IslandShape.CUBE + dx, y / IslandShape.CUBE + dy, z / IslandShape.CUBE + dz);
                    }
                }
            }
        }
    }

    private void burst(int color, float x, float y, float z, int count, float speed) {
        for (int i = 0; i < count; i++) {
            Bit bit = new Bit();
            bit.x = x + (random.nextFloat() - 0.5F) * 0.7F;
            bit.y = y + (random.nextFloat() - 0.5F) * 0.7F;
            bit.z = z + (random.nextFloat() - 0.5F) * 0.7F;
            bit.speedX = (random.nextFloat() - 0.5F) * speed;
            bit.speedY = random.nextFloat() * speed;
            bit.speedZ = (random.nextFloat() - 0.5F) * speed;
            bit.color = Shape.scale(color, 0.8F + random.nextFloat() * 0.3F);
            bits.add(bit);
        }
    }

    private int color(Block block) {
        int tile = block.top;
        int at = (tile / IslandShape.TILES * 16 + 8) * SkyPictures.SIZE + tile % IslandShape.TILES * 16 + 2;
        return pixels == null || pixels[at] >>> 24 == 0 ? 0xFFBFE9EE : pixels[at];
    }

    private static SoundEvent soundOf(Block block) {
        return switch (block) {
            case MOSS, PETALS, LOAM -> SoundEvents.GRASS_BREAK;
            case SAND -> SoundEvents.SAND_BREAK;
            case TRUNK, PLANKS -> SoundEvents.CHERRY_WOOD_BREAK;
            case PUFF -> SoundEvents.WOOL_BREAK;
            case PANE, GLOWCAP, AMBER, STARITE -> SoundEvents.AMETHYST_BLOCK_BREAK;
            default -> SoundEvents.DEEPSLATE_BREAK;
        };
    }

    @Override
    public void broke(Block block, int x, int y, int z) {
        changed(block, x, y, z);
        burst(color(block), x + 0.5F, y + 0.5F, z + 0.5F, 14, 4);
        RingtonePlayer.sound(soundOf(block), 1.1F, 0.6F);
    }

    @Override
    public void placed(Block block, int x, int y, int z) {
        changed(block, x, y, z);
        RingtonePlayer.sound(soundOf(block), 0.8F, 0.5F);
    }

    @Override
    public void hurt() {
        RingtonePlayer.note("bass", 3);
    }

    @Override
    public void bounced() {
        RingtonePlayer.sound(SoundEvents.WOOL_HIT, 1.6F, 0.7F);
    }

    @Override
    public void starGiven(int stars) {
        RingtonePlayer.note("bell", Math.min(24, 8 + stars));
        burst(0xFF7BE8FF, Islands.MIDDLE + 0.5F, game.y + 2, Islands.MIDDLE + 0.5F, 30, 7);
        show(stars == SkyGame.STARS_WANTED ? text("lamp_full") : Component.translatable("phonecraft.skylots.lamp_star", stars, SkyGame.STARS_WANTED));
    }

    @Override
    public void gloomGone(float x, float y, float z) {
        burst(0xFF3B2F5C, x, y, z, 20, 5);
        RingtonePlayer.sound(SoundEvents.WOOL_BREAK, 0.6F, 0.4F);
    }

    @Override
    public void tell(String message) {
        show(text(message));
    }

    private static Component text(String key) {
        return Component.translatable("phonecraft.skylots." + key);
    }

    // Menu

    @Override
    Component title() {
        return page == Page.MAIN ? Component.literal("Skylots") : text(page == Page.CRAFT ? "craft" : "new");
    }

    @Override
    Component hint() {
        return text(switch (page) {
            case MAIN -> "controls";
            case CRAFT -> "craft_hint";
            case NEW -> "new_hint";
        });
    }

    @Override
    List<Choice> menu() {
        List<Choice> choices = new ArrayList<>();
        switch (page) {
            case MAIN -> {
                choices.add(new Choice(text("play"), true, this::play));
                choices.add(new Choice(text("craft"), !game.free, () -> page = Page.CRAFT));
                choices.add(new Choice(text("new"), ownGame == null, () -> page = Page.NEW));
                choices.add(together.entry());
                choices.add(new Choice(Component.translatable("phonecraft.game.quit"), true, this::quit));
            }
            case NEW -> {
                choices.add(new Choice(text("new_adventure"), true, () -> startNew(false)));
                choices.add(new Choice(text("new_free"), true, () -> startNew(true)));
                choices.add(new Choice(Component.translatable("phonecraft.game.back"), true, () -> page = Page.MAIN));
            }
            case CRAFT -> {
                for (SkyGame.Recipe recipe : SkyGame.Recipe.values()) {
                    choices.add(new Choice(label(recipe), game.canMake(recipe), () -> {
                        game.make(recipe);
                        RingtonePlayer.note("bit", 14);
                    }));
                }
                choices.add(new Choice(text("play"), true, () -> {
                    page = Page.MAIN;
                    play();
                }));
                choices.add(new Choice(Component.translatable("phonecraft.game.back"), true, () -> page = Page.MAIN));
            }
        }
        return choices;
    }

    private Component label(SkyGame.Recipe recipe) {
        String made = text("recipe." + recipe.name().toLowerCase(Locale.ROOT)).getString();
        if (game.hasMade(recipe)) {
            return Component.translatable("phonecraft.skylots.made", made);
        }
        List<String> parts = new ArrayList<>();
        recipe.parts().forEach((block, count) -> parts.add(count + " " + blockName(block).getString()));
        return Component.literal((recipe.count > 1 ? recipe.count + " " : "") + made + ": " + String.join(" ", parts));
    }

    private static Component blockName(Block block) {
        return text("block." + block.name().toLowerCase(Locale.ROOT));
    }

    private void startNew(boolean free) {
        start(new SkyGame(random.nextInt(1_000_000), free, this));
        if (party != null) {
            party.use(game);
        }
        store();
        page = Page.MAIN;
        play();
    }

    @Override
    boolean menuBack() {
        boolean back = page != Page.MAIN;
        page = Page.MAIN;
        return back;
    }

    // Drawing

    @Override
    void draw(GuiGraphics graphics, float seconds, boolean playing) {
        clock += seconds;
        prepare();
        float eyeY = game.y + SkyGame.EYES + (playing ? (float) Math.sin(game.walked * 2.2) * 0.05F : 0);
        Matrix4f view = new Matrix4f().rotateX(game.pitch).rotateY(game.yaw);
        Matrix4f placed = new Matrix4f(view).translate(-game.x, -eyeY, -game.z);
        painter.draw(graphics, view, game.isGliding() ? 82 : 72, 0.05F, 700, (turned, projection) -> {
            drawSky(turned, projection, eyeY);
            float light = game.daylight();
            float red = 0.3F + 0.7F * light;
            float green = 0.33F + 0.67F * light;
            float blue = 0.55F + 0.45F * light;
            RenderSystem.setShaderTexture(0, pictures.getId());
            Mesh.light(red, green, blue);
            for (Mesh mesh : day) {
                if (mesh != null) {
                    mesh.draw(placed, projection);
                }
            }
            if (light < 1) {
                ScenePainter.addLight(true);
                Mesh.light(1 - light, 1 - light, 1 - light);
                for (Mesh mesh : night) {
                    if (mesh != null) {
                        mesh.draw(placed, projection);
                    }
                }
                ScenePainter.addLight(false);
            }
            Mesh.light(red, green, blue);
            shape.clear();
            addMoving();
            moving.set(shape);
            moving.draw(placed, projection);
            Mesh.light(1, 1, 1);
            drawBeam(placed, projection);
            if (party != null) {
                for (SkyParty.Friend friend : party.friends()) {
                    if (friend.here) {
                        addTag(placed, projection, friend.x, friend.y + 2.1F, friend.z, friend.index, friend.away);
                    }
                }
            }
            RenderSystem.clear(256, Minecraft.ON_OSX); // The hand is in front of everything.
            Mesh.light(red, green, blue);
            drawHand(projection);
        });
        if (playing) {
            drawHud(graphics);
        }
    }

    private void prepare() {
        if (pictures == null) {
            pixels = SkyPictures.paint();
            NativeImage image = new NativeImage(SkyPictures.SIZE, SkyPictures.SIZE, false);
            for (int i = 0; i < pixels.length; i++) {
                int color = pixels[i];
                image.setPixelRGBA(i % SkyPictures.SIZE, i / SkyPictures.SIZE, color & 0xFF00FF00 | color >> 16 & 0xFF | (color & 0xFF) << 16);
            }
            pictures = new DynamicTexture(image);
            Minecraft.getInstance().getTextureManager().register(picturesId, pictures);
        }
        // The cube of the player comes first, so that a change shows at once.
        int own = (Math.clamp((int) game.y / IslandShape.CUBE, 0, UP - 1) * ACROSS + Math.clamp((int) game.z / IslandShape.CUBE, 0, ACROSS - 1)) * ACROSS
                + Math.clamp((int) game.x / IslandShape.CUBE, 0, ACROSS - 1);
        if (old.get(own)) {
            rebuild(own);
        }
        int left = CUBES_PER_FRAME;
        for (int i = old.nextSetBit(0); i >= 0 && left > 0; i = old.nextSetBit(i + 1), left--) {
            rebuild(i);
        }
    }

    private void rebuild(int cube) {
        old.clear(cube);
        if (day[cube] == null) {
            day[cube] = new Mesh(true, VertexBuffer.Usage.STATIC);
            night[cube] = new Mesh(true, VertexBuffer.Usage.STATIC);
        }
        IslandShape.build(game.world, cube % ACROSS, cube / ACROSS / ACROSS, cube / ACROSS % ACROSS, glows, shape, nightShape);
        day[cube].set(shape);
        night[cube].set(nightShape);
    }

    /** Between day and night, the colors of dusk. */
    private static int sky(float light, int day, int dusk, int night) {
        return light > 0.5F ? Shape.mix(dusk, day, light * 2 - 1) : Shape.mix(night, dusk, light * 2);
    }

    private void drawSky(Matrix4f turned, Matrix4f projection, float eyeY) {
        float light = game.daylight();
        int top = sky(light, DAY_TOP, DUSK_TOP, NIGHT_TOP);
        int low = sky(light, DAY_LOW, DUSK_LOW, NIGHT_LOW);
        shape.clear();
        float[] heights = {-90, -4, 6, 20, 45, 90};
        float[] shares = {0, 0, 0.12F, 0.5F, 0.85F, 1};
        for (int ring = 0; ring < 5; ring++) {
            for (int side = 0; side < 16; side++) {
                skyCorner(side, heights[ring], Shape.mix(low, top, shares[ring]));
                skyCorner(side + 1, heights[ring], Shape.mix(low, top, shares[ring]));
                skyCorner(side + 1, heights[ring + 1], Shape.mix(low, top, shares[ring + 1]));
                skyCorner(side, heights[ring + 1], Shape.mix(low, top, shares[ring + 1]));
            }
        }
        sky.set(shape);
        RenderSystem.depthMask(false);
        Mesh.light(1, 1, 1);
        sky.draw(turned, projection);

        // The sun, a moon with a ring, and the stars go around together.
        shape.clear();
        Matrix4f around = new Matrix4f(turned).rotateY(0.5F).rotateX(-(float) (game.time() * Math.PI * 2));
        disc(0xFFFFE9A8, 0, 13, -1, 24);
        disc(0xFFFFFBEA, 0, 10, -1, 24);
        if (light < 0.9F) {
            Random stars = new Random(5);
            for (int i = 0; i < 240; i++) {
                shape.place.identity().rotateY(stars.nextFloat() * 6.28F).rotateX(stars.nextFloat() * 6.28F);
                float size = 0.25F + stars.nextFloat() * 0.4F;
                int color = Shape.mix(top, i % 5 == 0 ? 0xFFFFD6F0 : 0xFFFFFFFF, (1 - light) * (0.4F + stars.nextFloat() * 0.6F));
                shape.bright(color, 0, -size, -150, size, 0, -150, 0, size, -150, -size, 0, -150);
            }
            shape.place.identity();
        }
        disc(0xFFB9A8F0, 0, 9, 1, 24);
        disc(0xFFE9E2FF, 0, 7, 1, 24);
        sky.set(shape);
        sky.draw(around, projection);
        RenderSystem.depthMask(true);

        if (!hasClouds) {
            hasClouds = true;
            shape.clear();
            Random random = new Random(11);
            for (int i = 0; i < CLOUDS; i++) {
                float x = random.nextFloat() * CLOUD_FIELD;
                float z = (random.nextFloat() - 0.5F) * CLOUD_FIELD;
                float y = -random.nextFloat() * 10;
                for (int puff = 0; puff < 3; puff++) {
                    float size = 5 + random.nextFloat() * 8;
                    float px = x + puff * 7 + random.nextFloat() * 3;
                    float pz = z + random.nextFloat() * 8;
                    for (int copy = -1; copy <= 0; copy++) {
                        float cx = px + copy * CLOUD_FIELD;
                        shape.block(0xFFF1F4FF, 0xFFFFFFFF, cx - size, y, pz - size, cx + size, y + size * 0.4F, pz + size,
                                cx - size * 0.7F, pz - size * 0.7F, cx + size * 0.7F, pz + size * 0.7F);
                    }
                }
            }
            clouds.set(shape);
        }
        Mesh.light(((low >> 16 & 0xFF) / 255F + light) / 2, ((low >> 8 & 0xFF) / 255F + light) / 2, ((low & 0xFF) / 255F + light) / 2);
        clouds.draw(new Matrix4f(turned).translate(-game.x + Islands.MIDDLE + (float) (clock * 1.5 % CLOUD_FIELD), -eyeY - 16, -game.z + Islands.MIDDLE), projection);
    }

    private void skyCorner(int side, float height, int color) {
        double angle = side * Math.PI / 8;
        double up = Math.toRadians(height);
        shape.corner((float) (Math.sin(angle) * Math.cos(up) * 200), (float) Math.sin(up) * 200, (float) (Math.cos(angle) * Math.cos(up) * 200), 0, 0, color);
    }

    /** A round thing in the sky, before (-1) or behind (1) the one who looks. */
    private void disc(int color, float x, float radius, int side, int corners) {
        for (int i = 0; i < corners; i++) {
            double from = Math.PI * 2 * i / corners;
            double to = Math.PI * 2 * (i + 1) / corners;
            shape.bright(color, x, 0, side * 150, x + (float) Math.sin(from) * radius, (float) Math.cos(from) * radius, side * 150,
                    x + (float) Math.sin(to) * radius, (float) Math.cos(to) * radius, side * 150, x, 0, side * 150);
        }
    }

    private void addMoving() {
        for (Bit bit : bits) {
            float size = 0.07F * (1 - bit.age);
            shape.glow(bit.color, bit.x - size, bit.y - size, bit.z - size, bit.x + size, bit.y + size, bit.z + size);
        }
        game.glooms.forEach(gloom -> addGloom(gloom, game.x, game.z));
        if (party != null) {
            for (SkyParty.Friend friend : party.friends()) {
                if (friend.here) {
                    if (Math.hypot(friend.x - game.x, friend.z - game.z) > 0.6 || Math.abs(friend.y - game.y) > 1.6) { // Not from inside.
                        addFriend(friend);
                    }
                    friend.glooms.forEach(gloom -> addGloom(gloom, friend.x, friend.z));
                }
            }
        }
        SkyGame.Target target = game.target();
        if (target != null) {
            outline(target);
        }
    }

    /** It looks at the one it is after. */
    private void addGloom(SkyGame.Gloom gloom, float afterX, float afterZ) {
        float size = 0.42F + 0.05F * (float) Math.sin(gloom.age * 5);
        shape.place.translation(gloom.x, gloom.y + (float) Math.sin(gloom.age * 2) * 0.15F, gloom.z)
                .rotateY((float) Math.atan2(afterX - gloom.x, afterZ - gloom.z));
        shape.ball(0xFF6C56A0, 9, 0, 0, 0, size);
        for (int i = 0; i < 5; i++) {
            double angle = i * Math.PI * 2 / 5 + gloom.age;
            shape.ball(0xFF5A478A, 6, (float) Math.sin(angle) * 0.36F, -0.25F, (float) Math.cos(angle) * 0.36F, 0.18F);
        }
        for (int side = -1; side <= 1; side += 2) {
            shape.glow(0xFFFFF3A0, side * 0.16F - 0.06F, 0.02F, size * 0.8F, side * 0.16F + 0.06F, 0.18F, size * 0.8F + 0.12F);
        }
        shape.place.identity();
    }

    /** Another player: round boots, a thick coat in their color, mittens, and a cap with goggles. */
    private void addFriend(SkyParty.Friend friend) {
        int coat = Together.color(friend.index);
        int dark = Shape.scale(coat, 0.7F);
        float swing = friend.gliding ? 0.5F : (float) Math.sin(friend.walked * 2.2) * 0.6F;
        Matrix4f middle = new Matrix4f().translation(friend.x, friend.y, friend.z).rotateY(-friend.yaw);
        for (int side = -1; side <= 1; side += 2) {
            shape.place.set(middle).translate(side * 0.13F, 0.7F, 0).rotateX(side * swing);
            shape.column(0xFF3A3F63, 6, 0, 0, -0.55F, 0.1F, 0, 0.12F);
            shape.ball(0xFF8A5A44, 6, 0, -0.58F, -0.04F, 0.14F);
            boolean right = side > 0;
            float dig = right && friend.digging ? 1.2F + (float) Math.sin(clock * 14) * 0.5F : right && friend.block != Block.AIR ? 0.9F : -side * swing;
            shape.place.set(middle).translate(side * 0.31F, 1.22F, 0).rotateX(friend.gliding ? 2.8F : dig).rotateZ(side * 0.12F);
            shape.column(dark, 6, 0, 0, -0.42F, 0.09F, 0, 0.1F);
            shape.ball(0xFFFFC96B, 6, 0, -0.48F, 0, 0.1F);
            if (right && friend.digging && friend.pick > 0) {
                shape.box(0xFFEBC7A5, -0.03F, -0.52F, -0.5F, 0.03F, -0.46F, 0.1F);
                shape.box(friend.pick == 1 ? 0xFFD9A77F : friend.pick == 2 ? 0xFFACAAD2 : 0xFFFFB03B, -0.04F, -0.75F, -0.55F, 0.04F, -0.25F, -0.45F);
            } else if (right && friend.block != Block.AIR && !friend.gliding) {
                int color = color(friend.block);
                shape.block(color, Shape.scale(color, 1.1F), -0.13F, -0.8F, -0.13F, 0.13F, -0.54F, 0.13F, -0.13F, -0.13F, 0.13F, 0.13F);
            }
        }
        shape.place.set(middle);
        shape.column(coat, 8, 0, 0, 0.58F, 0.29F, 1.28F, 0.2F);
        shape.column(dark, 8, 0, 0, 0.56F, 0.3F, 0.66F, 0.3F);
        shape.column(0xFFFFF3D6, 8, 0, 0, 1.24F, 0.2F, 1.36F, 0.2F);
        shape.place.translate(0, 1.5F, 0).rotateX(-friend.pitch * 0.6F);
        shape.ball(0xFFF2C9A8, 8, 0, 0, 0, 0.22F);
        shape.column(dark, 8, 0, 0.02F, 0.03F, 0.24F, 0.2F, 0.18F);
        shape.box(0xFF3A3F63, -0.2F, 0.04F, -0.24F, 0.2F, 0.14F, -0.16F);
        for (int side = -1; side <= 1; side += 2) {
            shape.glow(0xFF9FF4FA, side * 0.09F - 0.06F, 0.05F, -0.26F, side * 0.09F + 0.06F, 0.13F, -0.23F);
            shape.glow(0xFF232838, side * 0.08F - 0.02F, -0.05F, -0.225F, side * 0.08F + 0.02F, 0.01F, -0.2F);
        }
        if (friend.gliding) {
            shape.place.set(middle);
            shape.face(0xFFFF8E7A, -1.7F, 1.9F, 0.4F, 0, 2.2F, -0.8F, 0, 2.25F, 0.5F, 0, 2.25F, 0.5F);
            shape.face(0xFFFFC96B, 0, 2.2F, -0.8F, 1.7F, 1.9F, 0.4F, 0, 2.25F, 0.5F, 0, 2.25F, 0.5F);
        }
        shape.place.identity();
    }

    /** Thin beams along the edges of the block that is looked at. They get thicker while it is being dug. */
    private void outline(SkyGame.Target target) {
        float e = 0.012F + 0.03F * game.dug();
        int color = Shape.mix(0xFF2A2F45, 0xFFFFE26B, game.dug());
        for (int a = 0; a < 2; a++) {
            for (int b = 0; b < 2; b++) {
                float x = target.x();
                float y = target.y();
                float z = target.z();
                shape.glow(color, x - e, y + a - e, z + b - e, x + 1 + e, y + a + e, z + b + e);
                shape.glow(color, x + a - e, y - e, z + b - e, x + a + e, y + 1 + e, z + b + e);
                shape.glow(color, x + a - e, y + b - e, z - e, x + a + e, y + b + e, z + 1 + e);
            }
        }
    }

    /** The light above the lamp grows with every star. */
    private void drawBeam(Matrix4f placed, Matrix4f projection) {
        if (game.stars == 0) {
            return;
        }
        float share = (float) game.stars / SkyGame.STARS_WANTED;
        shape.clear();
        float width = 0.12F + share * 0.5F;
        int color = Shape.scale(share == 1 ? 0xFFFFF0B0 : 0xFF7BE8FF, 0.35F + 0.1F * (float) Math.sin(clock * 3));
        float middle = Islands.MIDDLE + 0.5F;
        for (int i = 0; i < 2; i++) {
            shape.place.translation(middle, 0, middle).rotateY((float) clock * 0.4F + i * 0.785F);
            shape.glow(color, -width, 28, -width, width, 28 + 120 * share, width);
        }
        shape.place.identity();
        moving.set(shape);
        ScenePainter.addLight(true);
        moving.draw(placed, projection);
        ScenePainter.addLight(false);
    }

    private void drawHand(Matrix4f projection) {
        float reach = (float) Math.sin(Math.min(1, swing) * Math.PI);
        float sway = (float) Math.sin(game.walked * 1.1) * 0.02F;
        Block block = game.inHand();
        Matrix4f at = new Matrix4f().translate(0.62F - reach * 0.25F + sway, -0.52F + reach * 0.12F + Math.abs(sway), -1.05F - reach * 0.25F)
                .rotateY(-0.6F).rotateX(-reach * 0.9F);
        if (game.isGliding()) {
            shape.clear();
            shape.face(0xFFFF8E7A, -1.6F, 0.95F, -1.2F, 0, 1.2F, -1.9F, 0, 1.25F, -1.2F, 0, 1.25F, -1.2F);
            shape.face(0xFFFFC96B, 0, 1.2F, -1.9F, 1.6F, 0.95F, -1.2F, 0, 1.25F, -1.2F, 0, 1.25F, -1.2F);
            shape.box(0xFFEBC7A5, -0.6F, 0.42F, -1.3F, 0.6F, 0.46F, -1.26F);
            moving.set(shape);
            moving.draw(new Matrix4f(), projection);
        }
        if (game.count(block) > 0 && !game.wishes.dig) {
            shape.clear();
            int tile = block.side;
            int top = block.top;
            float size = 0.17F;
            float[][] faces = {{-1, -1, 1, 1, -1, 1, 1, 1, 1, -1, 1, 1, tile, 0.85F}, {-1, -1, -1, -1, -1, 1, -1, 1, 1, -1, 1, -1, tile, 0.65F},
                    {-1, 1, 1, 1, 1, 1, 1, 1, -1, -1, 1, -1, top, 1}, {1, -1, 1, 1, -1, -1, 1, 1, -1, 1, 1, 1, tile, 0.7F}};
            for (float[] face : faces) {
                for (int i = 0; i < 4; i++) {
                    shape.corner(face[i * 3] * size, face[i * 3 + 1] * size, face[i * 3 + 2] * size,
                            ((int) face[12] % IslandShape.TILES + (i == 1 || i == 2 ? 0.999F : 0.001F)) / IslandShape.TILES,
                            ((int) face[12] / IslandShape.TILES + (i < 2 ? 0.999F : 0.001F)) / IslandShape.TILES, Shape.scale(0xFFFFFFFF, face[13]));
                }
            }
            hand.set(shape);
            RenderSystem.setShaderTexture(0, pictures.getId());
            hand.draw(at, projection);
            return;
        }
        // A pick with a bent head, or a mitten before there is one.
        shape.clear();
        if (game.pick == 0 && !game.free) {
            shape.box(0xFF55538A, -0.09F, -0.4F, -0.09F, 0.09F, -0.08F, 0.09F);
            shape.ball(0xFFFFC96B, 8, 0, 0, 0, 0.14F);
            shape.ball(0xFFFFC96B, 6, -0.12F, 0, 0.05F, 0.06F);
        } else {
            int metal = switch (game.pick) {
                case 1 -> 0xFFD9A77F;
                case 2 -> 0xFFACAAD2;
                default -> 0xFFFFB03B;
            };
            shape.box(0xFFEBC7A5, -0.025F, -0.4F, -0.025F, 0.025F, 0.3F, 0.025F);
            shape.block(metal, metal, -0.04F, 0.2F, -0.09F, 0.04F, 0.32F, 0.09F, -0.04F, -0.07F, 0.04F, 0.07F);
            shape.block(metal, metal, -0.03F, 0.1F, -0.32F, 0.03F, 0.28F, -0.09F, -0.03F, -0.2F, 0.03F, -0.09F);
            shape.block(metal, metal, -0.03F, 0.16F, 0.09F, 0.03F, 0.28F, 0.22F, -0.03F, 0.09F, 0.03F, 0.18F);
        }
        moving.set(shape);
        moving.draw(at, projection);
    }

    private void drawHud(GuiGraphics graphics) {
        int width = AppArea.width();
        int height = AppArea.height();
        graphics.fill(width / 2 - 3, height / 2, width / 2 + 4, height / 2 + 1, 0xC0FFFFFF);
        graphics.fill(width / 2, height / 2 - 3, width / 2 + 1, height / 2 + 4, 0xC0FFFFFF);
        int left = (width - Block.CARRIED.length * SLOT) / 2;
        int top = height - SLOT - 3;
        for (int i = 0; i < Block.CARRIED.length; i++) {
            Block block = Block.CARRIED[i];
            int x = left + i * SLOT;
            graphics.fill(x, top, x + SLOT - 1, top + SLOT - 1, i == game.chosen ? 0xFFFFD173 : 0xA0232838);
            int count = game.count(block);
            graphics.setColor(1, 1, 1, count == 0 ? 0.25F : 1);
            RenderSystem.enableBlend();
            graphics.blit(picturesId, x + 1, top + 1, SLOT - 3, SLOT - 3, block.side % IslandShape.TILES * 16, block.side / IslandShape.TILES * 16, 16, 16, SkyPictures.SIZE, SkyPictures.SIZE);
            graphics.setColor(1, 1, 1, 1);
        }
        graphics.flush();
        Block chosen = game.inHand();
        Component name = game.free ? blockName(chosen) : Component.literal(game.count(chosen) + " " + blockName(chosen).getString());
        PhoneDraw.centered(graphics, name, width / 2, top - 11, 120, 0xFFFFFFFF, true);
        if (!game.free) {
            for (int i = 0; i < SkyGame.MAX_HEARTS; i++) {
                int color = i < game.hearts ? 0xFFFF6F7D : 0x80232838;
                int x = 5 + i * 9;
                graphics.fill(x, 5, x + 3, 8, color);
                graphics.fill(x + 4, 5, x + 7, 8, color);
                graphics.fill(x, 7, x + 7, 9, color);
                graphics.fill(x + 1, 9, x + 6, 10, color);
                graphics.fill(x + 2, 10, x + 5, 11, color);
            }
            Component lamp = Component.translatable("phonecraft.skylots.lamp", game.stars, SkyGame.STARS_WANTED);
            label(graphics, lamp, width - 3, 3, 0xFFFFFFFF);
        }
        SkyParty.Friend friend = party == null || game.free || game.count(chosen) == 0 ? null : party.friendInView();
        if (friend != null) {
            PhoneDraw.centered(graphics, Component.translatable("phonecraft.skylots.give", together.name(friend.index)), width / 2, height / 2 + 12, 160, 0xFFFFFFFF, true);
        }
        if (game.wasJustHurt()) {
            graphics.fill(0, 0, width, height, 0x40FF4050);
        }
    }

    @Override
    public void closed() {
        super.closed();
        for (int i = 0; i < day.length; i++) {
            if (day[i] != null) {
                day[i].close();
                night[i].close();
            }
        }
        moving.close();
        hand.close();
        sky.close();
        clouds.close();
        if (pictures != null) {
            Minecraft.getInstance().getTextureManager().release(picturesId);
            pictures = null;
        }
    }
}
