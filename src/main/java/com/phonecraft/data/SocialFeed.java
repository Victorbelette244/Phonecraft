package com.phonecraft.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** The photos that players of this server posted, with their likes and comments. */
public final class SocialFeed extends SavedData {
    public static final int MAX_POSTS = 100;
    /** The oldest comments of a post are dropped beyond this. */
    public static final int MAX_COMMENTS = 50;

    private static final String FILE = "phonecraft_social";

    private record Entry(Post post, Set<UUID> likes, List<Comment> comments) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Post.CODEC.fieldOf("post").forGetter(Entry::post),
                UUIDUtil.CODEC.listOf().fieldOf("likes").forGetter(entry -> List.copyOf(entry.likes)),
                Comment.CODEC.listOf().fieldOf("comments").forGetter(Entry::comments)
        ).apply(instance, (post, likes, comments) -> new Entry(post, new HashSet<>(likes), new ArrayList<>(comments))));
    }

    private static final Codec<List<Entry>> ENTRIES_CODEC = Entry.CODEC.listOf();

    /** The oldest first. */
    private final List<Entry> entries = new ArrayList<>();

    public static SocialFeed get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(SocialFeed::new, SocialFeed::load), FILE);
    }

    /** The newest first. */
    public List<Post> posts() {
        return entries.reversed().stream().map(Entry::post).toList();
    }

    public Optional<Post> post(UUID id) {
        return entry(id).map(Entry::post);
    }

    private Optional<Entry> entry(UUID id) {
        return entries.stream().filter(entry -> entry.post.id().equals(id)).findFirst();
    }

    /** Adds a post, and returns the one that had to make room for it. */
    public Optional<Post> add(Post post) {
        entries.add(new Entry(post, new HashSet<>(), new ArrayList<>()));
        setDirty();
        return entries.size() > MAX_POSTS ? Optional.of(entries.removeFirst().post) : Optional.empty();
    }

    public void remove(UUID id) {
        if (entries.removeIf(entry -> entry.post.id().equals(id))) {
            setDirty();
        }
    }

    /** Likes a post, or takes the like back. */
    public void toggleLike(UUID id, UUID player) {
        entry(id).ifPresent(entry -> {
            if (!entry.likes.remove(player)) {
                entry.likes.add(player);
            }
            setDirty();
        });
    }

    public int likes(UUID id) {
        return entry(id).map(entry -> entry.likes.size()).orElse(0);
    }

    public boolean isLiked(UUID id, UUID player) {
        return entry(id).filter(entry -> entry.likes.contains(player)).isPresent();
    }

    public void comment(UUID id, Comment comment) {
        entry(id).ifPresent(entry -> {
            entry.comments.add(comment);
            if (entry.comments.size() > MAX_COMMENTS) {
                entry.comments.removeFirst();
            }
            setDirty();
        });
    }

    /** The oldest first. */
    public List<Comment> comments(UUID id) {
        return entry(id).map(entry -> List.copyOf(entry.comments)).orElse(List.of());
    }

    public boolean isPhotoUsed(UUID photo) {
        return entries.stream().anyMatch(entry -> entry.post.photo().equals(photo));
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("posts", ENTRIES_CODEC.encodeStart(NbtOps.INSTANCE, entries).getOrThrow());
        return tag;
    }

    public static SocialFeed load(CompoundTag tag, HolderLookup.Provider registries) {
        SocialFeed feed = new SocialFeed();
        feed.entries.addAll(ENTRIES_CODEC.parse(NbtOps.INSTANCE, tag.get("posts")).getOrThrow());
        return feed;
    }
}
