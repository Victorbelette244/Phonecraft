package com.phonecraft.client.app.lua;

import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.Device;
import com.phonecraft.data.BankLedger;
import com.phonecraft.data.Diamonds;
import com.phonecraft.lua.LuaApp;
import com.phonecraft.network.Packets;
import com.phonecraft.network.StoreService;
import java.util.Locale;
import net.minecraft.client.Minecraft;

/** Lets the Bank app that comes with the mod use the player's account. */
final class PhoneBank implements LuaApp.Bank {
    private static final long MILLIS_PER_MINUTE = 60_000;

    private Packets.BankAccount shown;
    private LuaApp.Account account;

    private PhoneBank() {}

    /**
     * Null for every other app, because an app from another player could send them everything. Null also on a television,
     * where anyone who walks by could tap.
     */
    static PhoneBank forApp(String source) {
        return Device.current().isTv() || !source.equals(StoreService.BANK_SOURCE) ? null : new PhoneBank();
    }

    @Override
    public LuaApp.Account account() {
        Packets.BankAccount latest = ClientPhone.bankAccount();
        if (latest != shown) {
            shown = latest;
            account = latest == null ? null : convert(latest);
        }
        return account;
    }

    private static LuaApp.Account convert(Packets.BankAccount packet) {
        long now = System.currentTimeMillis();
        return new LuaApp.Account(packet.balance(),
                packet.entries().stream().map(entry -> new LuaApp.Payment(entry.kind().name().toLowerCase(Locale.ROOT), entry.amount(),
                        entry.name(), entry.note(), (int) Math.clamp((now - entry.at()) / MILLIS_PER_MINUTE, 0, Integer.MAX_VALUE))).toList(),
                packet.people().stream().map(payee -> new LuaApp.Payee(payee.name(), payee.online())).toList());
    }

    @Override
    public int diamonds() {
        return Diamonds.count(Minecraft.getInstance().player.getInventory());
    }

    @Override
    public void open() {
        use(Packets.UseBank.Action.OPEN, 0, "", "");
    }

    @Override
    public void deposit(int amount) {
        use(Packets.UseBank.Action.DEPOSIT, amount, "", "");
    }

    @Override
    public void withdraw(int amount) {
        use(Packets.UseBank.Action.WITHDRAW, amount, "", "");
    }

    @Override
    public void send(String name, int amount, String note) {
        use(Packets.UseBank.Action.SEND, amount, name, note);
    }

    private static void use(Packets.UseBank.Action action, int amount, String name, String note) {
        String shortNote = note.length() > BankLedger.MAX_NOTE ? note.substring(0, BankLedger.MAX_NOTE) : note;
        ClientPhone.send(number -> new Packets.UseBank(number, action, amount, name, shortNote));
    }
}
