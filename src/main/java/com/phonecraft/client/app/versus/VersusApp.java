package com.phonecraft.client.app.versus;

import com.phonecraft.PhoneItem;
import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhoneTextField;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.client.app.AppView;
import com.phonecraft.data.Conversation;
import com.phonecraft.data.Group;
import com.phonecraft.data.PhoneStorage;
import com.phonecraft.network.VersusPackets.Challenge;
import com.phonecraft.network.VersusPackets.MatchInfo;
import com.phonecraft.network.VersusPackets.OpenMatches;
import com.phonecraft.network.VersusPackets.UseMatch;
import com.phonecraft.network.VersusPackets.UseMatch.Action;
import com.phonecraft.versus.GameKind;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

/** The Versus app: board games against another phone. It has a list of games, two pages to start one, and the board. */
public final class VersusApp implements AppView {
    private static final int TOP = 18;
    private static final int PEOPLE_TOP = 38;
    private static final int ROW = 27;
    private static final int NUMBER_LENGTH = 7;

    private enum Page { LIST, GAMES, PEOPLE, MATCH }

    private record Person(String number, String name) {}

    private final PhoneTextField search = new PhoneTextField(PhoneStorage.MAX_NAME, false, Component.translatable("phonecraft.versus.search"));
    private Page page = Page.LIST;
    private GameKind game = GameKind.CHESS;
    private UUID open;
    private BoardPage board;
    private int scroll;

    public static Component title(GameKind game) {
        return Component.translatable("phonecraft.versus.game." + game.getSerializedName());
    }

    @Override
    public void opened() {
        ClientPhone.send(OpenMatches::new);
    }

    private void go(Page to) {
        page = to;
        scroll = 0;
        search.set("");
    }

    private void openMatch(UUID id) {
        go(Page.MATCH);
        open = id;
        board = new BoardPage(id, () -> go(Page.LIST));
    }

    // What there is

    /** The number that is typed, or those that match: contacts, and whoever this phone texted with. */
    private List<Person> people() {
        Map<String, String> names = new TreeMap<>(ClientPhone.contacts());
        names.keySet().removeIf(Group::isId);
        for (Conversation conversation : ClientPhone.conversations()) {
            if (!Group.isId(conversation.peer())) {
                names.putIfAbsent(conversation.peer(), "");
            }
        }
        for (MatchInfo match : Matches.all()) {
            names.putIfAbsent(match.peer(), "");
        }
        String wanted = search.text().strip().toLowerCase(Locale.ROOT);
        String digits = wanted.replaceAll("[^0-9]", "");
        List<Person> people = new ArrayList<>();
        names.forEach((number, name) -> {
            if (name.toLowerCase(Locale.ROOT).contains(wanted) || !digits.isEmpty() && number.contains(digits)) {
                people.add(new Person(number, name));
            }
        });
        people.sort(Comparator.comparing((Person person) -> person.name.isEmpty()).thenComparing(Person::name, String.CASE_INSENSITIVE_ORDER));
        if (digits.length() == NUMBER_LENGTH && !names.containsKey(digits)) {
            people.addFirst(new Person(digits, ""));
        }
        return people;
    }

    private int rows() {
        return switch (page) {
            case LIST -> Matches.all().size();
            case GAMES -> GameKind.values().length;
            case PEOPLE -> people().size();
            case MATCH -> 0;
        };
    }

    private int top() {
        return page == Page.PEOPLE ? PEOPLE_TOP : TOP;
    }

    private int bottom() {
        return page == Page.LIST ? newArea().y() - 2 : AppArea.height();
    }

    private Area row(int index) {
        return new Area(4, top() + index * ROW - scroll, AppArea.width() - 8, ROW - 2);
    }

    private static Area newArea() {
        return new Area(6, AppArea.height() - 20, AppArea.width() - 12, 18);
    }

    private static Area searchArea() {
        return new Area(4, 18, AppArea.width() - 8, 17);
    }

    private static Area acceptArea() {
        int width = Math.min(90, AppArea.width() - 20);
        return new Area((AppArea.width() - width) / 2, AppArea.height() - 44, width, 18);
    }

    private static Area declineArea() {
        Area accept = acceptArea();
        return new Area(accept.x(), accept.y() + 20, accept.width(), 18);
    }

    // Drawing

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        MatchInfo match = page == Page.MATCH ? Matches.find(open) : null;
        if (page == Page.MATCH) {
            if (match == null) {
                PhoneDraw.header(graphics, Component.translatable("phonecraft.app.versus"));
                PhoneDraw.centered(graphics, Component.translatable("phonecraft.versus.gone"), AppArea.width() / 2, AppArea.height() / 2, AppArea.width() - 8, Theme.muted(), false);
            } else if (match.accepted()) {
                board.render(graphics, match, mouseX, mouseY);
            } else {
                renderInvitation(graphics, match, mouseX, mouseY);
            }
            return;
        }
        scroll = Math.clamp(scroll, 0, Math.max(0, top() + rows() * ROW - bottom()));
        int pointed = mouseY >= top() && mouseY < bottom() ? mouseY : -1;
        List<MatchInfo> matches = Matches.all();
        List<Person> people = page == Page.PEOPLE ? people() : List.of();
        for (int i = 0; i < rows(); i++) {
            Area area = row(i);
            if (area.y() + ROW <= top() || area.y() >= bottom()) {
                continue;
            }
            PhoneDraw.row(graphics, area, area.contains(mouseX, pointed));
            switch (page) {
                case LIST -> {
                    MatchInfo each = matches.get(i);
                    renderRow(graphics, area, each.game(), Component.literal(ClientPhone.nameOf(each.peer())), status(each),
                            Matches.isWaiting(each) ? Theme.highlight() : Theme.muted());
                }
                case GAMES -> {
                    GameKind each = GameKind.values()[i];
                    renderRow(graphics, area, each, title(each), Component.translatable("phonecraft.versus.about." + each.getSerializedName()), Theme.muted());
                }
                default -> {
                    Person person = people.get(i);
                    Component number = Component.literal(PhoneItem.format(person.number));
                    renderRow(graphics, area, game, person.name.isEmpty() ? number : Component.literal(person.name),
                            person.name.isEmpty() ? Component.translatable("phonecraft.versus.invite") : number, Theme.muted());
                }
            }
        }
        if (rows() == 0) {
            String text = Component.translatable(page == Page.LIST ? "phonecraft.versus.empty" : "phonecraft.versus.nobody").getString();
            renderLines(graphics, text, AppArea.height() / 2 - 14, Theme.muted());
        }
        graphics.fill(0, 0, AppArea.width(), top() - 1, Theme.background());
        PhoneDraw.header(graphics, switch (page) {
            case LIST -> Component.translatable("phonecraft.app.versus");
            case GAMES -> Component.translatable("phonecraft.versus.new");
            default -> title(game);
        });
        if (page == Page.PEOPLE) {
            search.render(graphics, searchArea());
        } else if (page == Page.LIST) {
            graphics.fill(0, bottom(), AppArea.width(), AppArea.height(), Theme.background());
            PhoneDraw.button(graphics, newArea(), Component.translatable("phonecraft.versus.new"), mouseX, mouseY);
        }
    }

    private static Component status(MatchInfo match) {
        if (!match.accepted()) {
            return Component.translatable(match.side() == 0 ? "phonecraft.versus.waiting" : "phonecraft.versus.news.invited", title(match.game()));
        }
        return match.isOver() ? BoardPage.result(match)
                : Component.translatable(Matches.isWaiting(match) ? "phonecraft.versus.your_turn" : "phonecraft.versus.their_turn");
    }

    private static void renderRow(GuiGraphics graphics, Area area, GameKind game, Component name, Component text, int color) {
        Pieces.draw(graphics, game, Pieces.emblem(game), area.x() + 4, area.y() + 3, 17);
        PhoneDraw.text(graphics, name, area.x() + 25, area.y() + 3, area.width() - 30, Theme.text());
        PhoneDraw.text(graphics, text, area.x() + 25, area.y() + 13, area.width() - 30, color);
    }

    private static int renderLines(GuiGraphics graphics, String text, int y, int color) {
        for (FormattedCharSequence line : PhoneDraw.wrap(text, AppArea.width() - 16)) {
            PhoneDraw.line(graphics, line, (AppArea.width() - PhoneDraw.width(line)) / 2, y, color);
            y += 10;
        }
        return y;
    }

    private void renderInvitation(GuiGraphics graphics, MatchInfo match, int mouseX, int mouseY) {
        boolean own = match.side() == 0;
        PhoneDraw.header(graphics, title(match.game()));
        int y = 20;
        if (!AppArea.isShort()) {
            Pieces.draw(graphics, match.game(), Pieces.emblem(match.game()), AppArea.width() / 2 - 22, 24, 44);
            y = 76;
        }
        y = renderLines(graphics, Component.translatable(own ? "phonecraft.versus.you_invited" : "phonecraft.versus.they_invited",
                ClientPhone.nameOf(match.peer()), title(match.game())).getString(), y, Theme.text());
        if (y + 24 < acceptArea().y()) {
            renderLines(graphics, Component.translatable("phonecraft.versus.pace").getString(), y + 4, Theme.muted());
        }
        if (!own) {
            PhoneDraw.button(graphics, acceptArea(), Component.translatable("phonecraft.versus.accept"), mouseX, mouseY);
        }
        PhoneDraw.button(graphics, declineArea(), Component.translatable(own ? "phonecraft.versus.withdraw" : "phonecraft.versus.decline"), mouseX, mouseY);
    }

    // Input

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (page == Page.MATCH) {
            MatchInfo match = Matches.find(open);
            if (match != null && match.accepted()) {
                board.click(match, x, y);
            } else if (match != null) {
                clickInvitation(match, x, y);
            }
            return true;
        }
        if (page == Page.LIST && newArea().contains(x, y)) {
            RingtonePlayer.tap();
            go(Page.GAMES);
            return true;
        }
        for (int i = 0; i < rows() && y >= top() && y < bottom(); i++) {
            if (row(i).contains(x, y)) {
                RingtonePlayer.tap();
                switch (page) {
                    case LIST -> openMatch(Matches.all().get(i).id());
                    case GAMES -> {
                        game = GameKind.values()[i];
                        go(Page.PEOPLE);
                    }
                    default -> invite(people().get(i));
                }
                return true;
            }
        }
        return true;
    }

    private void clickInvitation(MatchInfo match, double x, double y) {
        if (acceptArea().contains(x, y) && match.side() == 1) {
            RingtonePlayer.tap();
            ClientPhone.send(own -> new UseMatch(own, match.id(), Action.ACCEPT, 0));
        } else if (declineArea().contains(x, y)) {
            RingtonePlayer.tap();
            ClientPhone.send(own -> new UseMatch(own, match.id(), Action.REMOVE, 0));
            go(Page.LIST);
        }
    }

    private void invite(Person person) {
        ClientPhone.send(own -> new Challenge(own, person.number, game));
        go(Page.LIST);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        scroll -= (int) (amount * ROW);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (page != Page.PEOPLE) {
            return false;
        }
        if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) && people().size() == 1) {
            invite(people().getFirst());
            return true;
        }
        scroll = 0;
        return search.keyPressed(key);
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        return page == Page.PEOPLE && search.charTyped(character);
    }

    @Override
    public boolean back() {
        if (page == Page.LIST) {
            return false;
        }
        if (page != Page.MATCH || !board.back()) {
            go(page == Page.PEOPLE ? Page.GAMES : Page.LIST);
        }
        return true;
    }
}
