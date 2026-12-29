package com.phonecraft.client.app.music;

import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.Device;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhoneUi;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.client.app.AppView;
import com.phonecraft.client.call.Calls;
import com.phonecraft.client.music.MusicDiscs;
import com.phonecraft.client.music.MusicImporter;
import com.phonecraft.client.music.MusicPlayer;
import com.phonecraft.music.Playback;
import com.phonecraft.music.Track;
import com.phonecraft.network.MusicPackets;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.network.chat.Component;

/** Plays music discs, and songs that players add from their computer. On a television, everyone around hears them. */
public final class MusicApp implements AppView {
    private static final int TABS = 18;
    private static final int TAB_HEIGHT = 15;
    private static final int LIST = 36;
    private static final int ROW = 22;
    private static final int STEP = ROW + 2;
    private static final int BAR = 24;
    private static final int REMOVE = 16;

    private final PhoneUi phone;
    private boolean own;
    private int scroll;
    /** The song that a tap on its cross would remove, or null. */
    private String confirm;

    public MusicApp(PhoneUi phone) {
        this(phone, false);
    }

    private MusicApp(PhoneUi phone, boolean own) {
        this.phone = phone;
        this.own = own;
        MusicPlayer.openSongs();
    }

    /** The list, on the page with the player's own songs. */
    static MusicApp ownSongs(PhoneUi phone) {
        return new MusicApp(phone, true);
    }

    // Where everything goes

    private static Area tab(int index) {
        int width = (AppArea.width() - 8) / 2;
        return new Area(3 + index * (width + 2), TABS, width, TAB_HEIGHT);
    }

    private static Area addArea() {
        return new Area(3, bottom() - 19, AppArea.width() - 6, 18);
    }

    private static Area barArea() {
        return new Area(0, AppArea.height() - BAR, AppArea.width(), BAR);
    }

    private static Area playArea() {
        return new Area(AppArea.width() - BAR, AppArea.height() - BAR, BAR, BAR);
    }

    /** Where the list and the button below it end. */
    private static int bottom() {
        return AppArea.height() - (MusicPlayer.playback().track() == null ? 0 : BAR);
    }

    private int listBottom() {
        return own ? addArea().y() - 2 : bottom();
    }

    private Area row(int index) {
        return new Area(3, LIST + index * STEP - scroll, AppArea.width() - 6, ROW);
    }

    private static Area showMineArea() {
        return new Area(AppArea.width() / 2 - 45, AppArea.height() / 2 - 9, 90, 18);
    }

    // What it shows

    private List<Track> tracks() {
        MusicPackets.Songs songs = MusicPlayer.songs();
        return !own ? MusicDiscs.all() : songs == null ? List.of() : songs.songs();
    }

    /** Whether the device shows nobody's songs, because their player has left the television. */
    private boolean isLeft() {
        return own && MusicPlayer.songs() != null && MusicPlayer.songs().owner().isEmpty();
    }

    /** Whether whoever used the device last is the one whose songs it shows. The server checks that as well. */
    private static boolean canEdit() {
        MusicPackets.Songs songs = MusicPlayer.songs();
        return songs != null && !songs.owner().isEmpty() && songs.yours() != Device.current().isUsedByOther();
    }

    private int maxScroll() {
        return Math.max(0, LIST + tracks().size() * STEP - listBottom());
    }

    static Component time(int millis) {
        return Calls.time(Math.max(0, millis) / 1000);
    }

    // Drawing

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        List<Track> tracks = tracks();
        Track playing = MusicPlayer.playback().track();
        scroll = Math.clamp(scroll, 0, maxScroll());
        boolean onList = mouseY >= LIST && mouseY < listBottom();
        for (int i = 0; i < tracks.size(); i++) {
            Area area = row(i);
            if (area.y() + area.height() > 0 && area.y() < listBottom()) {
                renderRow(graphics, area, tracks.get(i), playing != null && playing.id().equals(tracks.get(i).id()), mouseX, onList ? mouseY : -1);
            }
        }
        if (own && tracks.isEmpty()) {
            renderEmpty(graphics, mouseX, mouseY);
        }
        graphics.fill(0, 0, AppArea.width(), LIST - 2, Theme.background());
        graphics.fill(0, listBottom(), AppArea.width(), AppArea.height(), Theme.background());
        renderTab(graphics, 0, Component.translatable("phonecraft.music.discs"), mouseX, mouseY);
        MusicPackets.Songs songs = MusicPlayer.songs();
        renderTab(graphics, 1, Device.current().isTv() && songs != null && !songs.owner().isEmpty()
                ? Component.translatable("phonecraft.music.of", songs.owner()) : Component.translatable("phonecraft.music.mine"), mouseX, mouseY);
        if (own && !isLeft()) {
            Component status = MusicImporter.status();
            if (status != null) {
                PhoneDraw.centered(graphics, status, AppArea.width() / 2, addArea().y() + 5, AppArea.width() - 10, Theme.muted(), false);
            } else {
                PhoneDraw.button(graphics, addArea(), Component.translatable("phonecraft.music.add"), mouseX, mouseY);
            }
        }
        if (playing != null) {
            renderBar(graphics, playing, mouseX, mouseY);
        }
        PhoneDraw.header(graphics, Component.translatable("phonecraft.app.music"));
    }

    private void renderTab(GuiGraphics graphics, int index, Component title, int mouseX, int mouseY) {
        Area area = tab(index);
        boolean open = own == (index == 1);
        if (open) {
            PhoneDraw.panel(graphics, area.x(), area.y(), area.width(), area.height(), Theme.accent(), Theme.accentShade());
        } else {
            PhoneDraw.row(graphics, area, area.contains(mouseX, mouseY));
        }
        PhoneDraw.centered(graphics, title, area.x() + area.width() / 2, area.y() + 3, area.width() - 6, open ? Theme.onAccent() : Theme.text(), false);
    }

    private void renderRow(GuiGraphics graphics, Area area, Track track, boolean playing, int mouseX, int mouseY) {
        PhoneDraw.row(graphics, area, area.contains(mouseX, mouseY));
        disc(graphics, track, area.x() + 3, area.y() + 2);
        boolean removable = own && canEdit();
        boolean asks = removable && track.id().equals(confirm);
        int right = area.x() + area.width() - (removable ? REMOVE : 4);
        int left = area.x() + 22;
        if (asks) {
            PhoneDraw.text(graphics, Component.translatable("phonecraft.music.remove"), left, area.y() + 2, right - left, Theme.highlight());
        } else {
            PhoneDraw.text(graphics, Component.literal(MusicDiscs.title(track)), left, area.y() + 2, right - left, playing ? Theme.accentText() : Theme.text());
        }
        String artist = MusicDiscs.artist(track);
        PhoneDraw.text(graphics, Component.literal(time(track.millis()).getString() + (artist.isEmpty() ? "" : "  " + artist)), left, area.y() + 11, right - left, Theme.muted());
        if (removable) {
            MusicIcons.CROSS.draw(graphics, right + 4, area.y() + 7, asks ? Theme.highlight() : Theme.faint());
        }
    }

    private void renderEmpty(GuiGraphics graphics, int mouseX, int mouseY) {
        if (isLeft()) {
            PhoneDraw.button(graphics, showMineArea(), Component.translatable("phonecraft.music.show_mine"), mouseX, mouseY);
            return;
        }
        String key = MusicPlayer.songs() == null ? "phonecraft.lua.loading" : "phonecraft.music.empty";
        var lines = PhoneDraw.wrap(Component.translatable(key).getString(), AppArea.width() - 14);
        int y = (LIST + listBottom()) / 2 - lines.size() * 5;
        for (var line : lines) {
            PhoneDraw.line(graphics, line, (AppArea.width() - PhoneDraw.width(line)) / 2, y, Theme.muted());
            y += 10;
        }
    }

    /** What plays now, below everything else. A tap opens the player. */
    private static void renderBar(GuiGraphics graphics, Track track, int mouseX, int mouseY) {
        Area area = barArea();
        Playback playback = MusicPlayer.playback();
        boolean hovered = area.contains(mouseX, mouseY) && !playArea().contains(mouseX, mouseY);
        graphics.fill(0, area.y(), area.width(), AppArea.height(), hovered ? Theme.hover() : Theme.surface());
        graphics.fill(0, area.y(), area.width(), area.y() + 2, Theme.shade());
        graphics.fill(0, area.y(), (int) ((long) area.width() * Math.max(0, playback.position()) / track.millis()), area.y() + 2, Theme.accent());
        disc(graphics, track, 4, area.y() + 5);
        PhoneDraw.text(graphics, Component.literal(MusicDiscs.title(track)), 24, area.y() + 4, area.width() - 24 - BAR, Theme.text());
        String artist = MusicDiscs.artist(track);
        PhoneDraw.text(graphics, artist.isEmpty() ? time(track.millis()) : Component.literal(artist), 24, area.y() + 13, area.width() - 24 - BAR, Theme.muted());
        MusicIcons icon = playback.playing() ? MusicIcons.PAUSE : MusicIcons.PLAY;
        icon.draw(graphics, playArea().x() + 8, area.y() + 9, playArea().contains(mouseX, mouseY) ? Theme.accentText() : Theme.text());
    }

    private static void disc(GuiGraphics graphics, Track track, int x, int y) {
        TextureAtlasSprite sprite = MusicDiscs.sprite(track);
        if (sprite != null) {
            graphics.blit(x, y, 0, 16, 16, sprite);
        }
    }

    // Input

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (MusicPlayer.playback().track() != null && barArea().contains(x, y)) {
            RingtonePlayer.tap();
            if (playArea().contains(x, y)) {
                MusicPlayer.use(Playback.Action.TOGGLE, 0);
            } else {
                phone.show(new PlayerView(phone, own));
            }
            return true;
        }
        for (int i = 0; i < 2; i++) {
            if (tab(i).contains(x, y)) {
                RingtonePlayer.tap();
                own = i == 1;
                scroll = 0;
                confirm = null;
                return true;
            }
        }
        if (isLeft()) {
            if (showMineArea().contains(x, y)) {
                RingtonePlayer.tap();
                MusicPlayer.openSongs();
            }
        } else if (own && addArea().contains(x, y)) {
            if (MusicImporter.status() == null) {
                RingtonePlayer.tap();
                openImport();
            }
        } else if (y >= LIST && y < listBottom()) {
            clickList(x, y);
        }
        return true;
    }

    private void openImport() {
        MusicPackets.Songs songs = MusicPlayer.songs();
        if (songs == null || MusicImporter.refuse()) {
            return;
        }
        if (songs.maxMegabytes() == 0) {
            ClientPhone.showNotice(Component.translatable("phonecraft.music.off"));
        } else {
            phone.show(new AddMusicView(phone));
        }
    }

    private void clickList(double x, double y) {
        List<Track> tracks = tracks();
        for (int i = 0; i < tracks.size(); i++) {
            if (!row(i).contains(x, y)) {
                continue;
            }
            RingtonePlayer.tap();
            String id = tracks.get(i).id();
            if (own && canEdit() && x >= row(i).x() + row(i).width() - REMOVE) {
                if (id.equals(confirm)) {
                    MusicPlayer.remove(tracks.get(i));
                    confirm = null;
                } else {
                    confirm = id;
                }
            } else {
                confirm = null;
                MusicPlayer.play(tracks, i);
            }
            return;
        }
        confirm = null;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        scroll = Math.clamp(scroll - (int) (amount * STEP), 0, maxScroll());
        return true;
    }
}
