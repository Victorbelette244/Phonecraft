package com.phonecraft.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** What is stored on every phone: conversations, contact names and the list of photos. Everything is keyed by number. */
public final class PhoneStorage extends SavedData {
    public static final int MAX_NAME = 24;
    public static final int MAX_PHOTOS = 60;
    public static final int MAX_APPS = 20;
    /** Older texts of a conversation are dropped beyond this. */
    public static final int MAX_MESSAGES = 100;

    private static final String FILE = "phonecraft_storage";

    /**
     * Contacts map a number to a name. Unread has an entry for every conversation of this phone, zero once read.
     * Saves map the name of an app to the values it stored.
     */
    private record Contents(Map<String, String> contacts, Map<String, Integer> unread, List<UUID> photos,
            List<AppInfo> apps, Map<String, Map<String, String>> saves) {
        static final Codec<Contents> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.unboundedMap(Codec.STRING, Codec.STRING).fieldOf("contacts").forGetter(Contents::contacts),
                Codec.unboundedMap(Codec.STRING, Codec.INT).fieldOf("unread").forGetter(Contents::unread),
                UUIDUtil.CODEC.listOf().fieldOf("photos").forGetter(Contents::photos),
                AppInfo.CODEC.listOf().optionalFieldOf("apps", List.of()).forGetter(Contents::apps),
                Codec.unboundedMap(Codec.STRING, Codec.unboundedMap(Codec.STRING, Codec.STRING))
                        .optionalFieldOf("saves", Map.of()).forGetter(Contents::saves)
        ).apply(instance, (contacts, unread, photos, apps, saves) -> new Contents(new HashMap<>(contacts),
                new HashMap<>(unread), new ArrayList<>(photos), new ArrayList<>(apps), new HashMap<>(saves))));

        Contents() {
            this(new HashMap<>(), new HashMap<>(), new ArrayList<>(), new ArrayList<>(), new HashMap<>());
        }
    }

    private static final Codec<Map<String, Contents>> PHONES_CODEC = Codec.unboundedMap(Codec.STRING, Contents.CODEC);
    private static final Codec<Map<String, List<PhoneMessage>>> THREADS_CODEC =
            Codec.unboundedMap(Codec.STRING, PhoneMessage.CODEC.listOf());
    private static final Codec<Map<String, Group>> GROUPS_CODEC = Codec.unboundedMap(Codec.STRING, Group.CODEC);
    private static final Codec<Map<String, UUID>> WALLPAPERS_CODEC = Codec.unboundedMap(Codec.STRING, UUIDUtil.CODEC);

    private final Map<String, Contents> phones = new HashMap<>();
    /** The conversations by {@link #threadKey}. */
    private final Map<String, List<PhoneMessage>> threads = new HashMap<>();
    private final Map<String, Group> groups = new HashMap<>();
    /** The photo that each phone has as its wallpaper, if it is one. */
    private final Map<String, UUID> wallpapers = new HashMap<>();
    private int groupsMade;

    public static PhoneStorage get(MinecraftServer server) {
        return server.overworld().getDataStorage()
                .computeIfAbsent(new Factory<>(PhoneStorage::new, PhoneStorage::load), FILE);
    }

    // Messages

    /** Stores a text for everyone in the conversation. Returns the files of texts that had to go. Their photos may still be used elsewhere. */
    public List<UUID> addMessage(String to, PhoneMessage message) {
        List<PhoneMessage> thread = threads.computeIfAbsent(threadKey(message.from(), to), key -> new ArrayList<>());
        thread.add(message);
        if (Group.isId(to)) {
            for (String member : group(to).map(Group::numbers).orElse(List.of())) {
                contents(member).unread().merge(to, member.equals(message.from()) || message.event().isPresent() ? 0 : 1, Integer::sum);
            }
        } else {
            contents(message.from()).unread().putIfAbsent(to, 0);
            contents(to).unread().merge(message.from(), 1, Integer::sum);
        }
        List<UUID> dropped = new ArrayList<>();
        while (thread.size() > MAX_MESSAGES) {
            thread.removeFirst().files().forEach(dropped::add);
        }
        setDirty();
        return dropped;
    }

    /** The texts that this phone can see of a conversation: in a group, only those since it joined. */
    public List<PhoneMessage> thread(String number, String peer) {
        List<PhoneMessage> thread = threads.getOrDefault(threadKey(number, peer), List.of());
        if (Group.isId(peer)) {
            long since = group(peer).flatMap(group -> group.member(number)).map(Group.Member::since).orElse(Long.MAX_VALUE);
            return thread.stream().filter(message -> message.sentAt() >= since).toList();
        }
        return List.copyOf(thread);
    }

    /** Whether a voice message is in one of the conversations that this phone can see. */
    public boolean canHear(String number, UUID voice) {
        return contents(number).unread().keySet().stream().flatMap(peer -> thread(number, peer).stream())
                .anyMatch(message -> message.voice().filter(note -> note.id().equals(voice)).isPresent());
    }

    public void markRead(String number, String peer) {
        if (contents(number).unread().getOrDefault(peer, 0) > 0) {
            contents(number).unread().put(peer, 0);
            setDirty();
        }
    }

    /** This phone's conversations, the most recent first. */
    public List<Conversation> conversations(String number) {
        Contents contents = contents(number);
        List<Conversation> list = new ArrayList<>();
        contents.unread().forEach((peer, unread) -> {
            List<PhoneMessage> thread = thread(number, peer);
            if (!thread.isEmpty()) {
                list.add(new Conversation(peer, contactName(number, peer), unread, thread.getLast()));
            }
        });
        list.sort(Comparator.comparingLong((Conversation conversation) -> conversation.last().sentAt()).reversed());
        return list;
    }

    // Groups

    public Optional<Group> group(String id) {
        return Optional.ofNullable(groups.get(id));
    }

    /** Returns the id of a new group, which stands for the other number of a conversation. */
    public String createGroup(String name, List<String> numbers, long now) {
        String id = Group.id(++groupsMade);
        groups.put(id, new Group(name, numbers.stream().map(number -> new Group.Member(number, now)).toList()));
        setDirty();
        return id;
    }

    public void renameGroup(String id, String name) {
        groups.computeIfPresent(id, (key, group) -> group.named(name));
        setDirty();
    }

    public void addMember(String id, String number, long now) {
        groups.computeIfPresent(id, (key, group) -> group.with(number, now));
        setDirty();
    }

    /** Returns the files of a group that nobody is in any more. Its photos may still be used elsewhere. */
    public List<UUID> removeMember(String id, String number) {
        groups.computeIfPresent(id, (key, group) -> group.without(number));
        contents(number).unread().remove(id);
        setDirty();
        if (group(id).filter(group -> group.members().isEmpty()).isEmpty()) {
            return List.of();
        }
        groups.remove(id);
        List<PhoneMessage> thread = threads.remove(id);
        return thread == null ? List.of() : thread.stream().flatMap(PhoneMessage::files).toList();
    }

    // Contacts

    /** Every number with a name on this phone. */
    public Map<String, String> contacts(String number) {
        return Map.copyOf(contents(number).contacts());
    }

    /** What this phone calls a number or a group, empty if it has no name. */
    public String contactName(String number, String peer) {
        if (Group.isId(peer)) {
            return group(peer).map(Group::name).orElse("");
        }
        return contents(number).contacts().getOrDefault(peer, "");
    }

    /** An empty name removes the contact. */
    public void setContact(String number, String peer, String name) {
        if (name.isBlank()) {
            contents(number).contacts().remove(peer);
        } else {
            contents(number).contacts().put(peer, name.strip());
        }
        setDirty();
    }

    // Photos

    /** This phone's gallery, the newest first. */
    public List<UUID> photos(String number) {
        return List.copyOf(contents(number).photos().reversed());
    }

    /** Returns false when the phone is full. Adding a photo that is already there does nothing. */
    public boolean addPhoto(String number, UUID photo) {
        List<UUID> photos = contents(number).photos();
        if (photos.contains(photo)) {
            return true;
        }
        if (photos.size() >= MAX_PHOTOS) {
            return false;
        }
        photos.add(photo);
        setDirty();
        return true;
    }

    public void removePhoto(String number, UUID photo) {
        if (contents(number).photos().remove(photo)) {
            setDirty();
        }
    }

    /** Whether this phone may see the photo: it is in its gallery or in one of its conversations. */
    public boolean canSee(String number, UUID photo) {
        Contents contents = contents(number);
        return contents.photos().contains(photo)
                || contents.unread().keySet().stream().anyMatch(peer -> contains(thread(number, peer), photo));
    }

    public Optional<UUID> wallpaper(String number) {
        return Optional.ofNullable(wallpapers.get(number));
    }

    public void setWallpaper(String number, Optional<UUID> photo) {
        photo.ifPresentOrElse(value -> wallpapers.put(number, value), () -> wallpapers.remove(number));
        setDirty();
    }

    public boolean isWallpaper(UUID photo) {
        return wallpapers.containsValue(photo);
    }

    /** Whether the photo is in any gallery or conversation, or a wallpaper. */
    public boolean isPhotoUsed(UUID photo) {
        return isWallpaper(photo) || phones.values().stream().anyMatch(contents -> contents.photos().contains(photo))
                || threads.values().stream().anyMatch(thread -> contains(thread, photo));
    }

    private static boolean contains(List<PhoneMessage> thread, UUID photo) {
        return thread.stream().anyMatch(message -> message.photo().equals(Optional.of(photo)));
    }

    // Apps

    public List<AppInfo> apps(String number) {
        return List.copyOf(contents(number).apps());
    }

    /** Installs an app, replacing the one with the same name. Returns false when the phone is full. */
    public boolean installApp(String number, AppInfo app) {
        List<AppInfo> apps = contents(number).apps();
        for (int i = 0; i < apps.size(); i++) {
            if (apps.get(i).name().equals(app.name())) {
                apps.set(i, app);
                setDirty();
                return true;
            }
        }
        if (apps.size() >= MAX_APPS) {
            return false;
        }
        apps.add(app);
        setDirty();
        return true;
    }

    /** Gives every phone that has this app from the store the given version of it. */
    public void updateApps(UUID listing, AppInfo app) {
        for (Contents contents : phones.values()) {
            List<AppInfo> apps = contents.apps();
            for (int i = 0; i < apps.size(); i++) {
                AppInfo old = apps.get(i);
                if (old.listing().equals(Optional.of(listing)) && old.name().equals(app.name()) && !old.equals(app)) {
                    apps.set(i, app);
                    setDirty();
                }
            }
        }
    }

    /** Removes an app and everything it stored. */
    public void removeApp(String number, String name) {
        if (contents(number).apps().removeIf(app -> app.name().equals(name))) {
            contents(number).saves().remove(name);
            setDirty();
        }
    }

    public Optional<AppInfo> app(String number, String name) {
        return contents(number).apps().stream().filter(app -> app.name().equals(name)).findFirst();
    }

    public boolean isAppUsed(String hash) {
        return phones.values().stream().anyMatch(contents -> contents.apps().stream().anyMatch(app -> app.hash().equals(hash)));
    }

    public Map<String, String> appSave(String number, String name) {
        return contents(number).saves().getOrDefault(name, Map.of());
    }

    public void setAppSave(String number, String name, Map<String, String> values) {
        if (app(number, name).isPresent()) {
            contents(number).saves().put(name, Map.copyOf(values));
            setDirty();
        }
    }

    // Saving

    private Contents contents(String number) {
        return phones.computeIfAbsent(number, key -> new Contents());
    }

    /** The two numbers in order, or the id of the group. */
    private static String threadKey(String a, String b) {
        if (Group.isId(b)) {
            return b;
        }
        return a.compareTo(b) < 0 ? a + "|" + b : b + "|" + a;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("phones", PHONES_CODEC.encodeStart(NbtOps.INSTANCE, phones).getOrThrow());
        tag.put("threads", THREADS_CODEC.encodeStart(NbtOps.INSTANCE, threads).getOrThrow());
        tag.put("groups", GROUPS_CODEC.encodeStart(NbtOps.INSTANCE, groups).getOrThrow());
        tag.putInt("groups_made", groupsMade);
        tag.put("wallpapers", WALLPAPERS_CODEC.encodeStart(NbtOps.INSTANCE, wallpapers).getOrThrow());
        return tag;
    }

    public static PhoneStorage load(CompoundTag tag, HolderLookup.Provider registries) {
        PhoneStorage storage = new PhoneStorage();
        storage.phones.putAll(PHONES_CODEC.parse(NbtOps.INSTANCE, tag.get("phones")).getOrThrow());
        THREADS_CODEC.parse(NbtOps.INSTANCE, tag.get("threads")).getOrThrow()
                .forEach((key, messages) -> storage.threads.put(key, new ArrayList<>(messages)));
        if (tag.contains("groups")) { // Worlds from before there were groups have none.
            storage.groups.putAll(GROUPS_CODEC.parse(NbtOps.INSTANCE, tag.get("groups")).getOrThrow());
            storage.groupsMade = tag.getInt("groups_made");
        }
        if (tag.contains("wallpapers")) { // Added in 0.17.0.
            storage.wallpapers.putAll(WALLPAPERS_CODEC.parse(NbtOps.INSTANCE, tag.get("wallpapers")).getOrThrow());
        }
        return storage;
    }
}
