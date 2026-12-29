package com.phonecraft.client.app.notes;

import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.Device;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.client.app.AppView;
import com.phonecraft.data.NoteBook;
import com.phonecraft.data.NoteBook.Note;
import com.phonecraft.network.Packets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** The player's own notes. They are the same on every phone, tablet and television, and save by themselves. */
public final class NotesApp implements AppView {
    private static final int TOP = 18;
    private static final int ROW = 26;
    private static final int BUTTON = 18;
    private static final int TICKS_BEFORE_SAVING = 20;

    private int scroll;
    /** The open note, which is null while the list shows. */
    private UUID open;
    private NoteEditor editor;
    /** The text as the server last had it. */
    private String saved = "";
    private int ticksUnsaved;
    private boolean confirmDelete;

    public NotesApp() {
        ClientPhone.openNotes();
    }

    // Where everything goes

    private static Area rowArea(int index) {
        return new Area(3, TOP + index * (ROW + 2), AppArea.width() - 6, ROW);
    }

    private static Area bottomArea() {
        return new Area(3, AppArea.height() - 20, AppArea.width() - 6, BUTTON);
    }

    private static Area deleteArea() {
        return new Area(AppArea.width() - 63, AppArea.height() - 20, 60, BUTTON);
    }

    private static Area textArea() {
        return new Area(3, TOP, AppArea.width() - 6, AppArea.height() - TOP - 22);
    }

    private static Area showMineArea() {
        return new Area(AppArea.width() / 2 - 45, AppArea.height() / 2 - 9, 90, BUTTON);
    }

    // The open note

    private void open(UUID id, String text) {
        open = id;
        editor = new NoteEditor(text);
        saved = text;
        ticksUnsaved = 0;
        confirmDelete = false;
    }

    private void close() {
        save();
        open = null;
        editor = null;
    }

    private boolean isUnsaved() {
        return editor != null && !editor.text().equals(saved);
    }

    private void save() {
        if (isUnsaved()) {
            saved = editor.text();
            ClientPhone.saveNote(open, saved);
        }
        ticksUnsaved = 0;
    }

    /** Whether whoever used the device last is the one whose notes it shows. The server checks that as well. */
    private static boolean canEdit(Packets.Notes notes) {
        return notes.yours() != Device.current().isUsedByOther();
    }

    private static boolean refuse(Packets.Notes notes) {
        if (!canEdit(notes)) {
            ClientPhone.showNotice(Component.translatable("phonecraft.notice.not_your_notes"));
            return true;
        }
        return false;
    }

    @Override
    public void tick() {
        Packets.Notes notes = ClientPhone.notes();
        if (editor == null || notes == null) {
            return;
        }
        if (notes.owner().isEmpty()) {
            open = null; // Its player has left the television.
            editor = null;
            return;
        }
        if (isUnsaved()) {
            if (++ticksUnsaved >= TICKS_BEFORE_SAVING) {
                save();
            }
            return;
        }
        // The note may have changed on another device of the same player.
        String text = notes.notes().stream().filter(note -> note.id().equals(open)).map(Note::text).findFirst().orElse("");
        if (!text.equals(saved) && !(text.isEmpty() && saved.isBlank())) {
            if (text.isEmpty()) {
                open = null;
                editor = null;
            } else {
                editor.set(text);
                saved = text;
            }
        }
    }

    // Drawing

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        Packets.Notes notes = ClientPhone.notes();
        if (notes == null || notes.owner().isEmpty()) {
            if (notes == null) {
                PhoneDraw.centered(graphics, Component.translatable("phonecraft.lua.loading"),
                        AppArea.width() / 2, AppArea.height() / 2 - 4, AppArea.width() - 8, Theme.muted(), false);
            } else {
                PhoneDraw.button(graphics, showMineArea(), Component.translatable("phonecraft.notes.show_mine"), mouseX, mouseY);
            }
            PhoneDraw.header(graphics, Component.translatable("phonecraft.app.notes"));
            return;
        }
        if (editor != null) {
            editor.render(graphics, textArea(), canEdit(notes));
            Area delete = deleteArea();
            PhoneDraw.text(graphics, Component.literal(editor.text().length() + "/" + NoteBook.MAX_LENGTH), 6, delete.y() + 5, delete.x() - 9, Theme.muted());
            PhoneDraw.button(graphics, delete, Component.translatable(
                    confirmDelete ? "phonecraft.gallery.confirm" : "phonecraft.gallery.delete"), mouseX, mouseY);
        } else {
            renderList(graphics, notes.notes(), mouseX, mouseY);
        }
        PhoneDraw.header(graphics, Device.current().isTv() ? Component.translatable("phonecraft.notes.of", notes.owner())
                : Component.translatable("phonecraft.app.notes"));
    }

    private void renderList(GuiGraphics graphics, List<Note> notes, int mouseX, int mouseY) {
        int bottom = bottomArea().y() - 2;
        scroll = Math.clamp(scroll, 0, maxScroll(notes));
        int listMouseY = mouseY >= TOP && mouseY < bottom ? mouseY : -1;
        for (int i = 0; i < notes.size(); i++) {
            Area area = scrolled(i);
            if (area.y() + area.height() <= 0 || area.y() >= bottom) {
                continue;
            }
            Note note = notes.get(i);
            PhoneDraw.row(graphics, area, area.contains(mouseX, listMouseY));
            PhoneDraw.text(graphics, Component.literal(note.title()), area.x() + 5, area.y() + 3, area.width() - 10, Theme.text());
            String preview = note.preview();
            PhoneDraw.text(graphics, Component.literal(time(note.changedAt()) + (preview.isEmpty() ? "" : "  " + preview)),
                    area.x() + 5, area.y() + 13, area.width() - 10, Theme.muted());
        }
        if (notes.isEmpty()) {
            int y = AppArea.height() / 2 - 20;
            for (var line : PhoneDraw.wrap(Component.translatable("phonecraft.notes.empty").getString(), AppArea.width() - 12)) {
                PhoneDraw.line(graphics, line, (AppArea.width() - PhoneDraw.width(line)) / 2, y, Theme.muted());
                y += 10;
            }
        }
        graphics.fill(0, bottom, AppArea.width(), AppArea.height(), Theme.background());
        PhoneDraw.button(graphics, bottomArea(), Component.translatable("phonecraft.notes.new"), mouseX, mouseY);
    }

    /** The time of a note from today, or else its date. */
    private static String time(long changedAt) {
        Locale locale = Locale.forLanguageTag(Minecraft.getInstance().getLanguageManager().getSelected().replace('_', '-'));
        var changed = Instant.ofEpochMilli(changedAt).atZone(ZoneId.systemDefault());
        if (changed.toLocalDate().equals(LocalDate.now())) {
            LocalTime time = changed.toLocalTime();
            return String.format("%02d:%02d", time.getHour(), time.getMinute());
        }
        return changed.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(locale));
    }

    private Area scrolled(int index) {
        Area area = rowArea(index);
        return new Area(area.x(), area.y() - scroll, area.width(), area.height());
    }

    private static int maxScroll(List<Note> notes) {
        return Math.max(0, rowArea(notes.size()).y() - bottomArea().y() + 2);
    }

    // Input

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        Packets.Notes notes = ClientPhone.notes();
        if (notes == null) {
            return true;
        }
        if (notes.owner().isEmpty()) {
            if (showMineArea().contains(x, y)) {
                RingtonePlayer.tap();
                ClientPhone.openNotes();
            }
        } else if (editor != null) {
            clickNote(notes, x, y);
        } else if (bottomArea().contains(x, y)) {
            RingtonePlayer.tap();
            if (!refuse(notes)) {
                open(UUID.randomUUID(), "");
            }
        } else if (y >= TOP && y < bottomArea().y() - 2) {
            for (int i = 0; i < notes.notes().size(); i++) {
                if (scrolled(i).contains(x, y)) {
                    RingtonePlayer.tap();
                    open(notes.notes().get(i).id(), notes.notes().get(i).text());
                    break;
                }
            }
        }
        return true;
    }

    private void clickNote(Packets.Notes notes, double x, double y) {
        if (!deleteArea().contains(x, y)) {
            confirmDelete = false;
            if (textArea().contains(x, y)) {
                editor.clicked(x, y, textArea());
            }
            return;
        }
        RingtonePlayer.tap();
        if (refuse(notes)) {
            return;
        }
        if (!confirmDelete) {
            confirmDelete = true;
            return;
        }
        if (notes.notes().stream().anyMatch(note -> note.id().equals(open))) {
            ClientPhone.saveNote(open, "");
        }
        open = null;
        editor = null;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        Packets.Notes notes = ClientPhone.notes();
        if (editor != null) {
            editor.scrolled(amount, textArea());
        } else if (notes != null) {
            scroll = Math.clamp(scroll - (int) (amount * 14), 0, maxScroll(notes.notes()));
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        Packets.Notes notes = ClientPhone.notes();
        if (editor == null || notes == null) {
            return false;
        }
        if (canEdit(notes)) {
            confirmDelete = false;
            editor.keyPressed(key, textArea());
        }
        return true;
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        Packets.Notes notes = ClientPhone.notes();
        if (editor == null || notes == null) {
            return false;
        }
        if (!refuse(notes)) {
            editor.charTyped(character);
        }
        return true;
    }

    @Override
    public boolean back() {
        if (editor == null) {
            return false;
        }
        close();
        return true;
    }

    @Override
    public void closed() {
        save();
    }
}
