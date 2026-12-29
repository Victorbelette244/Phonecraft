package com.phonecraft.client.app.settings;

import com.phonecraft.PhoneItem;
import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.ClientConfig;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.Device;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhotoTextures;
import com.phonecraft.client.PixelIcon;
import com.phonecraft.client.Ringtone;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.client.Wallpaper;
import com.phonecraft.client.app.AppView;
import com.phonecraft.client.app.gallery.GalleryApp;
import com.phonecraft.client.call.Calls;
import com.phonecraft.data.PhoneSettings;
import com.phonecraft.network.Packets;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;

public final class SettingsApp implements AppView {
    private enum Page {
        MENU("phonecraft.app.settings"),
        THEME("phonecraft.settings.theme"),
        CASE("phonecraft.settings.case"),
        WALLPAPER("phonecraft.settings.wallpaper"),
        SOUNDS("phonecraft.settings.sounds"),
        CALLS("phonecraft.settings.calls"),
        AI("phonecraft.settings.ai"),
        ABOUT("phonecraft.settings.about");

        final Component title;

        Page(String key) {
            title = Component.translatable(key);
        }
    }

    private static final List<Page> MENU = List.of(Page.THEME, Page.CASE, Page.WALLPAPER, Page.SOUNDS, Page.CALLS, Page.AI, Page.ABOUT);
    /** Televisions have no case, and the microphone is that of a player and not of the television. */
    private static final List<Page> TV_MENU = MENU.stream().filter(page -> page != Page.CASE && page != Page.CALLS).toList();
    private static final int MARGIN = 5;
    private static final int LIST_TOP = 20;
    private static final int ROW = 19;
    private static final int THUMB_WIDTH = 34;
    private static final int THUMB_HEIGHT = 58;
    private static final int THUMB_GAP = 5;
    /** The first of the wallpapers is a photo of choice. */
    private static final int PHOTO_THUMB = 0;
    private static final int THUMBS = PhoneSettings.WALLPAPERS + 1;

    // Rows of the Sounds page: volume, tap sounds, a heading, then one row per ringtone.
    private static final int ROW_VOLUME = 0;
    private static final int ROW_TAPS = 1;
    private static final int ROW_FIRST_RINGTONE = 3;

    // Rows of the Calls page.
    private static final int ROW_CALL_VOLUME = 0;
    private static final int ROW_MICROPHONE = 1;
    private static final int ROW_MICROPHONE_NAME = 2;
    private static final int ROW_TEST = 3;

    private static final int REFRESH_TICKS = 20;

    private static final int AI_HEIGHT = 130;

    private Page page = Page.MENU;
    private ThemePage themes = new ThemePage();
    private CasePage phoneCase = new CasePage();
    /** Where a photo for the wallpaper is chosen, or null. */
    private GalleryApp picker;
    private int scroll;
    private int copiedTicks;
    private int age;
    private boolean testing;

    private static List<Page> menu() {
        return Device.current().isTv() ? TV_MENU : MENU;
    }

    /** Below the pages: how large web pages show, the corner for the phone in the offhand with its size, and how the phone opens. */
    private static int rowBrowser() {
        return menu().size();
    }

    /** Only on a television, below that: the interface of a phone, or windows. */
    private static int rowInterface() {
        return rowBrowser() + 1;
    }

    private static int rowCorner() {
        return rowBrowser() + 1;
    }

    private static int rowCornerSize() {
        return rowCorner() + 1;
    }

    private static int rowLegacy() {
        return rowCornerSize() + 1;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (picker != null) {
            picker.render(graphics, mouseX, mouseY, partialTick);
            return;
        }
        scroll = Math.clamp(scroll, 0, Math.max(0, contentHeight() - AppArea.height()));
        graphics.pose().pushPose();
        graphics.pose().translate(0, -scroll, 0);
        renderPage(graphics, mouseX, mouseY < LIST_TOP ? mouseY : mouseY + scroll);
        graphics.pose().popPose();
        PhoneDraw.header(graphics, page.title);
    }

    private void renderPage(GuiGraphics graphics, int mouseX, int mouseY) {
        switch (page) {
            case MENU -> renderMenu(graphics, mouseX, mouseY);
            case THEME -> themes.render(graphics);
            case CASE -> phoneCase.render(graphics, mouseX, mouseY);
            case WALLPAPER -> renderWallpapers(graphics);
            case SOUNDS -> renderSounds(graphics, mouseX, mouseY);
            case CALLS -> renderCalls(graphics, mouseX, mouseY);
            case AI -> renderAi(graphics, mouseX, mouseY);
            case ABOUT -> renderAbout(graphics, mouseX, mouseY);
        }
    }

    /** How low the page reaches, which can be more than a phone on its side shows at once. */
    private int contentHeight() {
        return switch (page) {
            case MENU -> LIST_TOP + ((Device.current().canSwitch() ? rowInterface() : Device.current().isTv() ? rowBrowser() : rowLegacy()) + 1) * ROW;
            case THEME -> ThemePage.height();
            case CASE -> phoneCase.height();
            case WALLPAPER -> thumb(THUMBS - 1).y() + THUMB_HEIGHT + 4;
            case SOUNDS -> LIST_TOP + (ROW_FIRST_RINGTONE + PhoneSettings.RINGTONES) * ROW;
            case CALLS, AI, ABOUT -> AI_HEIGHT;
        };
    }

    private void renderMenu(GuiGraphics graphics, int mouseX, int mouseY) {
        for (int i = 0; i < menu().size(); i++) {
            row(graphics, i, rowAt(mouseX, mouseY) == i, menu().get(i).title, Component.literal(">"), Theme.muted());
        }
        amountRow(graphics, rowBrowser(), Component.translatable("phonecraft.settings.browser_size"),
                Component.literal(Device.current().settings().browserSize() + "%"));
        if (Device.current().canSwitch()) {
            row(graphics, rowInterface(), rowAt(mouseX, mouseY) == rowInterface(), Component.translatable("phonecraft.settings.interface"),
                    Component.translatable(Device.current().settings().desktop() ? "phonecraft.settings.interface.windows" : "phonecraft.settings.interface.phone"),
                    Theme.accentText());
        }
        if (Device.current().isTv()) {
            return;
        }
        row(graphics, rowCorner(), rowAt(mouseX, mouseY) == rowCorner(), Component.translatable("phonecraft.settings.corner"),
                Component.translatable("phonecraft.settings.corner." + ClientConfig.CORNER.get().name().toLowerCase(Locale.ROOT)), Theme.accentText());
        amountRow(graphics, rowCornerSize(), Component.translatable("phonecraft.settings.corner_size"), Component.literal(ClientConfig.CORNER_SIZE.get() + "%"));
        boolean legacy = ClientConfig.LEGACY_PHONE.get();
        row(graphics, rowLegacy(), rowAt(mouseX, mouseY) == rowLegacy(), Component.translatable("phonecraft.settings.legacy"),
                Component.translatable(legacy ? "phonecraft.on" : "phonecraft.off"), legacy ? Theme.accentText() : Theme.muted());
    }

    private void renderWallpapers(GuiGraphics graphics) {
        Optional<UUID> photo = Device.current().settings().photo();
        int selected = photo.isPresent() ? PHOTO_THUMB : PHOTO_THUMB + 1 + Device.current().settings().wallpaper();
        for (int i = 0; i < THUMBS; i++) {
            Area area = thumb(i);
            graphics.fill(area.x() - 2, area.y() - 2, area.x() + THUMB_WIDTH + 2, area.y() + THUMB_HEIGHT + 2, i == selected ? Theme.highlight() : Theme.edge());
            if (i != PHOTO_THUMB) {
                Wallpaper.values()[i - PHOTO_THUMB - 1].drawThumbnail(graphics, area.x(), area.y(), THUMB_WIDTH, THUMB_HEIGHT);
            } else if (photo.isEmpty() || !PhotoTextures.fillWithWallpaper(graphics, photo.get(), area)) {
                graphics.fill(area.x(), area.y(), area.x() + THUMB_WIDTH, area.y() + THUMB_HEIGHT, Theme.surface());
                PixelIcon.WALLPAPER.draw(graphics, area.x() + THUMB_WIDTH / 2 - 4, area.y() + 16, Theme.accentText());
                PhoneDraw.centered(graphics, Component.translatable("phonecraft.settings.photo"), area.x() + THUMB_WIDTH / 2, area.y() + 32,
                        THUMB_WIDTH - 2, Theme.text(), false);
            }
        }
    }

    private void renderSounds(GuiGraphics graphics, int mouseX, int mouseY) {
        PhoneSettings settings = Device.current().settings();
        int hovered = rowAt(mouseX, mouseY);
        Component volume = settings.volume() == 0 ? Component.translatable("phonecraft.settings.silent")
                : Component.literal(Integer.toString(settings.volume()));
        amountRow(graphics, ROW_VOLUME, Component.translatable("phonecraft.settings.volume"), volume);
        row(graphics, ROW_TAPS, hovered == ROW_TAPS, Component.translatable("phonecraft.settings.tap_sounds"),
                Component.translatable(settings.tapSounds() ? "phonecraft.on" : "phonecraft.off"),
                settings.tapSounds() ? Theme.accentText() : Theme.muted());
        PhoneDraw.text(graphics, Component.translatable("phonecraft.settings.ringtone"),
                MARGIN + 2, LIST_TOP + 2 * ROW + 8, AppArea.width() - 14, Theme.muted());
        for (Ringtone ringtone : Ringtone.values()) {
            int index = ROW_FIRST_RINGTONE + ringtone.ordinal();
            boolean selected = ringtone.ordinal() == settings.ringtone();
            row(graphics, index, hovered == index, ringtone.title(), Component.literal(selected ? "✔" : ""), Theme.accentText());
        }
    }

    private void renderCalls(GuiGraphics graphics, int mouseX, int mouseY) {
        int hovered = rowAt(mouseX, mouseY);
        amountRow(graphics, ROW_CALL_VOLUME, Component.translatable("phonecraft.settings.call_volume"), Component.literal(ClientConfig.CALL_VOLUME.get() + "%"));
        row(graphics, ROW_MICROPHONE, hovered == ROW_MICROPHONE, Component.translatable("phonecraft.settings.microphone"), Component.literal(">"), Theme.muted());
        String name = ClientConfig.MICROPHONE.get().replaceFirst("^OpenAL Soft on ", "");
        PhoneDraw.text(graphics, name.isEmpty() ? Component.translatable("phonecraft.settings.microphone.any") : Component.literal(name),
                MARGIN + 5, LIST_TOP + ROW_MICROPHONE_NAME * ROW + 3, AppArea.width() - 2 * MARGIN - 10, Theme.accentText());
        row(graphics, ROW_TEST, hovered == ROW_TEST, Component.translatable("phonecraft.settings.microphone.test"),
                Component.translatable(testing ? "phonecraft.on" : "phonecraft.off"), testing ? Theme.accentText() : Theme.muted());
        int y = LIST_TOP + (ROW_TEST + 1) * ROW + 2;
        if (testing) {
            graphics.fill(MARGIN + 2, y, AppArea.width() - MARGIN - 2, y + 4, Theme.surface());
            graphics.fill(MARGIN + 2, y, MARGIN + 2 + Math.round((AppArea.width() - 2 * MARGIN - 4) * Calls.microphoneLevel()), y + 4, Theme.accentText());
        }
        Component text = testing && Calls.microphoneProblem() != null ? Calls.microphoneProblem()
                : Component.translatable(testing ? "phonecraft.settings.microphone.testing" : "phonecraft.settings.microphone.text");
        y += 8;
        for (FormattedCharSequence line : PhoneDraw.wrap(text.getString(), AppArea.width() - 14)) {
            PhoneDraw.line(graphics, line, MARGIN + 2, y, Theme.muted());
            y += 10;
        }
    }

    private void clickCalls(double x, int row) {
        if (row == ROW_CALL_VOLUME && amountStep(x) != 0) {
            ClientConfig.changeCallVolume(amountStep(x));
        } else if (row == ROW_MICROPHONE || row == ROW_MICROPHONE_NAME) {
            Calls.chooseMicrophone();
        } else if (row == ROW_TEST) {
            testing = !testing;
        } else {
            return;
        }
        RingtonePlayer.tap();
    }

    private static void renderAi(GuiGraphics graphics, int mouseX, int mouseY) {
        Packets.AiStatus status = ClientPhone.aiStatus();
        if (status == null) {
            return;
        }
        row(graphics, 0, status.mayChange() && rowAt(mouseX, mouseY) == 0, Component.translatable("phonecraft.settings.ai_built_in"),
                Component.translatable(status.on() ? "phonecraft.on" : "phonecraft.off"), status.on() ? Theme.accentText() : Theme.muted());
        Component state = status.percent() >= 0 ? Component.translatable("phonecraft.settings.ai_downloading", status.percent())
                : Component.translatable(status.ready() ? "phonecraft.settings.ai_ready" : "phonecraft.settings.ai_missing");
        PhoneDraw.text(graphics, state, MARGIN + 2, LIST_TOP + ROW + 5, AppArea.width() - 14, Theme.text());
        if (status.percent() >= 0) {
            graphics.fill(MARGIN + 2, LIST_TOP + ROW + 17, AppArea.width() - MARGIN - 2, LIST_TOP + ROW + 21, Theme.surface());
            graphics.fill(MARGIN + 2, LIST_TOP + ROW + 17,
                    MARGIN + 2 + (AppArea.width() - 2 * MARGIN - 4) * status.percent() / 100, LIST_TOP + ROW + 21, Theme.accentText());
        }
        int y = LIST_TOP + ROW + 28;
        for (FormattedCharSequence line : PhoneDraw.wrap(Component.translatable(
                status.mayChange() ? "phonecraft.settings.ai_text" : "phonecraft.settings.ai_operators").getString(), AppArea.width() - 14)) {
            PhoneDraw.line(graphics, line, MARGIN + 2, y, Theme.muted());
            y += 10;
        }
    }

    private void renderAbout(GuiGraphics graphics, int mouseX, int mouseY) {
        Component number = Device.current().number().map(PhoneItem::format).<Component>map(Component::literal)
                .orElseGet(() -> Component.translatable("phonecraft.no_signal"));
        PhoneDraw.text(graphics, Component.translatable("phonecraft.settings.number"), MARGIN + 2, 26, AppArea.width() - 14, Theme.muted());
        PhoneDraw.text(graphics, number, MARGIN + 2, 38, AppArea.width() - 14, Theme.text());
        if (Device.current().number().isPresent()) {
            row(graphics, 2, rowAt(mouseX, mouseY) == 2, Component.translatable(
                    copiedTicks > 0 ? "phonecraft.settings.copied" : "phonecraft.settings.copy"), Component.empty(), Theme.muted());
        }
    }

    private static void row(GuiGraphics graphics, int index, boolean hovered, Component label, Component value, int valueColor) {
        int y = LIST_TOP + index * ROW;
        int valueWidth = PhoneDraw.width(value);
        PhoneDraw.panel(graphics, MARGIN, y, AppArea.width() - 2 * MARGIN, ROW - 1, hovered ? Theme.hover() : Theme.surface(), Theme.shade());
        PhoneDraw.text(graphics, label, MARGIN + 5, y + 5, AppArea.width() - 2 * MARGIN - 14 - valueWidth, Theme.text());
        PhoneDraw.text(graphics, value, AppArea.width() - MARGIN - 5 - valueWidth, y + 5, valueWidth, valueColor);
    }

    /** A row with a minus and a plus around its value. */
    private static void amountRow(GuiGraphics graphics, int index, Component label, Component value) {
        row(graphics, index, false, label, Component.empty(), Theme.muted());
        int y = LIST_TOP + index * ROW + 5;
        PhoneDraw.text(graphics, Component.literal("-"), AppArea.width() - 60, y, 10, Theme.accentText());
        PhoneDraw.centered(graphics, value, AppArea.width() - 36, y, 36, Theme.text(), false);
        PhoneDraw.text(graphics, Component.literal("+"), AppArea.width() - 15, y, 10, Theme.accentText());
    }

    /** What a click on such a row does: -1, 1, or 0 when it is on the label. */
    private static int amountStep(double x) {
        return x < AppArea.width() - 66 ? 0 : x < AppArea.width() - 36 ? -1 : 1;
    }

    private static int rowAt(double x, double y) {
        return x < MARGIN || x >= AppArea.width() - MARGIN || y < LIST_TOP ? -1 : (int) (y - LIST_TOP) / ROW;
    }

    private static int thumbColumns() {
        return Math.min(THUMBS, AppArea.width() / (THUMB_WIDTH + THUMB_GAP));
    }

    private static Area thumb(int index) {
        int left = (AppArea.width() - thumbColumns() * (THUMB_WIDTH + THUMB_GAP) + THUMB_GAP) / 2;
        return new Area(left + index % thumbColumns() * (THUMB_WIDTH + THUMB_GAP), 26 + index / thumbColumns() * (THUMB_HEIGHT + THUMB_GAP + 3),
                THUMB_WIDTH, THUMB_HEIGHT);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        if (picker != null) {
            return picker.mouseScrolled(x, y, amount);
        }
        scroll -= (int) (amount * ROW);
        return true;
    }

    @Override
    public boolean mouseClicked(double x, double shownY, int button) {
        if (picker != null) {
            return picker.mouseClicked(x, shownY, button);
        }
        if (button != 0 || shownY < LIST_TOP - 4) {
            return false;
        }
        double y = shownY + scroll;
        int row = rowAt(x, y);
        switch (page) {
            case MENU -> {
                if (row >= 0 && row < menu().size()) {
                    page = menu().get(row);
                    themes = new ThemePage();
                    phoneCase = new CasePage();
                    scroll = 0;
                    PacketDistributor.sendToServer(new Packets.OpenAiStatus());
                    RingtonePlayer.tap();
                } else if (row == rowBrowser() && amountStep(x) != 0) {
                    PhoneSettings settings = Device.current().settings();
                    Device.current().save(settings.withBrowserSize(settings.browserSize() + amountStep(x) * PhoneSettings.BROWSER_SIZE_STEP));
                    RingtonePlayer.tap();
                } else if (row == rowInterface() && Device.current().canSwitch()) {
                    RingtonePlayer.tap();
                    PhoneSettings settings = Device.current().settings();
                    Device.current().save(settings.withDesktop(!settings.desktop()));
                } else if (row == rowCorner() && !Device.current().isTv()) {
                    ClientConfig.nextCorner();
                    RingtonePlayer.tap();
                } else if (row == rowCornerSize() && !Device.current().isTv() && amountStep(x) != 0) {
                    ClientConfig.changeCornerSize(amountStep(x));
                    RingtonePlayer.tap();
                } else if (row == rowLegacy() && !Device.current().isTv()) {
                    ClientConfig.openLegacyPhone(!ClientConfig.LEGACY_PHONE.get());
                    RingtonePlayer.tap();
                }
            }
            case THEME -> themes.mouseClicked(x, y);
            case CASE -> phoneCase.mouseClicked(x, y);
            case WALLPAPER -> clickWallpaper(x, y);
            case SOUNDS -> clickSounds(x, row);
            case CALLS -> clickCalls(x, row);
            case AI -> {
                Packets.AiStatus status = ClientPhone.aiStatus();
                if (row == 0 && status != null && status.mayChange()) {
                    RingtonePlayer.tap();
                    PacketDistributor.sendToServer(new Packets.SetBuiltInAi(!status.on()));
                }
            }
            case ABOUT -> Device.current().number().filter(number -> row == 2).ifPresent(number -> {
                Minecraft.getInstance().keyboardHandler.setClipboard(PhoneItem.format(number));
                copiedTicks = 30;
                RingtonePlayer.tap();
            });
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double moveX, double moveY) {
        return page == Page.THEME && themes.mouseDragged(moveX) || page == Page.CASE && phoneCase.mouseDragged(moveX, moveY);
    }

    @Override
    public void mouseReleased(double x, double y, int button) {
        themes.mouseReleased();
        phoneCase.mouseReleased();
    }

    private void clickWallpaper(double x, double y) {
        for (int i = 0; i < THUMBS; i++) {
            if (thumb(i).contains(x, y)) {
                RingtonePlayer.tap();
                if (i == PHOTO_THUMB) {
                    picker = GalleryApp.picker(photo -> {
                        Device.current().save(Device.current().settings().withPhoto(Optional.of(photo)));
                        closePicker();
                    }, this::closePicker);
                } else {
                    Device.current().save(Device.current().settings().withWallpaper(i - PHOTO_THUMB - 1));
                }
            }
        }
    }

    private void closePicker() {
        if (picker != null) {
            picker.closed();
            picker = null;
        }
    }

    private void clickSounds(double x, int row) {
        PhoneSettings settings = Device.current().settings();
        if (row == ROW_VOLUME && amountStep(x) != 0) {
            Device.current().save(settings.withVolume(settings.volume() + amountStep(x)));
            RingtonePlayer.tap();
        } else if (row == ROW_TAPS) {
            Device.current().save(settings.withTapSounds(!settings.tapSounds()));
            RingtonePlayer.tap();
        } else if (row >= ROW_FIRST_RINGTONE && row < ROW_FIRST_RINGTONE + PhoneSettings.RINGTONES) {
            int index = row - ROW_FIRST_RINGTONE;
            Device.current().save(settings.withRingtone(index));
            RingtonePlayer.play(settings.withRingtone(index));
        }
    }

    @Override
    public void tick() {
        if (page == Page.CALLS && testing) {
            Calls.testMicrophone();
        }
        if (copiedTicks > 0) {
            copiedTicks--;
        }
        if (page == Page.AI && ++age % REFRESH_TICKS == 0) {
            PacketDistributor.sendToServer(new Packets.OpenAiStatus());
        }
    }

    @Override
    public boolean back() {
        if (picker != null) {
            return picker.back();
        }
        if (page == Page.MENU) {
            return false;
        }
        if (page == Page.CASE && phoneCase.back()) {
            return true;
        }
        RingtonePlayer.stop();
        testing = false;
        page = Page.MENU;
        return true;
    }

    @Override
    public void closed() {
        closePicker();
        RingtonePlayer.stop();
    }
}
