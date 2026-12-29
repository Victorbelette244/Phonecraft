package com.phonecraft.client.app.messages;

import com.phonecraft.PhoneItem;
import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.Device;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhoneTextField;
import com.phonecraft.client.PhoneUi;
import com.phonecraft.client.PhotoTextures;
import com.phonecraft.client.PixelIcon;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.client.app.AppView;
import com.phonecraft.client.app.gallery.GalleryApp;
import com.phonecraft.client.call.Calls;
import com.phonecraft.client.call.VoicePlayer;
import com.phonecraft.client.call.VoiceRecorder;
import com.phonecraft.data.Group;
import com.phonecraft.data.PhoneMessage;
import com.phonecraft.data.PhoneStorage;
import com.phonecraft.data.VoiceNote;
import com.phonecraft.network.Packets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

/** One conversation: bubbles, the box to write in, the page to name the other number, and photos shown large. That of a group has its own page. */
final class ThreadView implements AppView {
    private static final int TOP = 16;
    private static final int LINE = 9;
    private static final int BAR_HEIGHT = 12;
    /** Where the bars of a voice message start, beside the button. */
    private static final int BARS_LEFT = 14;
    private static final int RECORDING_COLOR = 0xFFE03C3C;
    /** Texts further apart than this, in game ticks, get the time written between them. */
    private static final int TIME_GAP = 1000;
    private static Area headerArea() {
        return new Area(0, 0, AppArea.width(), TOP);
    }
    private static Area callArea(boolean video) {
        return new Area(AppArea.width() - (video ? 15 : 31), 0, 15, TOP);
    }
    private static Area attachArea() {
        return new Area(2, AppArea.height() - 19, 18, 18);
    }
    private static Area inputArea() {
        return new Area(21, AppArea.height() - 19, AppArea.width() - 42, 18);
    }
    private static Area sendArea() {
        return new Area(AppArea.width() - 20, AppArea.height() - 19, 18, 18);
    }
    private static Area nameBoxArea() {
        return new Area(8, 40, AppArea.width() - 16, 18);
    }
    private static Area nameSaveArea() {
        return new Area(8, 62, AppArea.width() - 16, 18);
    }
    /** How far apart the bars of a voice message are. */
    private static int barStep() {
        return Math.min(3, (textWidth() - BARS_LEFT) / VoiceNote.BARS);
    }

    private Area keepArea() {
        return PhotoTextures.largeButton(shownPhoto, 0, 1);
    }

    /** Where the conversation ends and the bar to write in starts. */
    private static int bottom() {
        return AppArea.height() - 21;
    }

    /** Bubbles leave some room beside them, so that it shows whose they are. */
    private static int textWidth() {
        return Math.min(AppArea.width() - 42, 180);
    }

    private enum Page { TEXTS, NAME, PHOTO }

    /** A bubble's place, measured from the top of the whole conversation. */
    private record Bubble(PhoneMessage message, List<FormattedCharSequence> lines, boolean own, boolean showTime, boolean showSender,
            int y, Area area) {}

    private final PhoneUi phone;
    private final String peer;
    private final PhoneTextField input =
            new PhoneTextField(PhoneMessage.MAX_LENGTH, false, Component.translatable("phonecraft.messages.write"));
    private final PhoneTextField name =
            new PhoneTextField(PhoneStorage.MAX_NAME, false, Component.translatable("phonecraft.messages.name_hint"));
    private Page page = Page.TEXTS;
    private UUID attachment;
    private UUID shownPhoto;
    private List<PhoneMessage> laidOut = List.of();
    private int laidOutWidth;
    private List<Bubble> bubbles = List.of();
    private int contentHeight;
    /** How far the conversation is scrolled up from its end. */
    private int scroll;

    ThreadView(PhoneUi phone, String peer, UUID attachment) {
        this.phone = phone;
        this.peer = peer;
        this.attachment = attachment;
    }

    // Drawing

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        switch (page) {
            case TEXTS -> renderTexts(graphics, mouseX, mouseY);
            case NAME -> {
                PhoneDraw.header(graphics, Component.translatable("phonecraft.messages.name"));
                PhoneDraw.centered(graphics, Component.literal(PhoneItem.format(peer)), AppArea.width() / 2, 24, AppArea.width(), Theme.muted(), false);
                name.render(graphics, nameBoxArea());
                PhoneDraw.button(graphics, nameSaveArea(), Component.translatable("phonecraft.messages.save"), mouseX, mouseY);
            }
            case PHOTO -> {
                PhotoTextures.drawLarge(graphics, shownPhoto);
                if (!ClientPhone.photos().contains(shownPhoto)) {
                    PhoneDraw.button(graphics, keepArea(), Component.translatable("phonecraft.messages.keep"), mouseX, mouseY);
                }
            }
        }
    }

    private void renderTexts(GuiGraphics graphics, int mouseX, int mouseY) {
        layOut();
        int offset = offset();
        for (Bubble bubble : bubbles) {
            Area area = bubble.area;
            int y = area.y() + offset;
            if (y > bottom() || y + area.height() < 0) {
                continue;
            }
            if (bubble.showTime) {
                long time = bubble.message.time();
                Component label = PhoneDraw.day(time).copy().append(" ").append(PhoneDraw.clock(time));
                PhoneDraw.centered(graphics, label, AppArea.width() / 2, bubble.y + offset + 2, AppArea.width(), Theme.faint(), false);
            }
            if (bubble.message.event().isPresent()) {
                for (int i = 0; i < bubble.lines.size(); i++) {
                    PhoneDraw.line(graphics, bubble.lines.get(i), (AppArea.width() - PhoneDraw.width(bubble.lines.get(i))) / 2, y + i * LINE, Theme.muted());
                }
                continue;
            }
            if (bubble.showSender) {
                PhoneDraw.text(graphics, Component.literal(ClientPhone.nameOf(bubble.message.from())), area.x() + 2, y - 10, textWidth(), Theme.accentText());
            }
            PhoneDraw.panel(graphics, area.x(), y, area.width(), area.height(),
                    bubble.own ? Theme.accent() : Theme.hover(), bubble.own ? Theme.accentShade() : Theme.shade());
            int textY = y + 4;
            if (bubble.message.photo().isPresent()) {
                PhotoTextures.drawThumbnail(graphics, bubble.message.photo().get(), area.x() + 4, y + 4);
                textY += PhotoTextures.THUMB_HEIGHT + 3;
            }
            if (bubble.message.voice().isPresent()) {
                renderVoice(graphics, bubble.message.voice().get(), area.x() + 5, y + 4, bubble.own);
            }
            for (FormattedCharSequence line : bubble.lines) {
                PhoneDraw.line(graphics, line, area.x() + 5, textY, bubble.own ? Theme.onAccent() : Theme.text());
                textY += LINE;
            }
        }

        graphics.fill(0, bottom(), AppArea.width(), AppArea.height(), Theme.background());
        if (isRecording()) {
            renderRecording(graphics, mouseX, mouseY);
        } else {
            renderInput(graphics, mouseX, mouseY);
        }
        String title = ClientPhone.openName();
        PhoneDraw.header(graphics, title.isEmpty() && Group.isId(peer) ? Component.translatable("phonecraft.messages.group")
                : Component.literal(title.isEmpty() ? PhoneItem.format(peer) : title));
        if (!Group.isId(peer)) {
            for (boolean video : new boolean[]{false, true}) {
                Area area = callArea(video);
                (video ? PixelIcon.VIDEO : PixelIcon.CALL).draw(graphics, area.x() + 2, 3, area.contains(mouseX, mouseY) ? Theme.accentText() : Theme.text());
            }
        }
    }

    private void renderInput(GuiGraphics graphics, int mouseX, int mouseY) {
        PhoneDraw.button(graphics, attachArea(), Component.literal(attachment == null ? "+" : "x"), mouseX, mouseY);
        if (attachment != null) {
            graphics.fill(2, attachArea().y() - PhotoTextures.THUMB_HEIGHT - 6, 6 + PhotoTextures.THUMB_WIDTH, attachArea().y() - 2, Theme.highlight());
            PhotoTextures.drawThumbnail(graphics, attachment, 4, attachArea().y() - PhotoTextures.THUMB_HEIGHT - 4);
        }
        input.render(graphics, inputArea());
        PhoneDraw.button(graphics, sendArea(), hasDraft() ? Component.literal(">") : Component.empty(), mouseX, mouseY);
        if (!hasDraft()) {
            PixelIcon.MICROPHONE.drawIn(graphics, sendArea(), Theme.text());
        }
    }

    /** Measures the bubbles again when the conversation or the size of the screen has changed. */
    private void layOut() {
        List<PhoneMessage> messages = ClientPhone.messages();
        if (messages == laidOut && laidOutWidth == AppArea.width()) {
            return;
        }
        laidOutWidth = AppArea.width();
        laidOut = messages;
        bubbles = new ArrayList<>();
        String own = Device.current().number().orElse("");
        int y = 2;
        long lastTime = Long.MIN_VALUE / 2;
        String lastSender = "";
        for (PhoneMessage message : messages) {
            boolean showTime = Math.abs(message.time() - lastTime) >= TIME_GAP;
            lastTime = message.time();
            if (message.event().isPresent()) {
                List<FormattedCharSequence> lines = PhoneDraw.wrap(ClientPhone.preview(message, own).getString(), AppArea.width() - 12);
                int top = y + (showTime ? 12 : 0);
                bubbles.add(new Bubble(message, lines, false, showTime, false, y, new Area(0, top, AppArea.width(), lines.size() * LINE)));
                y = top + lines.size() * LINE + 3;
                lastSender = "";
                continue;
            }
            List<FormattedCharSequence> lines = PhoneDraw.wrap(message.text(), textWidth());
            int width = lines.stream().mapToInt(PhoneDraw::width).max().orElse(0) + 9;
            int height = lines.size() * LINE + 8;
            if (message.photo().isPresent()) {
                width = Math.max(width, PhotoTextures.THUMB_WIDTH + 8);
                height += PhotoTextures.THUMB_HEIGHT + (lines.isEmpty() ? 2 : 3);
            }
            if (message.voice().isPresent()) {
                width = BARS_LEFT + VoiceNote.BARS * barStep() + 9;
                height = BAR_HEIGHT + LINE + 9;
            }
            boolean mine = message.from().equals(own);
            boolean showSender = Group.isId(peer) && !mine && (showTime || !message.from().equals(lastSender));
            lastSender = message.from();
            int top = y + (showTime ? 12 : 0) + (showSender ? 10 : 0);
            bubbles.add(new Bubble(message, lines, mine, showTime, showSender, y,
                    new Area(mine ? AppArea.width() - 4 - width : 4, top, width, height)));
            y = top + height + 3;
        }
        contentHeight = y;
    }

    /** What to add to a bubble's place to get where it is on the screen: short conversations start at the top. */
    private int offset() {
        return TOP + Math.min(0, bottom() - TOP - contentHeight + scroll);
    }

    // Input

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        switch (page) {
            case TEXTS -> clickTexts(x, y);
            case NAME -> {
                if (nameSaveArea().contains(x, y)) {
                    saveName();
                }
            }
            case PHOTO -> {
                if (keepArea().contains(x, y) && !ClientPhone.photos().contains(shownPhoto)) {
                    RingtonePlayer.tap();
                    ClientPhone.send(number -> new Packets.KeepPhoto(number, shownPhoto));
                }
            }
        }
        return true;
    }

    private void clickTexts(double x, double y) {
        if (!Group.isId(peer) && (callArea(false).contains(x, y) || callArea(true).contains(x, y))) {
            RingtonePlayer.tap();
            Calls.place(peer, callArea(true).contains(x, y));
        } else if (headerArea().contains(x, y)) {
            RingtonePlayer.tap();
            if (Group.isId(peer)) {
                phone.show(new GroupInfo(phone, peer));
                return;
            }
            name.set(ClientPhone.openName());
            page = Page.NAME;
        } else if (isRecording() && y >= bottom()) {
            if (attachArea().contains(x, y)) {
                RingtonePlayer.tap();
                VoiceRecorder.cancel(this);
            } else if (sendArea().contains(x, y)) {
                sendVoice();
            }
        } else if (attachArea().contains(x, y)) {
            RingtonePlayer.tap();
            if (attachment != null) {
                attachment = null;
            } else {
                String draft = input.text();
                phone.show(GalleryApp.picker(photo -> reopen(photo, draft), () -> reopen(null, draft)));
            }
        } else if (sendArea().contains(x, y)) {
            if (hasDraft()) {
                send();
            } else {
                record();
            }
        } else if (y > TOP && y < bottom()) {
            for (Bubble bubble : bubbles) {
                Area area = bubble.area;
                if (bubble.message.photo().isPresent() && area.contains(x, y - offset())) {
                    RingtonePlayer.tap();
                    shownPhoto = bubble.message.photo().get();
                    page = Page.PHOTO;
                }
                if (bubble.message.voice().isPresent() && area.contains(x, y - offset())) {
                    clickVoice(bubble.message.voice().get(), x - area.x() - 5 - BARS_LEFT);
                }
            }
        }
    }

    private void reopen(UUID photo, String draft) {
        ThreadView view = new ThreadView(phone, peer, photo);
        view.input.set(draft);
        phone.show(view);
    }

    private void send() {
        String text = input.text().strip();
        if (!hasDraft()) {
            return;
        }
        RingtonePlayer.tap();
        Optional<UUID> photo = Optional.ofNullable(attachment);
        ClientPhone.send(number -> new Packets.SendText(number, peer, text, photo));
        input.set("");
        attachment = null;
        scroll = 0;
    }

    private boolean hasDraft() {
        return !input.text().isBlank() || attachment != null;
    }

    // Voice messages

    private boolean isRecording() {
        return VoiceRecorder.isRecordedBy(this);
    }

    /** Only the player themselves can turn on their microphone, and send what it heard. That matters on a television, which others can tap. */
    private static boolean isOwnMicrophone() {
        boolean own = !Device.current().isUsedByOther();
        if (!own) {
            ClientPhone.showNotice(Component.translatable("phonecraft.messages.not_your_microphone"));
        }
        return own;
    }

    private static boolean isInCall() {
        if (Calls.isInCall()) {
            ClientPhone.showNotice(Component.translatable("phonecraft.messages.voice_in_call"));
        }
        return Calls.isInCall();
    }

    private void record() {
        RingtonePlayer.tap();
        if (isOwnMicrophone() && !isInCall()) {
            VoicePlayer.stop();
            VoiceRecorder.start(this);
        }
    }

    private void sendVoice() {
        RingtonePlayer.tap();
        if (!isOwnMicrophone()) {
            return;
        }
        boolean tooShort = VoiceRecorder.frames() < VoiceNote.MIN_FRAMES;
        byte[] sound = VoiceRecorder.finish();
        if (tooShort || sound.length == 0) {
            ClientPhone.showNotice(Component.translatable(tooShort ? "phonecraft.messages.voice_too_short" : "phonecraft.messages.voice_silent"));
            return;
        }
        ClientPhone.send(number -> new Packets.SendVoice(number, peer, sound));
        scroll = 0;
    }

    private static void clickVoice(VoiceNote voice, double inBars) {
        if (inBars < 0 || !VoicePlayer.isPlaying(voice)) {
            RingtonePlayer.tap();
            if (!isInCall()) {
                VoicePlayer.toggle(voice);
            }
        } else {
            VoicePlayer.seek(voice, inBars / (VoiceNote.BARS * barStep()));
        }
    }

    private static void renderVoice(GuiGraphics graphics, VoiceNote voice, int x, int y, boolean own) {
        int color = own ? Theme.onAccent() : Theme.text();
        int faint = Theme.mix(own ? Theme.accent() : Theme.hover(), color, 0.45);
        boolean plays = VoicePlayer.isPlaying(voice);
        int position = VoicePlayer.position(voice);
        (plays ? PixelIcon.PAUSE : PixelIcon.PLAY).draw(graphics, x, y + 2, color);
        for (int i = 0; i < VoiceNote.BARS; i++) {
            int height = Math.max(2, Math.round(voice.bar(i) * BAR_HEIGHT));
            int left = x + BARS_LEFT + i * barStep();
            int top = y + (BAR_HEIGHT - height) / 2;
            boolean heard = position * VoiceNote.BARS > i * voice.frames();
            graphics.fill(left, top, left + barStep() - 1, top + height, heard || position == 0 ? color : faint);
        }
        PhoneDraw.text(graphics, Calls.time(position > 0 ? VoiceNote.seconds(position) : voice.seconds()), x + BARS_LEFT, y + BAR_HEIGHT + 2, 60, color);
    }

    /** Takes the place of the box to write in: a button to throw it away, how long it is and how loud, and a button to send it. */
    private static void renderRecording(GuiGraphics graphics, int mouseX, int mouseY) {
        Area area = inputArea();
        PhoneDraw.button(graphics, attachArea(), Component.empty(), mouseX, mouseY);
        PixelIcon.DELETE.drawIn(graphics, attachArea(), Theme.text());
        PhoneDraw.panel(graphics, area.x(), area.y(), area.width(), area.height(), Theme.field(), Theme.edge());
        boolean listening = VoiceRecorder.isListening();
        int middle = area.y() + area.height() / 2;
        if (!listening || Util.getMillis() / 500 % 2 == 0) {
            graphics.fill(area.x() + 5, middle - 2, area.x() + 9, middle + 2, listening ? RECORDING_COLOR : Theme.muted());
        }
        Component time = Calls.time(VoiceNote.seconds(VoiceRecorder.frames()));
        PhoneDraw.text(graphics, time, area.x() + 13, middle - 4, 30, Theme.text());
        int left = area.x() + 17 + PhoneDraw.width(time);
        int width = area.x() + area.width() - 5 - left;
        if (listening && Calls.microphoneProblem() != null) {
            PhoneDraw.text(graphics, Calls.microphoneProblem(), left, middle - 4, width, Theme.muted());
        } else {
            graphics.fill(left, middle - 1, left + width, middle + 1, Theme.shade());
            graphics.fill(left, middle - 1, left + Math.round(width * Calls.microphoneLevel()), middle + 1, Theme.accentText());
        }
        PhoneDraw.button(graphics, sendArea(), Component.literal(">"), mouseX, mouseY);
    }

    @Override
    public void tick() {
        VoiceRecorder.keep(this);
    }

    private void saveName() {
        RingtonePlayer.tap();
        ClientPhone.send(number -> new Packets.NameContact(number, peer, name.text()));
        page = Page.TEXTS;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        scroll = Math.clamp(scroll + (int) (amount * 18), 0, Math.max(0, contentHeight - (bottom() - TOP)));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        boolean enter = key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER;
        return switch (page) {
            case TEXTS -> {
                if (enter && isRecording()) {
                    sendVoice();
                } else if (enter) {
                    send();
                }
                yield enter || isRecording() || input.keyPressed(key);
            }
            case NAME -> {
                if (enter) {
                    saveName();
                }
                yield enter || name.keyPressed(key);
            }
            case PHOTO -> false;
        };
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        return switch (page) {
            case TEXTS -> isRecording() || input.charTyped(character);
            case NAME -> name.charTyped(character);
            case PHOTO -> false;
        };
    }

    @Override
    public boolean back() {
        if (page == Page.TEXTS) {
            phone.show(new MessagesApp(phone, null));
        } else {
            page = Page.TEXTS;
        }
        return true;
    }

    @Override
    public void opened() {
        ClientPhone.openThread(peer);
    }

    @Override
    public void closed() {
        ClientPhone.closeThread();
        VoiceRecorder.cancel(this);
        VoicePlayer.stop();
    }
}
