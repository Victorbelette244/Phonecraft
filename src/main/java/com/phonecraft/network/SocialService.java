package com.phonecraft.network;

import com.phonecraft.data.Comment;
import com.phonecraft.data.Post;
import com.phonecraft.data.SocialFeed;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringUtil;

/** The social app on the server: players post photos from their phone, and like and comment on those of others. */
public final class SocialService {
    private static final int OPERATOR = 2;
    private static final int TICKS_BETWEEN_POSTS = 20;
    private static final int TICKS_BETWEEN_COMMENTS = 5;

    private SocialService() {}

    static void openFeed(ServerPlayer player, Packets.OpenFeed packet) {
        sendFeed(player);
    }

    private static void sendFeed(ServerPlayer player) {
        SocialFeed feed = SocialFeed.get(player.server);
        PhoneService.send(player, new Packets.Feed(feed.posts().stream().map(post -> new Packets.FeedPost(post,
                feed.likes(post.id()), feed.isLiked(post.id(), player.getUUID()), feed.comments(post.id()).size())).toList()));
    }

    static void openComments(ServerPlayer player, Packets.OpenComments packet) {
        sendComments(player, packet.post());
    }

    private static void sendComments(ServerPlayer player, UUID post) {
        PhoneService.send(player, new Packets.Comments(post, SocialFeed.get(player.server).comments(post)));
    }

    static void createPost(ServerPlayer player, Packets.CreatePost packet) {
        if (!LibraryService.canSee(player, packet.number(), packet.photo())) {
            return;
        }
        if (PhoneService.tooSoon(player, TICKS_BETWEEN_POSTS)) {
            PhoneService.notice(player, "phonecraft.notice.too_fast");
            return;
        }
        Post post = new Post(UUID.randomUUID(), player.getUUID(), player.getGameProfile().getName(), packet.photo(),
                StringUtil.filterText(packet.caption()).strip(), player.server.overworld().getDayTime());
        SocialFeed.get(player.server).add(post)
                .ifPresent(old -> PhoneService.deletePhotoIfUnused(player.server, old.photo()));
        PhoneService.notice(player, "phonecraft.notice.posted");
        sendFeed(player);
    }

    static void likePost(ServerPlayer player, Packets.LikePost packet) {
        SocialFeed.get(player.server).toggleLike(packet.post(), player.getUUID());
        sendFeed(player);
    }

    static void writeComment(ServerPlayer player, Packets.WriteComment packet) {
        String text = StringUtil.filterText(packet.text()).strip();
        if (text.isEmpty()) {
            return;
        }
        if (PhoneService.tooSoon(player, TICKS_BETWEEN_COMMENTS)) {
            PhoneService.notice(player, "phonecraft.notice.too_fast");
            return;
        }
        SocialFeed.get(player.server).comment(packet.post(), new Comment(player.getGameProfile().getName(), text));
        sendComments(player, packet.post());
        sendFeed(player);
    }

    static void deletePost(ServerPlayer player, Packets.DeletePost packet) {
        SocialFeed feed = SocialFeed.get(player.server);
        feed.post(packet.post()).filter(post -> canRemove(player.getUUID(), player.hasPermissions(OPERATOR), post))
                .ifPresent(post -> {
                    feed.remove(post.id());
                    PhoneService.deletePhotoIfUnused(player.server, post.photo());
                });
        sendFeed(player);
    }

    /** Players remove their own posts, and operators any. */
    public static boolean canRemove(UUID player, boolean operator, Post post) {
        return operator || post.owner().equals(player);
    }
}
