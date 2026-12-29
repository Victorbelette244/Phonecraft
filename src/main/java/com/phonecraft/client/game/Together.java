package com.phonecraft.client.game;

import com.phonecraft.client.Device;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.game.GameView.Choice;
import com.phonecraft.game.party.PartyLine;
import com.phonecraft.network.PartyPackets;
import com.phonecraft.network.PartyPackets.Member;
import com.phonecraft.network.PartyPackets.PartyInfo;
import com.phonecraft.network.PartyPackets.PartyState;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.PacketDistributor;

/** The party that a 3D game is in, if any, and the pages of its menu to find one, start one and invite others. */
final class Together implements PartyLine {
    private static final int TICKS_BETWEEN_ASKING = 30;
    private static final int MAX_INVITABLE = 11;
    private static final int[] COLORS = {0xFF3FB7C4, 0xFFFF8E5B, 0xFFFFD84D, 0xFFB98CFF, 0xFF6BCB77, 0xFFE98BB4, 0xFFF4F6FB, 0xFF7FA8FF};

    private enum Page { FIND, PARTY, INVITE }

    private final GameView view;
    private final String number = Device.current().numberInUse();
    /** What has arrived since the game was last drawn. */
    private final Queue<CustomPacketPayload> arrived = new ArrayDeque<>();
    /** Null while the game shows its own menu. */
    private Page page;
    private List<PartyInfo> parties;
    /** Null outside a party. */
    private PartyState state;
    private int ticks;

    Together(GameView view) {
        this.view = view;
        Parties.open(number, this);
    }

    private void send(CustomPacketPayload packet) {
        if (Minecraft.getInstance().getConnection() != null) {
            PacketDistributor.sendToServer(packet);
        }
    }

    // The party

    boolean isOn() {
        return state != null;
    }

    @Override
    public int self() {
        return state == null ? 0 : state.self();
    }

    @Override
    public int host() {
        return state == null ? 0 : state.host();
    }

    @Override
    public void say(int to, byte[] data) {
        if (state != null && data.length <= MAX_BYTES) {
            send(new PartyPackets.Say(number, to, data));
        }
    }

    String name(int index) {
        return state == null ? "?" : state.members().stream().filter(member -> member.index() == index).map(Member::name).findFirst().orElse("?");
    }

    static int color(int index) {
        return COLORS[Math.floorMod(index, COLORS.length)];
    }

    int color() {
        return color(self());
    }

    void receive(CustomPacketPayload packet) {
        arrived.add(packet);
    }

    /** Called when the game is drawn, so that it all happens on the right device. */
    void handleArrived() {
        for (CustomPacketPayload packet = arrived.poll(); packet != null; packet = arrived.poll()) {
            switch (packet) {
                case PartyPackets.Parties found -> parties = found.parties();
                case PartyPackets.Heard heard -> {
                    if (state != null) {
                        view.heard(heard.from(), heard.data());
                    }
                }
                case PartyState next -> change(next);
                default -> { }
            }
        }
    }

    private void change(PartyState next) {
        if (next.id() == 0) {
            if (state != null) {
                state = null;
                view.partyEnded();
            }
            if (page != null) {
                page = Page.FIND;
            }
            if (!next.news().isEmpty()) {
                view.show(text(next.news()));
            }
            return;
        }
        PartyState before = state;
        state = next;
        if (before == null || before.id() != next.id()) {
            if (before != null) {
                view.partyEnded();
            }
            boolean starts = isHost();
            page = starts ? Page.PARTY : null;
            view.partyStarted();
            next.members().stream().filter(member -> member.index() != next.self()).forEach(member -> view.friendCame(member.index()));
            return;
        }
        for (Member member : before.members()) {
            if (!next.members().contains(member)) {
                view.friendWent(member.index());
                view.show(text("went", member.name()));
            }
        }
        for (Member member : next.members()) {
            if (!before.members().contains(member)) {
                view.friendCame(member.index());
                view.show(text("came", member.name()));
                RingtonePlayer.note("pling", 14);
            }
        }
    }

    void tick() {
        if (page == Page.FIND && ticks++ % TICKS_BETWEEN_ASKING == 0) {
            send(new PartyPackets.OpenParties(number, view.partyGame()));
        }
    }

    void close() {
        Parties.close(number, this);
        if (state != null) {
            leave();
            state = null;
        }
    }

    private void leave() {
        send(new PartyPackets.LeaveParty(number, self()));
    }

    // Its menu

    static Component text(String key, Object... values) {
        return Component.translatable("phonecraft.party." + key, values);
    }

    boolean isShown() {
        return page != null;
    }

    /** The button in the menu of the game that leads here. */
    Choice entry() {
        return new Choice(isOn() ? text("party", state.members().size(), MAX_PLAYERS) : text("title"), true, () -> {
            page = isOn() ? Page.PARTY : Page.FIND;
            ticks = 0;
        });
    }

    boolean back() {
        if (page == null) {
            return false;
        }
        page = page == Page.INVITE ? Page.PARTY : null;
        return true;
    }

    void hide() {
        page = null;
    }

    Component title() {
        return text(page == Page.INVITE ? "invite" : "title");
    }

    Component hint() {
        return switch (page) {
            case FIND -> text(parties == null ? "looking" : parties.isEmpty() ? "none" : "found");
            case PARTY -> isHost() ? text("own", state.members().size(), MAX_PLAYERS) : text("of", name(host()), state.members().size(), MAX_PLAYERS);
            case INVITE -> text(invitable().isEmpty() ? "nobody" : "invite_hint");
        };
    }

    /** The players on the server who are not here. */
    private List<Choice> invitable() {
        Minecraft minecraft = Minecraft.getInstance();
        ClientPacketListener connection = minecraft.getConnection();
        if (connection == null || minecraft.player == null || state == null) {
            return List.of();
        }
        return connection.getOnlinePlayers().stream().map(info -> info.getProfile())
                .filter(profile -> !profile.getId().equals(minecraft.player.getUUID())
                        && state.members().stream().noneMatch(member -> member.player().equals(profile.getId())))
                .sorted((a, b) -> a.getName().compareToIgnoreCase(b.getName())).limit(MAX_INVITABLE)
                .map(profile -> new Choice(Component.literal(profile.getName()), true, () -> {
                    send(new PartyPackets.InvitePlayer(number, profile.getId()));
                    view.show(text("invited", profile.getName()));
                })).toList();
    }

    List<Choice> choices() {
        List<Choice> choices = new ArrayList<>();
        switch (page) {
            case FIND -> {
                if (parties != null) {
                    for (PartyInfo party : parties) {
                        choices.add(new Choice(text(party.invited() ? "join_invited" : "join", party.host(), party.players(), MAX_PLAYERS), party.players() < MAX_PLAYERS,
                                () -> send(new PartyPackets.JoinParty(number, view.partyGame(), party.id()))));
                    }
                }
                choices.add(new Choice(text("start_open"), true, () -> send(new PartyPackets.StartParty(number, view.partyGame(), true))));
                choices.add(new Choice(text("start_closed"), true, () -> send(new PartyPackets.StartParty(number, view.partyGame(), false))));
            }
            case PARTY -> {
                choices.add(new Choice(text("play"), true, () -> {
                    page = null;
                    view.play();
                }));
                choices.add(new Choice(text("invite"), state.members().size() < MAX_PLAYERS, () -> page = Page.INVITE));
                for (Member member : state.members()) {
                    if (isHost() && member.index() != self()) {
                        choices.add(new Choice(text("send_away", member.name()), true, () -> send(new PartyPackets.LeaveParty(number, member.index()))));
                    }
                }
                choices.add(new Choice(text(isHost() && view.partyGame().needsHost ? "stop" : "leave"), true, this::leave));
            }
            case INVITE -> choices.addAll(invitable());
        }
        choices.add(new Choice(Component.translatable("phonecraft.game.back"), true, this::back));
        return choices;
    }
}
