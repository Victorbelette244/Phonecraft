package com.phonecraft.client.app.ai;

import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.LuaIcons;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhoneTextField;
import com.phonecraft.client.PhoneUi;
import com.phonecraft.client.PixelIcon;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.client.app.AppView;
import com.phonecraft.client.app.lua.AppsApp;
import com.phonecraft.client.app.lua.LuaAppView;
import com.phonecraft.data.AiChats.Entry;
import com.phonecraft.data.AiChats.Kind;
import com.phonecraft.data.AppFiles;
import com.phonecraft.data.AppInfo;
import com.phonecraft.network.Packets;
import com.phonecraft.network.Packets.AiChat.Activity;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

/** A chat with the AI, which also makes and changes apps for this device. */
public final class AiApp implements AppView {
    private static final int TOP = 18;
    private static final int LINE = 10;
    private static final int TAB = 14;
    private static final int GAP = 3;
    private static final int MAX_LINES = 3;
    private static final int APP_HEIGHT = 42;
    private static final int APP_WIDTH = 104;

    private static final List<String> IDEAS = List.of("phonecraft.ai.idea.recipe", "phonecraft.ai.idea.app", "phonecraft.ai.idea.joke");
    private static final int IDEA_APP = 1;

    /** An entry's place, measured from the top of the whole conversation. */
    private record Bubble(Entry entry, List<FormattedCharSequence> lines, Area area) {}

    private final PhoneUi phone;
    /** Whether this was opened from the Apps app, where back then leads. */
    private final boolean fromApps;
    private final PhoneTextField message = field("phonecraft.ai.chat_hint");
    private final PhoneTextField wish = field("phonecraft.ai.hint");
    private final PhoneTextField change = field("phonecraft.ai.change_hint");
    private boolean wantsApp;
    /** The app to change, or an empty text for a new one. */
    private String target = "";
    private boolean confirmClear;
    private List<Entry> laidOut = List.of();
    private int laidOutWidth;
    private List<Bubble> bubbles = List.of();
    private int contentHeight;
    /** How far the conversation is scrolled up from its end. */
    private int scroll;

    public AiApp(PhoneUi phone) {
        this(phone, false);
    }

    private AiApp(PhoneUi phone, boolean fromApps) {
        this.phone = phone;
        this.fromApps = fromApps;
        ClientPhone.send(Packets.OpenAiChat::new);
    }

    /** Ready to describe a new app, or a change to the app with the given name if it is not empty. */
    public static AiApp forApp(PhoneUi phone, String name) {
        AiApp view = new AiApp(phone, true);
        view.wantsApp = true;
        view.target = name;
        return view;
    }

    private static PhoneTextField field(String hint) {
        return new PhoneTextField(AppFiles.MAX_REQUEST, false, Component.translatable(hint));
    }

    // Where everything goes

    private PhoneTextField input() {
        return !wantsApp ? message : target.isEmpty() ? wish : change;
    }

    private Area inputArea() {
        String text = input().text();
        int width = AppArea.width() - 26;
        int lines = Math.clamp(PhoneDraw.wrap(text.isEmpty() ? input().hint().getString() : text + "_", width - 11).size(), 1, MAX_LINES);
        int height = lines * LINE + 11;
        return new Area(3, AppArea.height() - height - 1, width, height);
    }

    private static Area sendArea() {
        return new Area(AppArea.width() - 21, AppArea.height() - 20, 18, 18);
    }

    private Area chatTab() {
        return new Area(3, inputArea().y() - TAB - 2, AppArea.width() / 3 - 3, TAB);
    }

    private Area appTab() {
        int x = AppArea.width() / 3 + 2;
        return new Area(x, chatTab().y(), AppArea.width() - x - 3, TAB);
    }

    private int bottom() {
        return chatTab().y() - 2;
    }

    private static Area clearArea() {
        return new Area(AppArea.width() - 16, 0, 16, 16);
    }

    private static Area ideaArea(int index) {
        return new Area(6, AppArea.height() / 2 - 34 + index * 20, AppArea.width() - 12, 18);
    }

    private static int textWidth() {
        return Math.min(AppArea.width() - 26, 220);
    }

    private static Area openArea(Area bubble) {
        return new Area(bubble.x() + 4, bubble.y() + 21, 47, 16);
    }

    private static Area changeArea(Area bubble) {
        return new Area(bubble.x() + 53, bubble.y() + 21, 47, 16);
    }

    /** Measures the bubbles again when the conversation or the size of the screen has changed. */
    private void layOut(List<Entry> entries) {
        if (entries == laidOut && laidOutWidth == AppArea.width()) {
            return;
        }
        laidOut = entries;
        laidOutWidth = AppArea.width();
        bubbles = new ArrayList<>();
        int y = 2;
        for (Entry entry : entries) {
            String text = switch (entry.kind()) {
                case PROBLEM -> Component.translatable(entry.text()).getString();
                case WISH -> entry.app().isEmpty() ? entry.text() : entry.app() + ": " + entry.text();
                default -> entry.text();
            };
            List<FormattedCharSequence> lines = PhoneDraw.wrap(text, textWidth());
            int width = entry.kind() == Kind.APP ? APP_WIDTH : lines.stream().mapToInt(PhoneDraw::width).max().orElse(0) + 9;
            int height = entry.kind() == Kind.APP ? APP_HEIGHT : lines.size() * LINE + 8;
            bubbles.add(new Bubble(entry, lines, new Area(entry.isFromPlayer() ? AppArea.width() - 4 - width : 4, y, width, height)));
            y += height + GAP;
        }
        contentHeight = y;
    }

    private int contentHeight(Activity activity) {
        return contentHeight + (activity == Activity.NONE ? 0 : activityLines(activity).size() * LINE + 16);
    }

    private static List<FormattedCharSequence> activityLines(Activity activity) {
        return activity == Activity.WRITING ? PhoneDraw.wrap(Component.translatable("phonecraft.ai.busy").getString(), AppArea.width() - 12) : List.of();
    }

    /** What to add to a bubble's place to get where it is on the screen: short conversations start at the top. */
    private int offset(Activity activity) {
        return TOP + Math.min(0, bottom() - TOP - contentHeight(activity) + scroll);
    }

    // Drawing

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        Packets.AiChat chat = ClientPhone.aiChat();
        if (chat == null) {
            PhoneDraw.centered(graphics, Component.translatable("phonecraft.lua.loading"),
                    AppArea.width() / 2, AppArea.height() / 2 - 4, AppArea.width() - 8, Theme.muted(), false);
            PhoneDraw.header(graphics, Component.translatable("phonecraft.app.ai"));
            return;
        }
        int listMouseY = mouseY >= TOP && mouseY < bottom() ? mouseY : -1;
        if (chat.entries().isEmpty()) {
            PhoneDraw.centered(graphics, Component.translatable("phonecraft.ai.welcome"), AppArea.width() / 2, ideaArea(0).y() - 16, AppArea.width() - 8, Theme.text(), false);
            for (int i = 0; i < IDEAS.size(); i++) {
                PhoneDraw.row(graphics, ideaArea(i), ideaArea(i).contains(mouseX, listMouseY));
                PhoneDraw.centered(graphics, Component.translatable(IDEAS.get(i)), AppArea.width() / 2, ideaArea(i).y() + 4, ideaArea(i).width() - 6, Theme.body(), false);
            }
        }
        layOut(chat.entries());
        int offset = offset(chat.activity());
        for (Bubble bubble : bubbles) {
            Area area = moved(bubble.area, offset);
            if (area.y() < bottom() && area.y() + area.height() > 0) {
                renderBubble(graphics, bubble, area, mouseX, listMouseY);
            }
        }
        if (chat.activity() != Activity.NONE) {
            renderActivity(graphics, chat.activity(), contentHeight + offset);
        }
        graphics.fill(0, bottom(), AppArea.width(), AppArea.height(), Theme.background());
        renderTab(graphics, chatTab(), Component.translatable("phonecraft.ai.tab_chat"), !wantsApp, mouseX, mouseY);
        renderTab(graphics, appTab(), target.isEmpty() ? Component.translatable("phonecraft.ai.tab_app")
                : Component.translatable("phonecraft.ai.tab_change", target), wantsApp, mouseX, mouseY);
        input().renderWrapped(graphics, inputArea());
        PhoneDraw.button(graphics, sendArea(), Component.empty(), mouseX, mouseY);
        PixelIcon.SEND.drawIn(graphics, sendArea(), Theme.onAccent());
        PhoneDraw.header(graphics, Component.translatable(confirmClear ? "phonecraft.ai.clear" : "phonecraft.app.ai"));
        if (!chat.entries().isEmpty() && chat.activity() == Activity.NONE) {
            PixelIcon.DELETE.drawIn(graphics, clearArea(), Theme.onAccent());
        }
    }

    private static Area moved(Area area, int down) {
        return new Area(area.x(), area.y() + down, area.width(), area.height());
    }

    private static void renderTab(GuiGraphics graphics, Area area, Component title, boolean chosen, int mouseX, int mouseY) {
        PhoneDraw.panel(graphics, area.x(), area.y(), area.width(), area.height(),
                chosen ? Theme.accent() : area.contains(mouseX, mouseY) ? Theme.hover() : Theme.surface(), chosen ? Theme.accentShade() : Theme.shade());
        PhoneDraw.centered(graphics, title, area.x() + area.width() / 2, area.y() + 2, area.width() - 4, chosen ? Theme.onAccent() : Theme.text(), false);
    }

    private void renderBubble(GuiGraphics graphics, Bubble bubble, Area area, int mouseX, int mouseY) {
        if (bubble.entry.kind() == Kind.APP) {
            renderApp(graphics, bubble.entry.app(), area, mouseX, mouseY);
            return;
        }
        boolean own = bubble.entry.isFromPlayer();
        boolean problem = bubble.entry.kind() == Kind.PROBLEM;
        if (!problem) {
            PhoneDraw.panel(graphics, area.x(), area.y(), area.width(), area.height(), own ? Theme.accent() : Theme.hover(), own ? Theme.accentShade() : Theme.shade());
        }
        int y = area.y() + 4;
        for (FormattedCharSequence line : bubble.lines) {
            PhoneDraw.line(graphics, line, area.x() + 5, y, own ? Theme.onAccent() : problem ? Theme.muted() : Theme.text());
            y += LINE;
        }
    }

    private static void renderApp(GuiGraphics graphics, String name, Area area, int mouseX, int mouseY) {
        PhoneDraw.panel(graphics, area.x(), area.y(), area.width(), area.height(), Theme.hover(), Theme.shade());
        Optional<AppInfo> app = app(name);
        app.ifPresent(info -> graphics.blit(LuaIcons.of(info), area.x() + 4, area.y() + 3, 0, 0, 16, 16, 16, 16));
        int left = app.isPresent() ? 24 : 5;
        PhoneDraw.text(graphics, Component.literal(name), area.x() + left, area.y() + 7, area.width() - left - 4, Theme.text());
        if (app.isPresent()) {
            PhoneDraw.button(graphics, openArea(area), Component.translatable("phonecraft.apps.open"), mouseX, mouseY);
            PhoneDraw.button(graphics, changeArea(area), Component.translatable("phonecraft.ai.change"), mouseX, mouseY);
        } else {
            PhoneDraw.text(graphics, Component.translatable("phonecraft.ai.removed"), area.x() + 5, area.y() + 24, area.width() - 10, Theme.muted());
        }
    }

    private static Optional<AppInfo> app(String name) {
        return ClientPhone.apps().stream().filter(app -> app.name().equals(name)).findFirst();
    }

    private static void renderActivity(GuiGraphics graphics, Activity activity, int y) {
        int step = (int) (System.currentTimeMillis() / 250 % 4);
        for (int i = 0; i < 3; i++) {
            int size = i == step ? 8 : 6;
            PhoneDraw.panel(graphics, 12 + i * 12 - size / 2, y + 6 - size / 2, size, size, Theme.accentText(), Theme.accentText());
        }
        y += 14;
        for (FormattedCharSequence line : activityLines(activity)) {
            PhoneDraw.line(graphics, line, 6, y, Theme.muted());
            y += LINE;
        }
    }

    // Input

    private void send() {
        String text = input().text().strip();
        Packets.AiChat chat = ClientPhone.aiChat();
        if (!text.isEmpty() && chat != null && chat.activity() == Activity.NONE) {
            input().set("");
            ask(wantsApp, target, text);
            wantsApp = false;
            target = "";
        }
    }

    private void ask(boolean app, String name, String text) {
        RingtonePlayer.tap();
        scroll = 0;
        ClientPhone.send(number -> new Packets.AskAi(number, app, name, text));
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        Packets.AiChat chat = ClientPhone.aiChat();
        if (chat == null) {
            return true;
        }
        boolean clear = clearArea().contains(x, y) && !chat.entries().isEmpty() && chat.activity() == Activity.NONE;
        if (clear) {
            RingtonePlayer.tap();
            if (confirmClear) {
                ClientPhone.send(Packets.ClearAiChat::new);
            }
        } else if (sendArea().contains(x, y)) {
            send();
        } else if (chatTab().contains(x, y)) {
            RingtonePlayer.tap();
            wantsApp = false;
            target = "";
        } else if (appTab().contains(x, y)) {
            RingtonePlayer.tap();
            wantsApp = true;
        } else if (y >= TOP && y < bottom()) {
            clickChat(chat, x, y);
        }
        confirmClear = clear && !confirmClear;
        return true;
    }

    private void clickChat(Packets.AiChat chat, double x, double y) {
        for (int i = 0; chat.entries().isEmpty() && i < IDEAS.size(); i++) {
            if (ideaArea(i).contains(x, y) && chat.activity() == Activity.NONE) {
                ask(i == IDEA_APP, "", Component.translatable(IDEAS.get(i)).getString());
            }
        }
        for (Bubble bubble : bubbles) {
            Area area = moved(bubble.area, offset(chat.activity()));
            Optional<AppInfo> app = bubble.entry.kind() == Kind.APP ? app(bubble.entry.app()) : Optional.empty();
            if (app.isPresent() && openArea(area).contains(x, y)) {
                RingtonePlayer.tap();
                phone.show(LuaAppView.open(app.get()));
            } else if (app.isPresent() && changeArea(area).contains(x, y)) {
                RingtonePlayer.tap();
                wantsApp = true;
                target = app.get().name();
            }
        }
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        Packets.AiChat chat = ClientPhone.aiChat();
        if (chat != null) {
            scroll = Math.clamp(scroll + (int) (amount * 18), 0, Math.max(0, contentHeight(chat.activity()) - (bottom() - TOP)));
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            send();
            return true;
        }
        return input().keyPressed(key);
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        return input().charTyped(character);
    }

    @Override
    public boolean back() {
        if (fromApps) {
            phone.show(new AppsApp(phone));
        }
        return fromApps;
    }
}
