package com.phonecraft.client.app.music;

import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhoneUi;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.client.app.AppView;
import com.phonecraft.client.music.MusicDiscs;
import com.phonecraft.client.music.MusicFetcher;
import com.phonecraft.client.music.MusicPlayer;
import com.phonecraft.music.Playback;
import com.phonecraft.music.Playback.Action;
import com.phonecraft.music.Track;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** What plays now: a turning record, and all the buttons. */
final class PlayerView implements AppView {
    /** How many squares wide the record is. */
    private static final int RECORD = 27;
    private static final double TURNS_PER_SECOND = 0.4;
    /** How high everything below or beside the record is. */
    private static final int CONTROLS = 78;
    private static final int KEY_SEEK = 5000;

    private final PhoneUi phone;
    private final boolean own;
    private boolean seeking;
    private double seekX;

    /** Going back leads to the page of the list that it was opened from. */
    PlayerView(PhoneUi phone, boolean own) {
        this.phone = phone;
        this.own = own;
    }

    // Where everything goes: the record above the rest, or beside it on a wide display

    private static boolean isWide() {
        return AppArea.width() > AppArea.height();
    }

    private static Area controls() {
        if (!isWide()) {
            int width = Math.min(AppArea.width() - 12, 220);
            return new Area((AppArea.width() - width) / 2, AppArea.height() - CONTROLS - 2, width, CONTROLS);
        }
        int left = record().x() + record().width() + 10;
        int width = Math.min(AppArea.width() - left - 8, 220);
        return new Area(left, 16 + (AppArea.height() - 16 - CONTROLS) / 2, width, CONTROLS);
    }

    private static Area record() {
        int room = isWide() ? Math.min(AppArea.height() - 26, AppArea.width() / 2 - 12) : Math.min(AppArea.height() - 16 - CONTROLS - 8, AppArea.width() - 12);
        int size = Math.max(1, room / RECORD) * RECORD;
        int x = isWide() ? Math.max(6, (AppArea.width() - size - 230) / 2) : (AppArea.width() - size) / 2;
        int height = isWide() ? AppArea.height() - 16 : AppArea.height() - 16 - CONTROLS;
        return new Area(x, 16 + (height - size) / 2, size, size);
    }

    private static Area seekBar() {
        Area area = controls();
        return new Area(area.x(), area.y() + 22, area.width(), 10);
    }

    /** The five buttons: shuffle, previous, play, next, repeat. */
    private static Area button(int index) {
        Area area = controls();
        int middle = area.x() + area.width() / 2;
        return new Area(middle + (index - 2) * 22 - 10, area.y() + 40, 20, 20);
    }

    private static Area volumeButton(boolean more) {
        Area area = controls();
        return new Area(more ? area.x() + area.width() - 14 : area.x(), area.y() + 63, 14, 13);
    }

    /** A square of the volume, which goes from 1 to the maximum. */
    private static Area volumeStep(int step) {
        int width = (controls().width() - 34) / Playback.MAX_VOLUME;
        int left = controls().x() + (controls().width() - width * Playback.MAX_VOLUME) / 2;
        return new Area(left + (step - 1) * width, controls().y() + 63, width, 13);
    }

    private static double part(double x) {
        return Math.clamp((x - seekBar().x()) / seekBar().width(), 0, 1);
    }

    // Drawing

    @Override
    public void tick() {
        if (MusicPlayer.playback().track() == null) {
            back();
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        Playback playback = MusicPlayer.playback();
        Track track = playback.track();
        PhoneDraw.header(graphics, Component.translatable("phonecraft.music.now"));
        if (track == null) {
            return;
        }
        renderRecord(graphics, record(), playback.position(), MusicDiscs.color(track));
        Area area = controls();
        int middle = area.x() + area.width() / 2;
        PhoneDraw.centered(graphics, Component.literal(MusicDiscs.title(track)), middle, area.y(), area.width(), Theme.text(), false);
        float loaded = MusicFetcher.progress(track);
        Component artist = loaded < 1 ? Component.translatable("phonecraft.music.loading", (int) (loaded * 100)) : Component.literal(MusicDiscs.artist(track));
        PhoneDraw.centered(graphics, artist, middle, area.y() + 10, area.width(), Theme.muted(), false);
        renderSeekBar(graphics, playback, track);
        MusicIcons repeat = playback.repeat() == Playback.Repeat.ONE ? MusicIcons.REPEAT_ONE : MusicIcons.REPEAT;
        renderButton(graphics, 0, MusicIcons.SHUFFLE, playback.shuffle() != 0, mouseX, mouseY);
        renderButton(graphics, 1, MusicIcons.PREVIOUS, false, mouseX, mouseY);
        renderButton(graphics, 2, playback.playing() ? MusicIcons.PAUSE : MusicIcons.PLAY, true, mouseX, mouseY);
        renderButton(graphics, 3, MusicIcons.NEXT, false, mouseX, mouseY);
        renderButton(graphics, 4, repeat, playback.repeat() != Playback.Repeat.OFF, mouseX, mouseY);
        renderVolume(graphics, playback.volume(), mouseX, mouseY);
    }

    private void renderSeekBar(GuiGraphics graphics, Playback playback, Track track) {
        Area bar = seekBar();
        double part = seeking ? part(seekX) : Math.clamp((double) playback.position() / track.millis(), 0, 1);
        int x = bar.x() + (int) (part * bar.width());
        graphics.fill(bar.x(), bar.y() + 3, bar.x() + bar.width(), bar.y() + 5, Theme.hover());
        graphics.fill(bar.x(), bar.y() + 3, x, bar.y() + 5, Theme.accentText());
        graphics.fill(x - 2, bar.y() + 1, x + 2, bar.y() + 7, Theme.text());
        Component end = MusicApp.time(track.millis());
        PhoneDraw.text(graphics, MusicApp.time((int) (part * track.millis())), bar.x(), bar.y() + 8, 40, Theme.muted());
        PhoneDraw.text(graphics, end, bar.x() + bar.width() - PhoneDraw.width(end), bar.y() + 8, 40, Theme.muted());
    }

    private static void renderButton(GuiGraphics graphics, int index, MusicIcons icon, boolean on, int mouseX, int mouseY) {
        Area area = button(index);
        boolean hovered = area.contains(mouseX, mouseY);
        if (on) {
            PhoneDraw.panel(graphics, area.x(), area.y(), area.width(), area.height(), hovered ? Theme.accentHover() : Theme.accent(), Theme.accentShade());
        } else {
            PhoneDraw.row(graphics, area, hovered);
        }
        icon.draw(graphics, area.x() + (area.width() - icon.width() + 1) / 2, area.y() + (area.height() - 2 - icon.height() + 1) / 2, on ? Theme.onAccent() : Theme.text());
    }

    private static void renderVolume(GuiGraphics graphics, int volume, int mouseX, int mouseY) {
        for (int step = 1; step <= Playback.MAX_VOLUME; step++) {
            Area area = volumeStep(step);
            // The steps get higher to the right.
            int height = 2 + step * 7 / Playback.MAX_VOLUME;
            graphics.fill(area.x() + 1, area.y() + 11 - height, area.x() + area.width() - 1, area.y() + 11, step <= volume ? Theme.accentText() : Theme.hover());
        }
        for (boolean more : new boolean[] {false, true}) {
            Area area = volumeButton(more);
            (more ? MusicIcons.MORE : MusicIcons.LESS).draw(graphics, area.x() + 3, area.y() + 3, area.contains(mouseX, mouseY) ? Theme.accentText() : Theme.text());
        }
    }

    /** A record made of squares. Light falls on it from two sides, and its label turns. */
    private static void renderRecord(GuiGraphics graphics, Area area, int position, int color) {
        int size = area.width() / RECORD;
        double turn = Math.max(0, position) / 1000.0 * TURNS_PER_SECOND * 2 * Math.PI;
        graphics.drawManaged(() -> {
            for (int row = 0; row < RECORD; row++) {
                for (int column = 0; column < RECORD; column++) {
                    int squareColor = square(column - RECORD / 2, row - RECORD / 2, turn, color);
                    if (squareColor != 0) {
                        int x = area.x() + column * size;
                        int y = area.y() + row * size;
                        graphics.fill(x, y, x + size, y + size, squareColor);
                    }
                }
            }
        });
    }

    /** The color of a square of the record, given by its place from the middle, or 0 outside of it. */
    private static int square(int x, int y, double turn, int color) {
        double distance = Math.sqrt(x * x + y * y);
        double angle = Math.atan2(y, x);
        if (distance > RECORD / 2.0) {
            return 0;
        }
        if (distance < 0.8) {
            return Theme.background();
        }
        if (distance < 5) {
            // Half of the label is darker, so that one can see it turn.
            return Theme.mix(color, 0xFF000000, Math.sin(angle - turn) > 0 ? 0 : 0.3);
        }
        int groove = (int) distance % 3 == 0 ? 0xFF2A2D36 : 0xFF1A1C23;
        // A scratch turns with the record.
        boolean scratch = distance > 7 && distance < 12 && Math.cos(angle - turn) > 0.97;
        double light = Math.pow(Math.abs(Math.cos(angle + Math.PI / 4)), 12);
        return Theme.mix(groove, 0xFFFFFFFF, scratch ? 0.3 : light * 0.25);
    }

    // Input

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        Playback playback = MusicPlayer.playback();
        if (playback.track() == null) {
            return true;
        }
        if (seekBar().contains(x, y)) {
            seeking = true;
            seekX = x;
            return true;
        }
        for (int i = 0; i < 5; i++) {
            if (button(i).contains(x, y)) {
                RingtonePlayer.tap();
                switch (i) {
                    case 0 -> MusicPlayer.shuffle();
                    case 1 -> MusicPlayer.use(Action.PREVIOUS, 0);
                    case 2 -> MusicPlayer.use(Action.TOGGLE, 0);
                    case 3 -> MusicPlayer.use(Action.NEXT, 0);
                    default -> MusicPlayer.use(Action.REPEAT, 0);
                }
                return true;
            }
        }
        for (int step = 1; step <= Playback.MAX_VOLUME; step++) {
            if (volumeStep(step).contains(x, y)) {
                MusicPlayer.use(Action.VOLUME, step);
            }
        }
        if (volumeButton(false).contains(x, y)) {
            MusicPlayer.use(Action.VOLUME, playback.volume() - 1);
        } else if (volumeButton(true).contains(x, y)) {
            MusicPlayer.use(Action.VOLUME, playback.volume() + 1);
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double moveX, double moveY) {
        seekX += moveX;
        return seeking;
    }

    @Override
    public void mouseReleased(double x, double y, int button) {
        Track track = MusicPlayer.playback().track();
        if (seeking && track != null) {
            MusicPlayer.use(Action.SEEK, (int) (part(seekX) * track.millis()));
        }
        seeking = false;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        MusicPlayer.use(Action.VOLUME, MusicPlayer.playback().volume() + (int) Math.signum(amount));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        switch (key) {
            case GLFW.GLFW_KEY_SPACE -> MusicPlayer.use(Action.TOGGLE, 0);
            case GLFW.GLFW_KEY_LEFT -> MusicPlayer.use(Action.SEEK, MusicPlayer.playback().position() - KEY_SEEK);
            case GLFW.GLFW_KEY_RIGHT -> MusicPlayer.use(Action.SEEK, MusicPlayer.playback().position() + KEY_SEEK);
            default -> {
                return false;
            }
        }
        return true;
    }

    @Override
    public boolean back() {
        phone.show(own ? MusicApp.ownSongs(phone) : new MusicApp(phone));
        return true;
    }
}
