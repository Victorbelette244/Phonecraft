package com.phonecraft.client.app.social;

import com.phonecraft.PhoneCraft;
import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhoneUi;
import com.phonecraft.client.PhotoTextures;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.client.app.AppView;
import com.phonecraft.client.app.gallery.GalleryApp;
import com.phonecraft.data.Photo;
import com.phonecraft.data.Post;
import com.phonecraft.network.Packets;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;

/** The social app: the photos that everyone on this server posted, one below the other. */
public final class SocialApp implements AppView {
    static final ResourceLocation HEART = PhoneCraft.id("textures/gui/heart.png");
    static final ResourceLocation HEART_FULL = PhoneCraft.id("textures/gui/heart_full.png");
    static final ResourceLocation BUBBLE = PhoneCraft.id("textures/gui/bubble.png");

    private static final int TOP = 16;
    private static final int NAME = 13;
    private static final int ACTIONS = 14;
    private static final int LINE = 9;
    private static final int GAP = 8;
    private static final int STEP = 30;
    private static final int REFRESH_TICKS = 100;

    private static Area newArea() {
        return new Area(AppArea.width() - 17, 0, 17, 15);
    }

    private final PhoneUi phone;
    private int scroll;
    private int age;

    public SocialApp(PhoneUi phone) {
        this(phone, 0);
    }

    SocialApp(PhoneUi phone, int scroll) {
        this.phone = phone;
        this.scroll = scroll;
        ClientPhone.send(Packets.OpenFeed::new);
    }

    @Override
    public void tick() {
        if (++age % REFRESH_TICKS == 0) {
            ClientPhone.send(Packets.OpenFeed::new);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        List<Packets.FeedPost> feed = ClientPhone.feed();
        int y = TOP - scroll;
        for (Packets.FeedPost entry : feed) {
            int height = height(entry);
            if (y < AppArea.height() && y + height > TOP) {
                graphics.pose().pushPose();
                graphics.pose().translate(left(entry), 0, 0);
                renderPost(graphics, entry, y);
                graphics.pose().popPose();
            }
            y += height;
        }
        if (feed.isEmpty()) {
            int line = AppArea.height() / 2 - 10;
            for (FormattedCharSequence text : PhoneDraw.wrap(Component.translatable("phonecraft.social.empty").getString(), AppArea.width() - 20)) {
                PhoneDraw.line(graphics, text, (AppArea.width() - PhoneDraw.width(text)) / 2, line, Theme.muted());
                line += 10;
            }
        }
        PhoneDraw.header(graphics, Component.translatable("phonecraft.app.social"));
        int plus = newArea().contains(mouseX, mouseY) ? Theme.highlight() : Theme.onAccent();
        graphics.fill(newArea().x() + 4, 6, newArea().x() + 12, 8, plus);
        graphics.fill(newArea().x() + 7, 3, newArea().x() + 9, 11, plus);
    }

    /** A post is as wide as its photo, in the middle of the screen. */
    private static Area photo(Packets.FeedPost entry) {
        return PhotoTextures.fit(entry.post().photo(), AppArea.width(), Photo.HEIGHT);
    }

    private static int left(Packets.FeedPost entry) {
        return (AppArea.width() - photo(entry).width()) / 2;
    }

    private static void renderPost(GuiGraphics graphics, Packets.FeedPost entry, int y) {
        Post post = entry.post();
        Area photo = photo(entry);
        PhoneDraw.text(graphics, Component.literal(post.ownerName()), 4, y + 2, 80, Theme.text());
        Component day = PhoneDraw.day(post.time());
        PhoneDraw.text(graphics, day, photo.width() - 4 - PhoneDraw.width(day), y + 2, 40, Theme.faint());
        PhotoTextures.draw(graphics, post.photo(), new Area(0, y + NAME, photo.width(), photo.height()));
        int actions = y + NAME + photo.height();
        renderActions(graphics, entry, actions);
        int line = actions + ACTIONS;
        for (FormattedCharSequence text : PhoneDraw.wrap(post.caption(), photo.width() - 8)) {
            PhoneDraw.line(graphics, text, 4, line, Theme.body());
            line += LINE;
        }
    }

    static void renderActions(GuiGraphics graphics, Packets.FeedPost entry, int y) {
        if (entry.liked()) {
            graphics.blit(HEART_FULL, 4, y + 3, 0, 0, 9, 8, 9, 8);
        } else {
            PhoneDraw.icon(graphics, HEART, 4, y + 3, 9, 8);
        }
        PhoneDraw.text(graphics, Component.literal(String.valueOf(entry.likes())), 16, y + 2, 24, Theme.text());
        PhoneDraw.icon(graphics, BUBBLE, 40, y + 3, 9, 8);
        PhoneDraw.text(graphics, Component.literal(String.valueOf(entry.comments())), 52, y + 2, 24, Theme.text());
    }

    /** Whether a click, measured from the left and from the top of the actions, is on the heart. */
    static boolean isHeart(double x, double y) {
        return x >= 0 && x < 36 && y >= 0 && y < ACTIONS;
    }

    private static int height(Packets.FeedPost entry) {
        Area photo = photo(entry);
        return NAME + photo.height() + ACTIONS + PhoneDraw.wrap(entry.post().caption(), photo.width() - 8).size() * LINE + GAP;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (newArea().contains(x, y)) {
            RingtonePlayer.tap();
            phone.show(GalleryApp.picker(photo -> phone.show(new NewPostView(phone, photo)), () -> phone.show(new SocialApp(phone))));
            return true;
        }
        if (y < TOP) {
            return true;
        }
        double top = TOP - scroll;
        for (Packets.FeedPost entry : ClientPhone.feed()) {
            int height = height(entry);
            if (y >= top && y < top + height) {
                RingtonePlayer.tap();
                UUID post = entry.post().id();
                if (isHeart(x - left(entry), y - top - NAME - photo(entry).height())) {
                    ClientPhone.send(number -> new Packets.LikePost(number, post));
                } else {
                    phone.show(new PostView(phone, post, scroll));
                }
                return true;
            }
            top += height;
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        int content = ClientPhone.feed().stream().mapToInt(SocialApp::height).sum();
        scroll = Math.clamp(scroll - (int) (amount * STEP), 0, Math.max(0, TOP + content - AppArea.height()));
        return true;
    }
}
