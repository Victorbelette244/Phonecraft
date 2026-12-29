package com.phonecraft.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** Which cameras tell which players when someone walks by, and the last times that they did. */
public final class MotionAlerts extends SavedData {
    /** Older ones are dropped beyond this, for each player. */
    public static final int MAX_ALERTS = 30;
    public static final int MAX_WHO = 80;

    private static final String FILE = "phonecraft_motion_alerts";

    /** One time that a camera saw someone, in milliseconds of real time. The photo has the same id. There is none if the player was away. */
    public record Alert(UUID id, String camera, String who, long at, boolean photo) {
        static final Codec<Alert> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("id").forGetter(Alert::id),
                Codec.STRING.fieldOf("camera").forGetter(Alert::camera),
                Codec.STRING.fieldOf("who").forGetter(Alert::who),
                Codec.LONG.fieldOf("at").forGetter(Alert::at),
                Codec.BOOL.fieldOf("photo").forGetter(Alert::photo)
        ).apply(instance, Alert::new));
        public static final StreamCodec<ByteBuf, Alert> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Alert::id,
                ByteBufCodecs.stringUtf8(64), Alert::camera,
                ByteBufCodecs.stringUtf8(MAX_WHO), Alert::who,
                ByteBufCodecs.VAR_LONG, Alert::at,
                ByteBufCodecs.BOOL, Alert::photo,
                Alert::new);
    }

    /** Of one player. The alerts are in the order in which they came. */
    private static final class Inbox {
        static final Codec<Inbox> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.listOf().fieldOf("cameras").forGetter(inbox -> List.copyOf(inbox.cameras)),
                Alert.CODEC.listOf().fieldOf("alerts").forGetter(inbox -> inbox.alerts),
                Codec.INT.fieldOf("unseen").forGetter(inbox -> inbox.unseen)
        ).apply(instance, Inbox::new));

        final Set<UUID> cameras;
        final List<Alert> alerts;
        int unseen;

        Inbox(List<UUID> cameras, List<Alert> alerts, int unseen) {
            this.cameras = new HashSet<>(cameras);
            this.alerts = new ArrayList<>(alerts);
            this.unseen = unseen;
        }
    }

    private static final Codec<Map<UUID, Inbox>> CODEC = Codec.unboundedMap(UUIDUtil.STRING_CODEC, Inbox.CODEC);

    private final Map<UUID, Inbox> inboxes = new HashMap<>();

    public static MotionAlerts get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(MotionAlerts::new, MotionAlerts::load), FILE);
    }

    private Inbox inbox(UUID player) {
        return inboxes.computeIfAbsent(player, key -> new Inbox(List.of(), List.of(), 0));
    }

    public boolean isOn(UUID player, UUID camera) {
        return inbox(player).cameras.contains(camera);
    }

    public void set(UUID player, UUID camera, boolean on) {
        if (on ? inbox(player).cameras.add(camera) : inbox(player).cameras.remove(camera)) {
            setDirty();
        }
    }

    /** The cameras that tell someone, and whom. */
    public Map<UUID, List<UUID>> watched() {
        Map<UUID, List<UUID>> watched = new HashMap<>();
        inboxes.forEach((player, inbox) -> inbox.cameras.forEach(camera -> watched.computeIfAbsent(camera, key -> new ArrayList<>()).add(player)));
        return watched;
    }

    /** The newest first. */
    public List<Alert> alerts(UUID player) {
        return List.copyOf(inbox(player).alerts.reversed());
    }

    public int unseen(UUID player) {
        return inbox(player).unseen;
    }

    public void markSeen(UUID player) {
        if (inbox(player).unseen > 0) {
            inbox(player).unseen = 0;
            setDirty();
        }
    }

    /** Returns the photos of alerts that had to go. They may still be used elsewhere. */
    public List<UUID> add(UUID player, Alert alert) {
        Inbox inbox = inbox(player);
        inbox.alerts.add(alert);
        List<UUID> dropped = new ArrayList<>();
        while (inbox.alerts.size() > MAX_ALERTS) {
            Alert old = inbox.alerts.removeFirst();
            if (old.photo) {
                dropped.add(old.id);
            }
        }
        inbox.unseen = Math.min(inbox.unseen + 1, MAX_ALERTS);
        setDirty();
        return dropped;
    }

    /** Returns the photos that went with them. They may still be used elsewhere. */
    public List<UUID> clear(UUID player) {
        Inbox inbox = inbox(player);
        List<UUID> dropped = inbox.alerts.stream().filter(Alert::photo).map(Alert::id).toList();
        inbox.alerts.clear();
        inbox.unseen = 0;
        setDirty();
        return dropped;
    }

    public boolean hasPhoto(UUID player, UUID photo) {
        return inboxes.containsKey(player) && inboxes.get(player).alerts.stream().anyMatch(alert -> alert.photo && alert.id.equals(photo));
    }

    public boolean isPhotoUsed(UUID photo) {
        return inboxes.keySet().stream().anyMatch(player -> hasPhoto(player, photo));
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("players", CODEC.encodeStart(NbtOps.INSTANCE, inboxes).getOrThrow());
        return tag;
    }

    public static MotionAlerts load(CompoundTag tag, HolderLookup.Provider registries) {
        MotionAlerts alerts = new MotionAlerts();
        alerts.inboxes.putAll(CODEC.parse(NbtOps.INSTANCE, tag.get("players")).getOrThrow());
        return alerts;
    }
}
