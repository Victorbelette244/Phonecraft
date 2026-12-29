package com.phonecraft.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ByIdMap;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.saveddata.SavedData;

/** How many diamonds each player has in the bank. An account belongs to a player, so it survives losing a phone. */
public final class BankLedger extends SavedData {
    /** Low enough that two of them still fit in a number. */
    public static final int MAX_BALANCE = 1_000_000_000;
    public static final int MAX_ENTRIES = 50;
    public static final int MAX_NOTE = 30;

    private static final String FILE = "phonecraft_bank";

    public enum Kind implements StringRepresentable {
        DEPOSITED("deposited"), WITHDRAWN("withdrawn"), SENT("sent"), RECEIVED("received");

        static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);
        static final StreamCodec<ByteBuf, Kind> STREAM_CODEC =
                ByteBufCodecs.idMapper(ByIdMap.continuous(Kind::ordinal, values(), ByIdMap.OutOfBoundsStrategy.ZERO), Kind::ordinal);

        private final String name;

        Kind(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    /** Something that changed an account. The name is that of the other player, if there is one, and the time is real. */
    public record Entry(Kind kind, int amount, String name, String note, long at) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Kind.CODEC.fieldOf("kind").forGetter(Entry::kind),
                Codec.INT.fieldOf("amount").forGetter(Entry::amount),
                Codec.STRING.fieldOf("name").forGetter(Entry::name),
                Codec.STRING.fieldOf("note").forGetter(Entry::note),
                Codec.LONG.fieldOf("at").forGetter(Entry::at)
        ).apply(instance, Entry::new));
        public static final StreamCodec<ByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
                Kind.STREAM_CODEC, Entry::kind,
                ByteBufCodecs.VAR_INT, Entry::amount,
                ByteBufCodecs.STRING_UTF8, Entry::name,
                ByteBufCodecs.STRING_UTF8, Entry::note,
                ByteBufCodecs.VAR_LONG, Entry::at,
                Entry::new);
    }

    public enum Result { DONE, TOO_LITTLE, TOO_MUCH, NOBODY }

    private static final class Account {
        static final Codec<Account> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.fieldOf("name").forGetter(account -> account.name),
                Codec.INT.fieldOf("balance").forGetter(account -> account.balance),
                Entry.CODEC.listOf().fieldOf("entries").forGetter(account -> account.entries)
        ).apply(instance, Account::new));

        String name;
        int balance;
        /** The newest first. */
        final List<Entry> entries;

        Account(String name, int balance, List<Entry> entries) {
            this.name = name;
            this.balance = balance;
            this.entries = new ArrayList<>(entries);
        }

        void change(Kind kind, int amount, String other, String note) {
            balance += kind == Kind.DEPOSITED || kind == Kind.RECEIVED ? amount : -amount;
            entries.addFirst(new Entry(kind, amount, other, note, System.currentTimeMillis()));
            if (entries.size() > MAX_ENTRIES) {
                entries.removeLast();
            }
        }
    }

    private static final Codec<Map<UUID, Account>> ACCOUNTS_CODEC = Codec.unboundedMap(UUIDUtil.STRING_CODEC, Account.CODEC);

    private final Map<UUID, Account> accounts = new HashMap<>();

    public static BankLedger get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(BankLedger::new, BankLedger::load), FILE);
    }

    /** Gives a player an account, or updates the name on it. Others can pay them from then on. */
    public void register(UUID player, String name) {
        Account account = accounts.get(player);
        if (account != null && account.name.equals(name)) {
            return;
        }
        // Someone who gave up this name must not get what is meant for the player who has it now.
        accounts.values().stream().filter(other -> other.name.equalsIgnoreCase(name)).forEach(other -> other.name = "");
        if (account == null) {
            accounts.put(player, new Account(name, 0, List.of()));
        } else {
            account.name = name;
        }
        setDirty();
    }

    public int balance(UUID player) {
        Account account = accounts.get(player);
        return account == null ? 0 : account.balance;
    }

    /** The newest first. */
    public List<Entry> entries(UUID player) {
        Account account = accounts.get(player);
        return account == null ? List.of() : List.copyOf(account.entries);
    }

    public Optional<UUID> find(String name) {
        return name.isEmpty() ? Optional.empty() : accounts.entrySet().stream()
                .filter(entry -> entry.getValue().name.equalsIgnoreCase(name)).map(Map.Entry::getKey).findFirst();
    }

    /** The names of everyone that a player can pay. */
    public Map<UUID, String> others(UUID player) {
        Map<UUID, String> names = new HashMap<>();
        accounts.forEach((id, account) -> {
            if (!id.equals(player) && !account.name.isEmpty()) {
                names.put(id, account.name);
            }
        });
        return names;
    }

    public Result deposit(UUID player, int amount) {
        Account account = accounts.get(player);
        if (account == null) {
            return Result.NOBODY;
        }
        if (amount <= 0) {
            return Result.TOO_LITTLE;
        }
        if (amount > MAX_BALANCE - account.balance) {
            return Result.TOO_MUCH;
        }
        account.change(Kind.DEPOSITED, amount, "", "");
        setDirty();
        return Result.DONE;
    }

    public Result withdraw(UUID player, int amount) {
        Account account = accounts.get(player);
        if (account == null) {
            return Result.NOBODY;
        }
        if (amount <= 0 || amount > account.balance) {
            return Result.TOO_LITTLE;
        }
        account.change(Kind.WITHDRAWN, amount, "", "");
        setDirty();
        return Result.DONE;
    }

    public Result send(UUID from, UUID to, int amount, String note) {
        Account payer = accounts.get(from);
        Account payee = accounts.get(to);
        if (payer == null || payee == null || payer == payee) {
            return Result.NOBODY;
        }
        if (amount <= 0 || amount > payer.balance) {
            return Result.TOO_LITTLE;
        }
        if (amount > MAX_BALANCE - payee.balance) {
            return Result.TOO_MUCH;
        }
        payer.change(Kind.SENT, amount, payee.name, note);
        payee.change(Kind.RECEIVED, amount, payer.name, note);
        setDirty();
        return Result.DONE;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("accounts", ACCOUNTS_CODEC.encodeStart(NbtOps.INSTANCE, accounts).getOrThrow());
        return tag;
    }

    public static BankLedger load(CompoundTag tag, HolderLookup.Provider registries) {
        BankLedger ledger = new BankLedger();
        ledger.accounts.putAll(ACCOUNTS_CODEC.parse(NbtOps.INSTANCE, tag.get("accounts")).getOrThrow());
        return ledger;
    }
}
