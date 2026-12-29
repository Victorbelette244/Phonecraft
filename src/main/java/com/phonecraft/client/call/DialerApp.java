package com.phonecraft.client.call;

import com.phonecraft.PhoneItem;
import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhoneTextField;
import com.phonecraft.client.PixelIcon;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.client.app.AppView;
import com.phonecraft.data.CallLog;
import com.phonecraft.network.Packets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** The Phone app: the last calls, the contacts, and a keypad. */
public final class DialerApp implements AppView {
    private static final int TOP = 18;
    private static final int ROW = 24;
    private static final int TABS = 17;
    private static final int BUTTON = 18;
    private static final int NUMBER_LENGTH = 7;
    private static final String[] KEYS = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "<", "0", ""};

    private enum Tab {
        RECENT(PixelIcon.CLOCK), CONTACTS(PixelIcon.PERSON), KEYPAD(PixelIcon.KEYPAD);

        final PixelIcon icon;

        Tab(PixelIcon icon) {
            this.icon = icon;
        }

        Component title() {
            return Component.translatable("phonecraft.phone." + name().toLowerCase(Locale.ROOT));
        }

        Area area() {
            int width = AppArea.width() / values().length;
            return new Area(ordinal() * width, AppArea.height() - TABS, width, TABS);
        }
    }

    private record Row(String peer, Component name, CallLog.Entry call) {}

    private final PhoneTextField number = new PhoneTextField(NUMBER_LENGTH, true, Component.translatable("phonecraft.messages.number_hint"));
    private Tab tab = Tab.RECENT;
    private int scroll;

    @Override
    public void opened() {
        ClientPhone.send(own -> new Packets.OpenCallLog(own, false));
    }

    private List<Row> rows() {
        if (tab == Tab.RECENT) {
            return Calls.log().stream().map(call -> new Row(call.peer(), Component.literal(ClientPhone.nameOf(call.peer())), call)).toList();
        }
        List<Row> rows = new ArrayList<>();
        ClientPhone.contacts().forEach((peer, name) -> rows.add(new Row(peer, Component.literal(name), null)));
        rows.sort(Comparator.comparing(row -> row.name.getString(), String.CASE_INSENSITIVE_ORDER));
        return rows;
    }

    private static int bottom() {
        return AppArea.height() - TABS;
    }

    private Area row(int index) {
        return new Area(4, TOP + index * ROW - scroll, AppArea.width() - 8, ROW - 1);
    }

    private static Area callArea(Area row) {
        return new Area(row.x() + row.width() - 2 * BUTTON - 4, row.y() + 2, BUTTON, BUTTON);
    }

    private static Area videoArea(Area row) {
        return new Area(row.x() + row.width() - BUTTON - 2, row.y() + 2, BUTTON, BUTTON);
    }

    private static Area numberArea() {
        return new Area(8, TOP + 2, AppArea.width() - 16, 18);
    }

    /** The keys take the room there is. Where that is low, there are six in a row. */
    private static Area key(int index) {
        int columns = AppArea.isShort() ? 6 : 3;
        int rows = KEYS.length / columns;
        int top = TOP + 24;
        int height = Math.min(26, (bottom() - top - 24) / rows);
        int width = Math.min(36, (AppArea.width() - 12) / columns);
        return new Area((AppArea.width() - columns * width + 2) / 2 + index % columns * width, top + index / columns * height, width - 2, height - 2);
    }

    private static Area dialArea(boolean video) {
        int width = Math.min(60, (AppArea.width() - 20) / 2);
        return new Area(AppArea.width() / 2 + (video ? 2 : -2 - width), bottom() - 22, width, BUTTON);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (tab == Tab.KEYPAD) {
            number.render(graphics, numberArea());
            for (int i = 0; i < KEYS.length; i++) {
                if (!KEYS[i].isEmpty()) {
                    PhoneDraw.button(graphics, key(i), Component.literal(KEYS[i]), mouseX, mouseY);
                }
            }
            CallBar.round(graphics, dialArea(false), PixelIcon.CALL, CallBar.GREEN, dialArea(false).contains(mouseX, mouseY));
            CallBar.round(graphics, dialArea(true), PixelIcon.VIDEO, CallBar.GREEN, dialArea(true).contains(mouseX, mouseY));
        } else {
            List<Row> rows = rows();
            scroll = Math.clamp(scroll, 0, Math.max(0, TOP + rows.size() * ROW - bottom()));
            for (int i = 0; i < rows.size(); i++) {
                if (row(i).y() + ROW > TOP && row(i).y() < bottom()) {
                    renderRow(graphics, rows.get(i), row(i), mouseX, mouseY >= TOP && mouseY < bottom() ? mouseY : -1);
                }
            }
            if (rows.isEmpty()) {
                int y = AppArea.height() / 2 - 20;
                for (var line : PhoneDraw.wrap(Component.translatable(tab == Tab.RECENT ? "phonecraft.phone.no_calls" : "phonecraft.phone.no_contacts").getString(),
                        AppArea.width() - 16)) {
                    PhoneDraw.line(graphics, line, (AppArea.width() - PhoneDraw.width(line)) / 2, y, Theme.muted());
                    y += 10;
                }
            }
        }
        PhoneDraw.header(graphics, tab.title());
        for (Tab each : Tab.values()) {
            Area area = each.area();
            graphics.fill(area.x(), area.y(), each == Tab.KEYPAD ? AppArea.width() : area.x() + area.width(), area.y() + TABS, Theme.surface());
            each.icon.draw(graphics, area.x() + (area.width() - 9) / 2, area.y() + 5, each == tab ? Theme.accentText() : Theme.muted());
            if (area.contains(mouseX, mouseY) && each != tab) {
                PixelIcon.label(graphics, area, each.title());
            }
        }
    }

    private static void renderRow(GuiGraphics graphics, Row row, Area area, int mouseX, int mouseY) {
        PhoneDraw.panel(graphics, area.x(), area.y(), area.width(), area.height(), Theme.surface(), Theme.shade());
        int room = callArea(area).x() - area.x() - 8;
        boolean missed = row.call != null && row.call.isMissed();
        PhoneDraw.text(graphics, row.name, area.x() + 5, area.y() + 3, room, missed ? 0xFFE0525C : Theme.text());
        PhoneDraw.text(graphics, row.call == null ? Component.literal(PhoneItem.format(row.peer)) : describe(row.call), area.x() + 5, area.y() + 12, room, Theme.muted());
        CallBar.round(graphics, callArea(area), PixelIcon.CALL, CallBar.GREEN, callArea(area).contains(mouseX, mouseY));
        CallBar.round(graphics, videoArea(area), PixelIcon.VIDEO, CallBar.GREEN, videoArea(area).contains(mouseX, mouseY));
    }

    private static Component describe(CallLog.Entry call) {
        if (call.seconds() == 0) {
            return Component.translatable(call.incoming() ? "phonecraft.phone.missed" : "phonecraft.phone.unanswered");
        }
        return Component.translatable(call.incoming() ? "phonecraft.phone.incoming" : "phonecraft.phone.outgoing", Calls.time(call.seconds()));
    }

    private void call(String peer, boolean video) {
        RingtonePlayer.tap();
        Calls.place(peer, video);
    }

    private void dial(boolean video) {
        if (number.text().length() == NUMBER_LENGTH) {
            call(number.text(), video);
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        for (Tab each : Tab.values()) {
            if (each.area().contains(x, y)) {
                RingtonePlayer.tap();
                tab = each;
                scroll = 0;
                return true;
            }
        }
        if (tab == Tab.KEYPAD) {
            for (int i = 0; i < KEYS.length; i++) {
                if (!KEYS[i].isEmpty() && key(i).contains(x, y)) {
                    RingtonePlayer.tap();
                    if (KEYS[i].equals("<")) {
                        number.backspace();
                    } else {
                        number.insert(KEYS[i]);
                    }
                }
            }
            if (dialArea(false).contains(x, y) || dialArea(true).contains(x, y)) {
                dial(dialArea(true).contains(x, y));
            }
            return true;
        }
        List<Row> rows = rows();
        for (int i = 0; i < rows.size() && y >= TOP && y < bottom(); i++) {
            if (callArea(row(i)).contains(x, y) || videoArea(row(i)).contains(x, y)) {
                call(rows.get(i).peer, videoArea(row(i)).contains(x, y));
                break;
            }
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        scroll -= (int) (amount * ROW / 2);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (tab != Tab.KEYPAD) {
            return false;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            dial(false);
            return true;
        }
        return number.keyPressed(key);
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        return tab == Tab.KEYPAD && number.charTyped(character);
    }
}
