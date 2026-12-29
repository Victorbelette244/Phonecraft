package com.phonecraft.data;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.saveddata.SavedData;

/** Every number ever given to a phone, saved with the world so that no two phones are given the same one. */
public final class PhoneDirectory extends SavedData {
    private static final String FILE = "phonecraft_directory";

    private final Set<String> numbers = new HashSet<>();
    private final RandomSource random = RandomSource.create();

    public static PhoneDirectory get(MinecraftServer server) {
        return server.overworld().getDataStorage()
                .computeIfAbsent(new Factory<>(PhoneDirectory::new, PhoneDirectory::load), FILE);
    }

    /** Reserves and returns an unused seven digit number. */
    public String issueNumber() {
        String number;
        do {
            number = Integer.toString(2_000_000 + random.nextInt(8_000_000));
        } while (!numbers.add(number));
        setDirty();
        return number;
    }

    public boolean isIssued(String number) {
        return numbers.contains(number);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        numbers.forEach(number -> list.add(StringTag.valueOf(number)));
        tag.put("numbers", list);
        return tag;
    }

    public static PhoneDirectory load(CompoundTag tag, HolderLookup.Provider registries) {
        PhoneDirectory directory = new PhoneDirectory();
        for (Tag number : tag.getList("numbers", Tag.TAG_STRING)) {
            directory.numbers.add(number.getAsString());
        }
        return directory;
    }
}
