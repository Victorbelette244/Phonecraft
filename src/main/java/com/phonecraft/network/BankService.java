package com.phonecraft.network;

import com.phonecraft.data.BankLedger;
import com.phonecraft.data.BankLedger.Result;
import com.phonecraft.data.Diamonds;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringUtil;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * The bank on the server. The money is real diamonds: they leave the inventory when they go in, and come back out.
 * Every move is written to disk at once, the account and, if it changes, the inventory. Otherwise a crash could bring back only
 * one of the two from the last time the world was saved, and the diamonds would be there twice.
 */
public final class BankService {
    private static final int TICKS_BETWEEN_MOVES = 5;

    private BankService() {}

    public static void onJoin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            BankLedger.get(player.server).register(player.getUUID(), player.getGameProfile().getName());
        }
    }

    static void use(ServerPlayer player, Packets.UseBank packet) {
        // Anyone could tap a television, and that would be with the money of the player whose game runs it.
        if (PhoneService.heldPhone(player, packet.number()).isEmpty()) {
            return;
        }
        if (packet.action() != Packets.UseBank.Action.OPEN && PhoneService.tooSoon(player, TICKS_BETWEEN_MOVES)) {
            PhoneService.notice(player, "phonecraft.notice.too_fast");
            sendAccount(player);
            return;
        }
        switch (packet.action()) {
            case OPEN -> {}
            case DEPOSIT -> deposit(player, packet.amount());
            case WITHDRAW -> withdraw(player, packet.amount());
            case SEND -> pay(player, packet);
        }
        sendAccount(player);
    }

    static void save(ServerPlayer player) {
        player.server.overworld().getDataStorage().save();
    }

    private static void deposit(ServerPlayer player, int amount) {
        BankLedger ledger = BankLedger.get(player.server);
        if (amount > BankLedger.MAX_BALANCE - ledger.balance(player.getUUID())) {
            PhoneService.notice(player, "phonecraft.notice.bank_full");
        } else if (!Diamonds.take(player.getInventory(), amount)) {
            PhoneService.notice(player, "phonecraft.notice.bank_too_little");
        } else {
            ledger.deposit(player.getUUID(), amount);
            player.server.getPlayerList().saveAll();
            save(player);
            PhoneService.notice(player, "phonecraft.notice.bank_deposited");
        }
    }

    private static void withdraw(ServerPlayer player, int amount) {
        int fits = Math.min(amount, Diamonds.room(player.getInventory()));
        if (fits <= 0) {
            PhoneService.notice(player, "phonecraft.notice.bank_no_room");
        } else if (BankLedger.get(player.server).withdraw(player.getUUID(), fits) != Result.DONE) {
            PhoneService.notice(player, "phonecraft.notice.bank_too_little");
        } else {
            save(player); // Before they are in the inventory: a crash in between must not leave more diamonds than before.
            Diamonds.give(player.getInventory(), fits);
            player.server.getPlayerList().saveAll();
            PhoneService.notice(player, fits < amount ? "phonecraft.notice.bank_partly" : "phonecraft.notice.bank_withdrawn");
        }
    }

    private static void pay(ServerPlayer player, Packets.UseBank packet) {
        BankLedger ledger = BankLedger.get(player.server);
        UUID to = ledger.find(packet.name()).orElse(player.getUUID());
        String note = StringUtil.filterText(packet.note()).strip();
        Result result = ledger.send(player.getUUID(), to, packet.amount(), note);
        PhoneService.notice(player, switch (result) {
            case DONE -> "phonecraft.notice.bank_sent";
            case TOO_LITTLE -> "phonecraft.notice.bank_too_little";
            case TOO_MUCH -> "phonecraft.notice.bank_full";
            case NOBODY -> "phonecraft.notice.bank_nobody";
        });
        if (result == Result.DONE) {
            save(player);
            announce(player, to, packet.amount(), note);
        }
    }

    /** Tells a player who is here that someone paid them. */
    static void announce(ServerPlayer payer, UUID to, int amount, String note) {
        ServerPlayer payee = payer.server.getPlayerList().getPlayer(to);
        if (payee != null) {
            sendAccount(payee);
            PhoneService.send(payee, new Packets.Paid(payer.getGameProfile().getName(), amount, note));
        }
    }

    static void sendAccount(ServerPlayer player) {
        BankLedger ledger = BankLedger.get(player.server);
        List<Packets.Payee> people = ledger.others(player.getUUID()).entrySet().stream()
                .map(entry -> new Packets.Payee(entry.getValue(), player.server.getPlayerList().getPlayer(entry.getKey()) != null))
                .sorted(Comparator.comparing(Packets.Payee::online).reversed().thenComparing(Packets.Payee::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
        PhoneService.send(player, new Packets.BankAccount(ledger.balance(player.getUUID()), ledger.entries(player.getUUID()), people));
    }
}
