package com.phonecraft.gametest;

import com.phonecraft.PhoneCraft;
import com.phonecraft.client.app.browser.WebAddress;
import com.phonecraft.data.Comment;
import com.phonecraft.data.Post;
import com.phonecraft.data.SocialFeed;
import com.phonecraft.network.SocialService;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(PhoneCraft.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SocialTests {
    private SocialTests() {}

    private static Post post(UUID owner, String caption) {
        return new Post(UUID.randomUUID(), owner, "Alex", UUID.randomUUID(), caption, 5);
    }

    @GameTest(template = "empty")
    public static void postsKeepLikesAndComments(GameTestHelper helper) {
        SocialFeed feed = new SocialFeed();
        UUID alex = UUID.randomUUID();
        UUID steve = UUID.randomUUID();
        Post first = post(alex, "my house");
        Post second = post(alex, "my farm");
        feed.add(first);
        feed.add(second);
        feed.toggleLike(first.id(), steve);
        feed.toggleLike(first.id(), alex);
        feed.toggleLike(first.id(), alex);
        for (int i = 0; i <= SocialFeed.MAX_COMMENTS; i++) {
            feed.comment(first.id(), new Comment("Steve", "nice " + i));
        }
        SocialFeed loaded = SocialFeed.load(feed.save(new CompoundTag(), helper.getLevel().registryAccess()), helper.getLevel().registryAccess());
        helper.assertTrue(loaded.posts().equals(List.of(second, first)), "wrong order");
        helper.assertTrue(loaded.likes(first.id()) == 1 && loaded.isLiked(first.id(), steve) && !loaded.isLiked(first.id(), alex), "wrong likes");
        helper.assertTrue(loaded.comments(first.id()).size() == SocialFeed.MAX_COMMENTS
                && loaded.comments(first.id()).getFirst().text().equals("nice 1"), "wrong comments");
        helper.assertTrue(loaded.isPhotoUsed(first.photo()), "photo not in use");
        loaded.remove(first.id());
        helper.assertTrue(!loaded.isPhotoUsed(first.photo()) && loaded.posts().size() == 1, "not removed");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theOldestPostMakesRoom(GameTestHelper helper) {
        SocialFeed feed = new SocialFeed();
        Post oldest = post(UUID.randomUUID(), "first");
        feed.add(oldest);
        for (int i = 1; i < SocialFeed.MAX_POSTS; i++) {
            helper.assertTrue(feed.add(post(UUID.randomUUID(), "")).isEmpty(), "dropped too early");
        }
        helper.assertTrue(feed.add(post(UUID.randomUUID(), "")).equals(Optional.of(oldest)), "oldest not dropped");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void onlyOwnersAndOperatorsRemovePosts(GameTestHelper helper) {
        UUID owner = UUID.randomUUID();
        Post post = post(owner, "");
        helper.assertTrue(SocialService.canRemove(owner, false, post), "owner refused");
        helper.assertTrue(!SocialService.canRemove(UUID.randomUUID(), false, post), "stranger allowed");
        helper.assertTrue(SocialService.canRemove(UUID.randomUUID(), true, post), "operator refused");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theAddressBarOpensSitesAndSearches(GameTestHelper helper) {
        helper.assertValueEqual(WebAddress.of("minecraft.wiki"), "https://minecraft.wiki", "site");
        helper.assertValueEqual(WebAddress.of(" minecraft.wiki/w/Egg "), "https://minecraft.wiki/w/Egg", "page");
        helper.assertValueEqual(WebAddress.of("http://a.b/c"), "http://a.b/c", "full address");
        helper.assertValueEqual(WebAddress.of("how to tame a cat"), "https://duckduckgo.com/?q=how+to+tame+a+cat", "search");
        helper.assertValueEqual(WebAddress.desktop("https://m.youtube.com/watch?v=1"), "https://www.youtube.com/watch?v=1", "desktop version");
        helper.assertValueEqual(WebAddress.desktop("https://en.m.wikipedia.org/wiki/Egg"), "https://en.wikipedia.org/wiki/Egg", "desktop version in a language");
        for (String other : new String[] {"https://minecraft.wiki/w/m.a.b", "https://m.wiki/a", "https://www.imdb.com"}) {
            helper.assertValueEqual(WebAddress.desktop(other), other, "site without a phone version");
        }
        helper.assertTrue(WebAddress.of("file:///etc/passwd").startsWith("https://duckduckgo.com/?q="), "opens files");
        helper.assertTrue(WebAddress.of("javascript:alert(1)").startsWith("https://duckduckgo.com/?q="), "runs scripts");
        helper.succeed();
    }
}
