package com.phonecraft.client.game;

import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.Device;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.client.app.AppView;
import com.phonecraft.game.party.PartyGame;
import com.phonecraft.network.Packets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.glfw.GLFW;

/**
 * A game in 3D that fills the display of a device lying on its side. While it is played, it has the mouse and the keyboard, and
 * Escape brings its menu. What it stores belongs to the device, as with any app.
 */
abstract class GameView implements AppView {
    private static final int TICKS_BETWEEN_SAVES = 600;
    private static final float LONGEST_STEP = 1 / 60F;
    private static final float LONGEST_FRAME = 0.1F;
    /** How far a drag on the display turns the view, in radians per unit. A caught mouse counts in degrees. */
    private static final float TURN = (float) Math.PI / 180;
    /** Without the mouse, as on a television used from afar, a game that nobody touches stops. */
    private static final int IDLE_TICKS = 600;
    /** With others, the game goes on even while nothing draws it. */
    private static final long UNSEEN_NANOS = 200_000_000;
    private static final float TICK = 0.05F;

    /** Several devices can show the same game, each with pictures of its own. */
    private static int opened;
    final int id = ++opened;

    /** A button of a menu. */
    record Choice(Component label, boolean enabled, Runnable action) {}

    /** The name of another player, over their head. */
    private record Tag(Component name, int x, int y, int color) {}

    private final String name;
    private final Set<Integer> keys = new HashSet<>();
    private boolean loaded;
    private boolean playing;
    private boolean caught;
    private boolean done;
    private long lastFrame;
    private int ticks;
    private int idleTicks;
    private Component message = Component.empty();
    private long messageUntil;
    final ScenePainter painter = new ScenePainter();
    final Together together;
    private final List<Tag> tags = new ArrayList<>();

    GameView(String name) {
        this.name = name;
        ClientPhone.loadSave(name);
        together = new Together(this);
    }

    // What a game does

    abstract void load(Map<String, String> saved);

    /** Null if there is nothing to store. */
    abstract Map<String, String> save();

    abstract void step(float seconds);

    /** Draws the world and what is written over it. The menu, if it shows, comes later. */
    abstract void draw(GuiGraphics graphics, float seconds, boolean playing);

    abstract List<Choice> menu();

    abstract Component title();

    /** A line below the title of the menu. */
    abstract Component hint();

    abstract void look(float right, float down);

    /** The left button is 0 and the right one 1. */
    abstract void button(int button, boolean down);

    abstract void key(int key);

    void scroll(int by) {}

    /** Goes back from a page of the menu. Returns false on the first one. */
    boolean menuBack() {
        return false;
    }

    // With others

    abstract PartyGame partyGame();

    /** Now the others can be reached. Whoever is there already comes next. */
    abstract void partyStarted();

    abstract void friendCame(int index);

    abstract void friendWent(int index);

    abstract void partyEnded();

    abstract void heard(int from, byte[] data);

    // For games

    final boolean isPlaying() {
        return playing;
    }

    /** Puts the name of a player where this place is in the picture. */
    final void addTag(Matrix4f view, Matrix4f projection, float x, float y, float z, int index, boolean away) {
        Vector4f at = projection.transform(view.transform(new Vector4f(x, y, z, 1)));
        if (at.w <= 0.1F || Math.abs(at.x) > at.w || Math.abs(at.y) > at.w) {
            return;
        }
        String shown = together.name(index) + (away ? " ..." : "");
        tags.add(new Tag(Component.literal(shown), Math.round((at.x / at.w + 1) / 2 * AppArea.width()), Math.round((1 - at.y / at.w) / 2 * AppArea.height()), Together.color(index)));
    }

    private void drawTags(GuiGraphics graphics) {
        for (Tag tag : tags) {
            int half = (PhoneDraw.width(tag.name) + 6) / 2;
            label(graphics, tag.name, Math.clamp(tag.x + half, 2 * half, AppArea.width()), Math.max(2, tag.y - 11), tag.color);
        }
        tags.clear();
    }

    final boolean isDown(int... wanted) {
        for (int key : wanted) {
            if (keys.contains(key)) {
                return true;
            }
        }
        return false;
    }

    final void play() {
        playing = true;
        together.hide();
        idleTicks = 0;
    }

    final void pause() {
        if (playing) {
            playing = false;
            keys.clear();
            button(0, false);
            button(1, false);
            store();
        }
    }

    final void quit() {
        done = true;
    }

    final void show(Component text) {
        message = text;
        messageUntil = System.currentTimeMillis() + 2600;
    }

    final void store() {
        Map<String, String> saved = loaded ? save() : null;
        if (saved != null && !saved.equals(ClientPhone.save(name))) {
            ClientPhone.keepSave(name, saved);
            ClientPhone.send(number -> new Packets.StoreSave(number, name, saved));
        }
    }

    /** Text on a dark strip, so that it can be read over any sky. */
    static void label(GuiGraphics graphics, Component text, int right, int y, int color) {
        int width = PhoneDraw.width(text);
        graphics.fill(right - width - 6, y, right, y + 11, 0xA01B2030);
        PhoneDraw.scaled(graphics, text, right - width - 3, y + 1, 1, color);
    }

    // The app

    @Override
    public void tick() {
        together.tick();
        if (!loaded) {
            Map<String, String> saved = ClientPhone.save(name);
            if (saved != null) {
                load(saved);
                loaded = true;
            }
            return;
        }
        if (together.isOn() && System.nanoTime() - lastFrame > UNSEEN_NANOS) {
            together.handleArrived();
            for (float left = TICK; left > 0; left -= LONGEST_STEP) {
                step(Math.min(left, LONGEST_STEP));
            }
        }
        if (playing && ++ticks % TICKS_BETWEEN_SAVES == 0) {
            store();
        }
        if (playing && !caught && ++idleTicks > IDLE_TICKS) {
            pause();
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        long now = System.nanoTime();
        float seconds = lastFrame == 0 ? 0 : Math.min(LONGEST_FRAME, (now - lastFrame) / 1e9F);
        lastFrame = now;
        if (!loaded) {
            PhoneDraw.centered(graphics, Component.translatable("phonecraft.lua.loading"), AppArea.width() / 2, AppArea.height() / 2 - 6, AppArea.width(), Theme.muted(), false);
            return;
        }
        together.handleArrived();
        for (float left = seconds; (playing || together.isOn()) && left > 0; left -= LONGEST_STEP) {
            step(Math.min(left, LONGEST_STEP));
        }
        draw(graphics, seconds, playing);
        drawTags(graphics);
        if (!playing) {
            drawMenu(graphics, mouseX, mouseY);
        }
        if (System.currentTimeMillis() < messageUntil) {
            int width = Math.min(AppArea.width() - 8, PhoneDraw.width(message) + 8);
            int x = (AppArea.width() - width) / 2;
            graphics.fill(x, 28, x + width, 40, 0xC01B2030);
            PhoneDraw.centered(graphics, message, AppArea.width() / 2, 30, width - 4, 0xFFFFFFFF, false);
        }
    }

    private Area place(int index, int count) {
        int columns = count > 4 ? 2 : 1;
        int rows = (count + columns - 1) / columns;
        int height = Math.min(18, (AppArea.height() - 42) / rows - 2);
        int width = columns == 1 ? 120 : Math.min(150, AppArea.width() / 2 - 5);
        int left = (AppArea.width() - columns * width - (columns - 1) * 3) / 2;
        int top = 38 + Math.max(0, (AppArea.height() - 42 - rows * (height + 2)) / 2);
        return new Area(left + index % columns * (width + 3), top + index / columns * (height + 2), width, height);
    }

    private List<Choice> choices() {
        return together.isShown() ? together.choices() : menu();
    }

    private void drawMenu(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.fill(0, 0, AppArea.width(), AppArea.height(), 0x90141A2C);
        Component title = together.isShown() ? together.title() : title();
        PhoneDraw.scaledCentered(graphics, title, AppArea.width() / 2 + 1, 7, 2, 0xFF14161B);
        PhoneDraw.scaledCentered(graphics, title, AppArea.width() / 2, 6, 2, 0xFFFFFFFF);
        Component hint = together.isShown() ? together.hint()
                : Device.current().isTv() && !Device.current().isLaptop() && !caught ? Component.translatable("phonecraft.game.tv_hint") : hint();
        List<Choice> choices = choices();
        for (int i = 0; i < choices.size(); i++) { // A long label can be read in full here.
            Area area = place(i, choices.size());
            if (area.contains(mouseX, mouseY) && PhoneDraw.width(choices.get(i).label) > area.width() - 4) {
                hint = choices.get(i).label;
            }
        }
        PhoneDraw.centered(graphics, hint, AppArea.width() / 2, 26, AppArea.width() - 6, 0xFFD5DAE6, false);
        for (int i = 0; i < choices.size(); i++) {
            Area area = place(i, choices.size());
            Choice choice = choices.get(i);
            boolean over = choice.enabled && area.contains(mouseX, mouseY);
            graphics.fill(area.x(), area.y(), area.x() + area.width(), area.y() + area.height(), choice.enabled ? over ? 0xFFFFD173 : 0xFFF2F4FA : 0xFF555D75);
            graphics.fill(area.x(), area.y() + area.height() - 2, area.x() + area.width(), area.y() + area.height(), choice.enabled ? over ? 0xFFD99B3A : 0xFFB7BFD4 : 0xFF434A5F);
            PhoneDraw.centered(graphics, choice.label, area.x() + area.width() / 2, area.y() + (area.height() - 9) / 2, area.width() - 4,
                    choice.enabled ? 0xFF232838 : 0xFF9AA3B8, false);
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        idleTicks = 0;
        if (playing) {
            button(button, true);
        } else if (loaded && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            List<Choice> choices = choices();
            for (int i = 0; i < choices.size(); i++) {
                if (choices.get(i).enabled && place(i, choices.size()).contains(x, y)) {
                    RingtonePlayer.tap();
                    choices.get(i).action.run();
                    break;
                }
            }
        }
        return true;
    }

    @Override
    public void mouseReleased(double x, double y, int button) {
        if (playing) {
            button(button, false);
        }
    }

    @Override
    public boolean mouseDragged(double moveX, double moveY) {
        idleTicks = 0;
        if (playing) {
            look((float) moveX * TURN, (float) moveY * TURN);
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        idleTicks = 0;
        if (playing) {
            scroll((int) Math.signum(amount));
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        idleTicks = 0;
        if (playing && keys.add(key)) {
            key(key);
        }
        return true;
    }

    @Override
    public void keyReleased(int key, int scanCode, int modifiers) {
        keys.remove(key);
    }

    @Override
    public boolean back() {
        if (playing) {
            pause();
            return true;
        }
        return together.back() || menuBack();
    }

    @Override
    public boolean wantsMouse() {
        return playing;
    }

    @Override
    public void mouseCaught(boolean caught) {
        this.caught = caught;
        if (!caught) {
            pause();
        }
    }

    @Override
    public boolean isUpClose() {
        return true;
    }

    @Override
    public boolean isDone() {
        return done;
    }

    @Override
    public FullScreen fullScreen() {
        return FullScreen.WIDE;
    }

    @Override
    public void closed() {
        store();
        together.close();
        painter.close();
    }
}
