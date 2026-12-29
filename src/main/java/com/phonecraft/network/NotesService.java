package com.phonecraft.network;

import com.phonecraft.PhoneItem;
import com.phonecraft.data.NoteBook;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;

/**
 * Notes on the server. They belong to a player. On a phone that is whoever holds it. A television shows the notes of the
 * player who opened them there, and only that player can change them.
 */
public final class NotesService {
    private NotesService() {}

    /** The player whose notes a device shows, or null if it shows none. */
    private static UUID owner(ServerPlayer player, String number) {
        return PhoneService.heldPhone(player, number).isEmpty() ? TvService.notesOwner(number) : player.getUUID();
    }

    /** The player who just did something on a device, or null if nobody did. */
    private static UUID user(ServerPlayer player, String number, boolean byOther) {
        return byOther && PhoneService.heldPhone(player, number).isEmpty() ? TvService.lastUser(number) : player.getUUID();
    }

    static void open(ServerPlayer player, Packets.OpenNotes packet) {
        TvService.setNotesOwner(packet.number(), user(player, packet.number(), packet.byOther()));
        send(player, packet.number());
    }

    /** The device already shows what it saves, so it only hears back when that was refused. */
    static void save(ServerPlayer player, Packets.SaveNote packet) {
        String number = packet.number();
        UUID user = user(player, number, packet.byOther());
        if (user == null || !user.equals(owner(player, number))) {
            PhoneService.notice(player, "phonecraft.notice.not_your_notes");
            send(player, number);
            return;
        }
        NoteBook.Note note = new NoteBook.Note(packet.note(), packet.text(), System.currentTimeMillis());
        if (!NoteBook.get(player.server).save(user, note)) {
            PhoneService.notice(player, "phonecraft.notice.notes_full");
            send(player, number);
            return;
        }
        ServerPlayer owner = player.server.getPlayerList().getPlayer(user);
        for (InteractionHand hand : InteractionHand.values()) {
            PhoneItem.number(owner.getItemInHand(hand)).ifPresent(other -> sendChange(owner, other, number, note));
        }
        TvService.hostsShowingNotes(user).forEach((other, host) ->
                sendChange(player.server.getPlayerList().getPlayer(host), other, number, note));
    }

    private static void sendChange(ServerPlayer player, String number, String savedOn, NoteBook.Note note) {
        if (player != null && !number.equals(savedOn)) {
            PhoneService.send(player, new Packets.NoteChanged(number, note));
        }
    }

    static void send(ServerPlayer player, String number) {
        UUID id = owner(player, number);
        ServerPlayer owner = id == null ? null : player.server.getPlayerList().getPlayer(id);
        PhoneService.send(player, owner == null ? new Packets.Notes(number, "", false, List.of())
                : new Packets.Notes(number, owner.getGameProfile().getName(), owner == player, NoteBook.get(player.server).notes(id)));
    }
}
