package com.phonecraft.client.game;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.phonecraft.PhoneCraft;
import com.phonecraft.client.AppArea;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.game.Shape;
import com.phonecraft.game.bay.BayCity;
import com.phonecraft.game.bay.BayGame;
import com.phonecraft.game.bay.BayModels;
import com.phonecraft.game.bay.BayParty;
import com.phonecraft.game.bay.Car;
import com.phonecraft.game.bay.Job;
import com.phonecraft.game.bay.Walker;
import com.phonecraft.game.party.PartyGame;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

/** Volt Bay: driving, jobs and trouble in an open city by the sea. */
public final class VoltBayView extends GameView implements BayGame.Events {
    /** What the picture of the map shows: this far around the city. */
    private static final int MAP_MARGIN = 100;
    private static final int MAP_SIZE = BayCity.SIZE + 2 * MAP_MARGIN;
    private static final int RADAR = 42;
    /** Meters of the city in a unit of the small map. */
    private static final float RADAR_SCALE = 3.4F;
    private static final float SEE_WALKERS = 110;

    private static final int DAY_TOP = 0xFF54B4EC;
    private static final int DAY_LOW = 0xFFE2F3F2;
    private static final int DUSK_TOP = 0xFF7659B8;
    private static final int DUSK_LOW = 0xFFFFB07A;
    private static final int NIGHT_TOP = 0xFF11143A;
    private static final int NIGHT_LOW = 0xFF4C3F80;

    private enum Page { MAIN, GARAGE }

    private final ResourceLocation mapId = PhoneCraft.id("volt_bay_map_" + id);
    private BayCity city;
    private BayGame game;
    /** The others in the city, or null. */
    private BayParty party;
    private Page page = Page.MAIN;
    private final Mesh day = new Mesh(false, VertexBuffer.Usage.STATIC);
    private final Mesh night = new Mesh(false, VertexBuffer.Usage.STATIC);
    private final Mesh moving = new Mesh(false, VertexBuffer.Usage.DYNAMIC);
    private final Mesh shining = new Mesh(false, VertexBuffer.Usage.DYNAMIC);
    private final Mesh marks = new Mesh(false, VertexBuffer.Usage.DYNAMIC);
    private final Mesh sky = new Mesh(false, VertexBuffer.Usage.DYNAMIC);
    private final Shape shape = new Shape();
    private final Shape light = new Shape();
    private DynamicTexture map;
    private double clock;
    private float distance = 6;
    private int siren;

    public VoltBayView(String name) {
        super(name);
    }

    @Override
    void load(Map<String, String> saved) {
        city = new BayCity();
        game = new BayGame(city, this);
        game.load(saved);
    }

    @Override
    Map<String, String> save() {
        return game.save();
    }

    // With others

    @Override
    PartyGame partyGame() {
        return PartyGame.VOLT_BAY;
    }

    @Override
    void partyStarted() {
        party = new BayParty(together, game);
        if (!together.isHost()) {
            play();
        }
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
        party.close();
        party = null;
        pause();
    }

    @Override
    void heard(int from, byte[] data) {
        party.hear(from, data);
    }

    @Override
    public void raceCalled(int from) {
        RingtonePlayer.note("pling", 12);
        RingtonePlayer.note("pling", 19);
        show(Component.translatable("phonecraft.voltbay.race_called", together.name(from)));
    }

    @Override
    public void raceDone(int from, boolean self, int place, int reward) {
        RingtonePlayer.note("bell", self ? 19 : 12);
        show(self ? Component.translatable("phonecraft.voltbay.race_won", text("place" + Math.min(place, 4)), reward)
                : Component.translatable("phonecraft.voltbay.race_other", together.name(from), text("place" + Math.min(place, 4))));
    }

    @Override
    void step(float seconds) {
        game.away = !isPlaying();
        BayGame.Wishes wishes = game.wishes;
        wishes.forward = (isDown(GLFW.GLFW_KEY_W, GLFW.GLFW_KEY_UP) ? 1 : 0) - (isDown(GLFW.GLFW_KEY_S, GLFW.GLFW_KEY_DOWN) ? 1 : 0);
        wishes.right = (isDown(GLFW.GLFW_KEY_D, GLFW.GLFW_KEY_RIGHT) ? 1 : 0) - (isDown(GLFW.GLFW_KEY_A, GLFW.GLFW_KEY_LEFT) ? 1 : 0);
        wishes.jump = isDown(GLFW.GLFW_KEY_SPACE);
        wishes.run = isDown(GLFW.GLFW_KEY_LEFT_SHIFT, GLFW.GLFW_KEY_LEFT_CONTROL);
        game.step(seconds);
        if (party != null) {
            party.step(seconds);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (game != null && wantsMouse() && game.heat() > 0 && ++siren % 9 == 0
                && game.cars.stream().anyMatch(car -> car.driver == Car.Driver.PATROL && Math.hypot(car.x - game.x, car.z - game.z) < 60)) {
            RingtonePlayer.note("flute", siren / 9 % 2 == 0 ? 9 : 14);
        }
    }

    @Override
    void look(float right, float down) {
        game.look(right, down);
    }

    @Override
    void button(int button, boolean down) {
        if (down && button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            game.pulse();
        }
    }

    @Override
    void key(int key) {
        switch (key) {
            case GLFW.GLFW_KEY_E -> game.useDoor();
            case GLFW.GLFW_KEY_Q -> game.pulse();
            case GLFW.GLFW_KEY_F -> {
                Job.Kind offer = game.offer();
                if (game.raceCaller() >= 0) {
                    game.joinRace();
                } else if (game.isAtGarage() && game.heat() == 0) {
                    page = Page.GARAGE;
                    pause();
                } else if (offer != null) {
                    game.startJob(offer);
                    RingtonePlayer.note("pling", 12);
                }
            }
            default -> { }
        }
    }

    // What happens in the game

    @Override
    public void crash(float strength) {
        RingtonePlayer.sound(SoundEvents.COPPER_BREAK, 0.6F, Math.min(1, strength / 14));
    }

    @Override
    public void yelp() {
        RingtonePlayer.note("bit", 20);
    }

    @Override
    public void pulse() {
        RingtonePlayer.sound(SoundEvents.BEACON_DEACTIVATE, 1.7F, 0.8F);
    }

    @Override
    public void cell(int found) {
        RingtonePlayer.note("bell", 18);
        show(found == BayCity.CELLS ? text("all_cells") : Component.translatable("phonecraft.voltbay.cell", found, BayCity.CELLS));
    }

    @Override
    public void stop() {
        RingtonePlayer.note("pling", 16);
    }

    @Override
    public void jobDone(int reward) {
        RingtonePlayer.note("bell", 12);
        RingtonePlayer.note("bell", 19);
        show(Component.translatable("phonecraft.voltbay.paid", reward));
    }

    @Override
    public void heat(int level) {
        if (level == 0) {
            show(text("lost_them"));
        }
        RingtonePlayer.note("bass", 6 + level * 2);
    }

    @Override
    public void tell(String message) {
        show(text(message));
    }

    private static Component text(String key) {
        return Component.translatable("phonecraft.voltbay." + key);
    }

    // Menu

    @Override
    Component title() {
        return page == Page.MAIN ? Component.literal("Volt Bay") : text("garage");
    }

    @Override
    Component hint() {
        return page == Page.MAIN ? text("controls") : Component.translatable("phonecraft.voltbay.cash", game.cash);
    }

    @Override
    List<Choice> menu() {
        List<Choice> choices = new ArrayList<>();
        if (page == Page.MAIN) {
            choices.add(new Choice(text("play"), true, this::play));
            choices.add(new Choice(text("call_car"), game.heat() == 0 && game.vehicle() == null, () -> {
                if (game.callCar()) {
                    play();
                }
            }));
            if (game.job != null) {
                choices.add(new Choice(text("drop_job"), true, game::dropJob));
            }
            choices.add(together.entry());
            choices.add(new Choice(Component.translatable("phonecraft.game.quit"), true, this::quit));
            return choices;
        }
        choices.add(new Choice(tuning("engine", game.engine), canTune(game.engine), game::tuneEngine));
        choices.add(new Choice(tuning("tires", game.tires), canTune(game.tires), game::tuneTires));
        choices.add(new Choice(text("paint"), true, game::nextPaint));
        choices.add(new Choice(Component.translatable("phonecraft.voltbay.buy_pulse", game.pulses, BayGame.PULSE_PRICE),
                game.pulses < 9 && game.cash >= BayGame.PULSE_PRICE, game::buyPulses));
        for (Car.Type type : List.of(Car.Type.ZIP, Car.Type.MULE, Car.Type.DART, Car.Type.COMET)) {
            String name = type.name().charAt(0) + type.name().substring(1).toLowerCase(Locale.ROOT);
            boolean chosen = game.chosen == type;
            Component label = chosen ? Component.translatable("phonecraft.voltbay.in_use", name) : game.owns(type) ? Component.translatable("phonecraft.voltbay.use", name)
                    : type == Car.Type.COMET ? Component.translatable("phonecraft.voltbay.needs_cells", name, game.cellsFound(), BayCity.CELLS)
                    : Component.translatable("phonecraft.voltbay.buy", name, BayGame.price(type));
            choices.add(new Choice(label, !chosen && (game.owns(type) || type != Car.Type.COMET && game.cash >= BayGame.price(type)), () -> game.choose(type)));
        }
        choices.add(new Choice(text("leave_garage"), true, () -> {
            page = Page.MAIN;
            play();
        }));
        return choices;
    }

    private boolean canTune(int level) {
        return level < BayGame.MAX_TUNING && game.cash >= BayGame.tuningPrice(level);
    }

    private static Component tuning(String part, int level) {
        return level == BayGame.MAX_TUNING ? Component.translatable("phonecraft.voltbay.best", text(part))
                : Component.translatable("phonecraft.voltbay.tune", text(part), level + 1, BayGame.tuningPrice(level));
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
        if (map == null) {
            day.set(city.day);
            night.set(city.night);
            paintMap();
        }
        Car vehicle = game.vehicle();
        float speed = vehicle == null ? 0 : Math.abs(vehicle.speed());
        float wanted = vehicle == null ? 4.6F : 7.5F + speed * 0.06F;
        distance += (wanted - distance) * (1 - (float) Math.exp(-5 * seconds));
        float eyeHeight = game.y + (vehicle == null ? 1.7F : 1.6F);
        float sin = (float) Math.sin(game.viewYaw);
        float cos = (float) Math.cos(game.viewYaw);
        float flat = (float) Math.cos(game.viewPitch);
        float up = (float) Math.sin(game.viewPitch);
        // As far back as nothing is in the way.
        float back = 0.6F;
        while (back + 0.25F < distance && !city.isInside(game.x - sin * flat * (back + 0.5F), eyeHeight + up * (back + 0.5F), game.z + cos * flat * (back + 0.5F))) {
            back += 0.25F;
        }
        float eyeX = game.x - sin * flat * back;
        float eyeY = Math.max(0.5F, eyeHeight + up * back);
        float eyeZ = game.z + cos * flat * back;
        Matrix4f view = new Matrix4f().rotateX(game.viewPitch).rotateY(game.viewYaw);
        Matrix4f placed = new Matrix4f(view).translate(-eyeX, -eyeY, -eyeZ);
        painter.draw(graphics, view, 58 + Math.min(16, speed * 0.4F), 0.25F, 1400, (turned, projection) -> {
            float sun = game.daylight();
            drawSky(turned, projection, sun);
            float red = 0.3F + 0.7F * sun;
            float green = 0.32F + 0.68F * sun - 0.06F * dusk(sun);
            float blue = 0.52F + 0.48F * sun - 0.14F * dusk(sun);
            Mesh.light(red, green, blue);
            day.draw(placed, projection);
            shape.clear();
            light.clear();
            addMoving(sun < 0.6F);
            moving.set(shape);
            moving.draw(placed, projection);
            shape.clear();
            addShadows();
            marks.set(shape);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.depthMask(false);
            marks.draw(placed, projection);
            ScenePainter.addLight(true);
            if (sun < 0.95F) {
                float dark = 1 - sun;
                Mesh.light(dark, dark, dark);
                night.draw(placed, projection);
                shining.set(light);
                shining.draw(placed, projection);
            }
            Mesh.light(1, 1, 1);
            shape.clear();
            addMarks();
            marks.set(shape);
            marks.draw(placed, projection);
            ScenePainter.addLight(false);
            addTags(placed, projection);
        });
        if (playing) {
            drawHud(graphics, speed);
        }
    }

    private static float dusk(float sun) {
        return 1 - Math.abs(sun * 2 - 1);
    }

    private static int mix(float sun, int day, int dusk, int night) {
        return sun > 0.5F ? Shape.mix(dusk, day, sun * 2 - 1) : Shape.mix(night, dusk, sun * 2);
    }

    private void drawSky(Matrix4f turned, Matrix4f projection, float sun) {
        int top = mix(sun, DAY_TOP, DUSK_TOP, NIGHT_TOP);
        int low = mix(sun, DAY_LOW, DUSK_LOW, NIGHT_LOW);
        float[] heights = {-90, -2, 5, 18, 40, 90};
        float[] shares = {0, 0, 0.15F, 0.55F, 0.9F, 1};
        shape.clear();
        for (int ring = 0; ring < 5; ring++) {
            for (int side = 0; side < 20; side++) {
                for (int corner = 0; corner < 4; corner++) {
                    int high = corner > 1 ? 1 : 0;
                    double angle = (side + (corner == 1 || corner == 2 ? 1 : 0)) * Math.PI / 10;
                    double up = Math.toRadians(heights[ring + high]);
                    shape.corner((float) (Math.sin(angle) * Math.cos(up) * 300), (float) Math.sin(up) * 300, (float) (Math.cos(angle) * Math.cos(up) * 300), 0, 0,
                            Shape.mix(low, top, shares[ring + high]));
                }
            }
        }
        // The sun, or the moon, over the sea.
        float height = 20 + 60 * sun;
        shape.place.rotateY((float) Math.PI * 0.85F);
        for (int i = 0; i < 20; i++) {
            double from = Math.PI * 2 * i / 20;
            double to = Math.PI * 2 * (i + 1) / 20;
            float radius = 17;
            shape.bright(Shape.mix(0xFFEDE8FF, 0xFFFFF3C4, sun), 0, height, -280, (float) Math.sin(from) * radius, height + (float) Math.cos(from) * radius, -280,
                    (float) Math.sin(to) * radius, height + (float) Math.cos(to) * radius, -280, 0, height, -280);
        }
        shape.place.identity();
        for (int i = 0; i < 9; i++) {
            float x = (float) ((i * 97 + clock * 1.2) % 700) - 350;
            float y = 75 + i * 31 % 50;
            float z = i % 2 == 0 ? -210 : 210;
            int color = Shape.mix(low, 0xFFFFFFFF, 0.25F + 0.55F * sun);
            shape.glow(color, x, y, z, x + 60 + i * 7 % 30, y + 5, z + 14);
            shape.glow(color, x + 14, y + 5, z + 2, x + 44, y + 10, z + 12);
        }
        sky.set(shape);
        RenderSystem.depthMask(false);
        Mesh.light(1, 1, 1);
        sky.draw(turned, projection);
        RenderSystem.depthMask(true);
    }

    private void addMoving(boolean dark) {
        for (Car car : game.cars) {
            BayModels.car(shape, light, car, clock, dark);
        }
        for (Walker walker : game.walkers) {
            if (Math.hypot(walker.x - game.x, walker.z - game.z) < SEE_WALKERS) {
                BayModels.walker(shape, walker);
            }
        }
        if (game.vehicle() == null) {
            BayModels.player(shape, game.x, game.y, game.z, game.yaw, game.walking ? game.walked : 0, together.color());
        }
        if (party != null) {
            for (BayParty.Friend friend : party.friends()) {
                if (friend.here && friend.onFoot) {
                    BayModels.player(shape, friend.x, friend.y, friend.z, friend.yaw, friend.walking ? friend.walked : 0, Together.color(friend.index));
                }
            }
        }
        for (int i = 0; i < city.cells.size(); i++) {
            if (!game.hasFound(i)) {
                BayModels.cell(shape, city.cells.get(i), clock);
                BayModels.cell(light, city.cells.get(i), clock);
            }
        }
        BayModels.wheel(shape, light, clock);
    }

    private void addShadows() {
        for (Car car : game.cars) {
            BayModels.shadow(shape, car.x, 0.07F, car.z, car.yaw, car.type.width * 0.72F, car.type.length * 0.62F);
        }
        for (Walker walker : game.walkers) {
            if (Math.hypot(walker.x - game.x, walker.z - game.z) < SEE_WALKERS) {
                BayModels.shadow(shape, walker.x, 0.24F, walker.z, 0, 0.5F, 0.5F);
            }
        }
        if (game.vehicle() == null) {
            BayModels.shadow(shape, game.x, 0.24F, game.z, 0, 0.5F, 0.5F);
        }
        if (party != null) {
            for (BayParty.Friend friend : party.friends()) {
                if (friend.here && friend.onFoot) {
                    BayModels.shadow(shape, friend.x, 0.24F, friend.z, 0, 0.5F, 0.5F);
                }
            }
        }
    }

    /** Several people in one car have their names one over the other. */
    private void addTags(Matrix4f placed, Matrix4f projection) {
        if (party == null) {
            return;
        }
        List<BayParty.Friend> before = new ArrayList<>();
        for (BayParty.Friend friend : party.friends()) {
            if (friend.here) {
                long below = before.stream().filter(other -> !other.onFoot && !friend.onFoot && Math.hypot(other.x - friend.x, other.z - friend.z) < 2).count();
                addTag(placed, projection, friend.x, friend.y + (friend.onFoot ? 2.2F : 2.6F) + below * 0.9F, friend.z, friend.index, friend.away);
                before.add(friend);
            }
        }
    }

    private static int color(Job.Kind kind) {
        return switch (kind) {
            case COURIER -> 0xFFFFD84D;
            case RACE -> 0xFF3FE6F0;
            case HOT -> 0xFFFF5FA8;
        };
    }

    private void addMarks() {
        if (game.job == null) {
            BayGame.OFFICES.forEach((kind, spot) -> BayModels.pillar(shape, spot, color(kind), 2.4F, 9, clock));
        } else {
            boolean race = game.job.kind == Job.Kind.RACE;
            BayModels.pillar(shape, game.job.next(), color(game.job.kind), race ? 6 : 3, race ? 6 : 30, clock);
            if (race && game.job.done + 1 < game.job.stops.size()) {
                BayModels.pillar(shape, game.job.stops.get(game.job.done + 1), 0xFF205A60, 5, 4, clock);
            }
        }
        BayModels.pillar(shape, BayGame.GARAGE, 0xFFFF8E3B, 3, 7, clock);
        if (game.sincePulse < 0.7F) {
            int strength = (int) (200 * (1 - game.sincePulse / 0.7F));
            BayModels.ring(shape, game.x, game.z, game.sincePulse / 0.7F * 24, strength << 24 | 0x3FE6F0);
        }
        if (party != null) {
            for (BayParty.Friend friend : party.friends()) {
                if (friend.sincePulse < 0.7F) {
                    int strength = (int) (200 * (1 - friend.sincePulse / 0.7F));
                    BayModels.ring(shape, friend.pulseX, friend.pulseZ, friend.sincePulse / 0.7F * 24, strength << 24 | 0x3FE6F0);
                }
            }
        }
    }

    // What is written over it

    private void paintMap() {
        NativeImage image = new NativeImage(MAP_SIZE, MAP_SIZE, false);
        for (int y = 0; y < MAP_SIZE; y++) {
            for (int x = 0; x < MAP_SIZE; x++) {
                set(image, x, y, BayCity.mapColor(x - MAP_MARGIN + 0.5F, y - MAP_MARGIN + 0.5F));
            }
        }
        for (BayCity.Solid solid : city.solids()) {
            if (solid.x1() - solid.x0() > 3) {
                for (int z = (int) solid.z0(); z < solid.z1(); z++) {
                    for (int x = (int) solid.x0(); x < solid.x1(); x++) {
                        set(image, x + MAP_MARGIN, z + MAP_MARGIN, 0xFF8F9BC4);
                    }
                }
            }
        }
        map = new DynamicTexture(image);
        Minecraft.getInstance().getTextureManager().register(mapId, map);
    }

    private static void set(NativeImage image, int x, int y, int color) {
        image.setPixelRGBA(x, y, color & 0xFF00FF00 | color >> 16 & 0xFF | (color & 0xFF) << 16);
    }

    private void dot(GuiGraphics graphics, float x, float z, int color, boolean always, int size) {
        int half = RADAR / 2;
        float atX = (x - game.x) / RADAR_SCALE;
        float atZ = (z - game.z) / RADAR_SCALE;
        float reach = Math.max(Math.abs(atX), Math.abs(atZ)) / (half - 2);
        if (reach > 1) {
            if (!always) {
                return;
            }
            atX /= reach;
            atZ /= reach;
        }
        int left = 4 + half + Math.round(atX) - size / 2;
        int top = AppArea.height() - 4 - half + Math.round(atZ) - size / 2;
        graphics.fill(left, top, left + size, top + size, color);
    }

    private void drawHud(GuiGraphics graphics, float speed) {
        int width = AppArea.width();
        int height = AppArea.height();
        int top = height - 4 - RADAR;
        graphics.fill(3, top - 1, 5 + RADAR, height - 3, 0xFF232838);
        int shown = Math.round(RADAR * RADAR_SCALE);
        float half = shown / 2F;
        int u = Math.clamp(Math.round(game.x + MAP_MARGIN - half), 0, MAP_SIZE - shown);
        int v = Math.clamp(Math.round(game.z + MAP_MARGIN - half), 0, MAP_SIZE - shown);
        graphics.blit(mapId, 4, top, RADAR, RADAR, u, v, shown, shown, MAP_SIZE, MAP_SIZE);
        for (Car car : game.cars) {
            if (car.driver == Car.Driver.PATROL) {
                dot(graphics, car.x, car.z, Math.floor(clock * 4) % 2 == 0 ? 0xFFFF4050 : 0xFFFFC040, false, 3);
            }
        }
        dot(graphics, BayGame.GARAGE.x(), BayGame.GARAGE.z(), 0xFFFF8E3B, game.job == null, 3);
        if (game.job == null) {
            BayGame.OFFICES.forEach((kind, spot) -> dot(graphics, spot.x(), spot.z(), color(kind), true, 3));
        } else {
            dot(graphics, game.job.next().x(), game.job.next().z(), color(game.job.kind), true, 5);
        }
        if (party != null) {
            for (BayParty.Friend friend : party.friends()) {
                if (friend.here) {
                    dot(graphics, friend.x, friend.z, Together.color(friend.index), true, 4);
                }
            }
        }
        graphics.flush();
        graphics.pose().pushPose();
        graphics.pose().translate(4 + RADAR / 2F, height - 4 - RADAR / 2F, 0);
        graphics.pose().mulPose(com.mojang.math.Axis.ZP.rotation(game.vehicle() == null ? game.yaw : game.vehicle().yaw));
        for (int i = 0; i < 5; i++) {
            graphics.fill(-i / 2 - 1, -3 + i, i / 2 + 1, -2 + i, 0xFFFFFFFF);
        }
        graphics.pose().popPose();

        Component cash = Component.translatable("phonecraft.voltbay.cash", game.cash);
        label(graphics, cash, width - 3, 3, 0xFFB8FF9A);
        for (int i = 0; i < BayGame.MAX_HEAT; i++) {
            bolt(graphics, width - 5 - (BayGame.MAX_HEAT - i) * 8, 15, i < game.heat() ? Math.floor(clock * 3) % 2 == 0 ? 0xFFFFC040 : 0xFFFF6A50 : 0x90232838);
        }
        Component pulses = Component.translatable("phonecraft.voltbay.pulses", game.pulses);
        label(graphics, pulses, width - 3, 26, 0xFF9FF4FA);
        if (game.vehicle() != null) {
            Component number = Component.literal(Integer.toString(Math.round(speed * 3.6F)));
            PhoneDraw.scaled(graphics, number, width - PhoneDraw.width(number) * 2 - 24, height - 21, 2, 0xFFFFFFFF);
            PhoneDraw.scaled(graphics, Component.literal("km/h"), width - 22, height - 14, 1, 0xFFD5DAE6);
        }
        if (game.job != null) {
            Job job = game.job;
            Component line = job.kind == Job.Kind.HOT && game.heat() > 0 ? text("shake_off")
                    : Component.translatable("phonecraft.voltbay.stop." + job.kind.name().toLowerCase(Locale.ROOT), job.done + 1, job.stops.size());
            if (job.isShared()) {
                line = Component.translatable("phonecraft.voltbay.race_place", job.done + 1, job.stops.size(), text("place" + Math.min(4, game.place())), game.racers());
            }
            int seconds = (int) Math.ceil(job.seconds);
            Component left = Component.literal(seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60);
            int wide = PhoneDraw.width(line) + PhoneDraw.width(left) + 14;
            graphics.fill(3, 3, 3 + wide, 15, 0xC01B2030);
            PhoneDraw.scaled(graphics, line, 6, 5, 1, color(job.kind));
            PhoneDraw.scaled(graphics, left, 12 + PhoneDraw.width(line), 5, 1, seconds < 15 ? 0xFFFF6A50 : 0xFFFFFFFF);
        }
        if (game.job != null && game.job.waiting > 0) {
            Component count = Component.literal(Integer.toString((int) Math.ceil(game.job.waiting)));
            PhoneDraw.scaledCentered(graphics, count, width / 2 + 1, 45, 4, 0xFF14161B);
            PhoneDraw.scaledCentered(graphics, count, width / 2, 44, 4, game.job.waiting < 3 ? 0xFFFFD84D : 0xFFFFFFFF);
        }
        Component prompt = prompt();
        if (prompt != null) {
            int wide = PhoneDraw.width(prompt) + 8;
            int left = Math.max(RADAR + 10, (width - wide) / 2);
            graphics.fill(left, height - 34, left + wide, height - 22, 0xC01B2030);
            PhoneDraw.scaled(graphics, prompt, left + 4, height - 32, 1, 0xFFFFFFFF);
        }
        if (game.caught() > 0) {
            graphics.fill(width / 2 - 30, 44, width / 2 + 30, 48, 0xC01B2030);
            graphics.fill(width / 2 - 30, 44, width / 2 - 30 + (int) (60 * Math.min(1, game.caught())), 48, 0xFFFF4050);
        }
    }

    private Component prompt() {
        Job.Kind offer = game.offer();
        if (game.raceCaller() >= 0) {
            return Component.translatable("phonecraft.voltbay.join_race", together.name(game.raceCaller()), (int) Math.ceil(game.raceCallLeft()));
        }
        if (game.isAtGarage()) {
            return text(game.heat() == 0 ? "enter_garage" : "garage_closed");
        }
        if (offer != null) {
            return text("offer_" + offer.name().toLowerCase(Locale.ROOT));
        }
        Car near = game.carInReach();
        return near == null ? null : text(near.driver == Car.Driver.PLAYER ? "ride_along" : "get_in");
    }

    private static void bolt(GuiGraphics graphics, int x, int y, int color) {
        graphics.fill(x + 3, y, x + 6, y + 2, color);
        graphics.fill(x + 2, y + 2, x + 5, y + 4, color);
        graphics.fill(x + 1, y + 4, x + 6, y + 5, color);
        graphics.fill(x + 2, y + 5, x + 4, y + 7, color);
        graphics.fill(x + 1, y + 7, x + 3, y + 9, color);
    }

    @Override
    public void closed() {
        super.closed();
        for (Mesh mesh : List.of(day, night, moving, shining, marks, sky)) {
            mesh.close();
        }
        if (map != null) {
            Minecraft.getInstance().getTextureManager().release(mapId);
            map = null;
        }
    }
}
