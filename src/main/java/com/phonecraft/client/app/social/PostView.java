package com.phonecraft.client.app.social;

import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhoneTextField;
import com.phonecraft.client.PhoneUi;
import com.phonecraft.client.PhotoTextures;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.client.app.AppView;
import com.phonecraft.data.Comment;
import com.phonecraft.data.Post;
import com.phonecraft.network.Packets;
import com.phonecraft.network.SocialService;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

/** One post with its comments, and a box to write one. */
final class PostView implements AppView {
    /** The height of the post itself, above its comments or beside them. */
    private static final int POST_HEIGHT = 86;
    private static final int LINE = 9;
    private static final int REFRESH_TICKS = 60;
    private static Area inputArea() {
        return new Area(listLeft() + 2, AppArea.height() - 20, listWidth() - 24, 18);
    }
    private static Area sendArea() {
        return new Area(AppArea.width() - 20, AppArea.height() - 20, 18, 18);
    }
    private static Area deleteArea() {
        return new Area(postWidth() - 54, AppArea.isShort() ? 88 : 69, 51, 15);
    }

    /** Where there is little height, the comments are on the right of the post. */
    private static int listLeft() {
        return AppArea.isShort() ? 90 : 0;
    }

    private static int listTop() {
        return AppArea.isShort() ? 16 : POST_HEIGHT;
    }

    private static int listBottom() {
        return AppArea.height() - 22;
    }

    private static int postWidth() {
        return AppArea.isShort() ? listLeft() : AppArea.width();
    }

    private static int listWidth() {
        return AppArea.width() - listLeft();
    }

    private final PhoneUi phone;
    private final UUID post;
    private final int feedScroll;
    private final PhoneTextField input =
            new PhoneTextField(Comment.MAX_LENGTH, false, Component.translatable("phonecraft.social.comment"));
    private boolean confirmDelete;
    /** How far the comments are scrolled up from the newest. */
    private int scroll;
    private int age;

    PostView(PhoneUi phone, UUID post, int feedScroll) {
        this.phone = phone;
        this.post = post;
        this.feedScroll = feedScroll;
        load();
    }

    private void load() {
        ClientPhone.send(number -> new Packets.OpenComments(number, post));
    }

    @Override
    public void tick() {
        if (++age % REFRESH_TICKS == 0) {
            load();
        }
        if (entry() == null) {
            back(); // It was removed.
        }
    }

    private Packets.FeedPost entry() {
        return ClientPhone.feed().stream().filter(entry -> entry.post().id().equals(post)).findFirst().orElse(null);
    }

    private static boolean canDelete(Packets.FeedPost entry) {
        LocalPlayer player = Minecraft.getInstance().player;
        return SocialService.canRemove(player.getUUID(), player.hasPermissions(2), entry.post());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        Packets.FeedPost entry = entry();
        if (entry == null) {
            return;
        }
        List<Comment> comments = ClientPhone.comments(post);
        int content = comments.stream().mapToInt(PostView::height).sum();
        scroll = Math.clamp(scroll, 0, Math.max(0, content - (listBottom() - listTop())));
        int y = Math.min(listTop(), listBottom() - content) + scroll;
        for (Comment comment : comments) {
            if (y < listBottom() && y + height(comment) > listTop()) {
                renderComment(graphics, comment, y);
            }
            y += height(comment);
        }
        if (comments.isEmpty()) {
            PhoneDraw.centered(graphics, Component.translatable("phonecraft.social.no_comments"), listLeft() + listWidth() / 2, AppArea.isShort() ? 50 : 115, listWidth() - 8, Theme.faint(), false);
        }
        graphics.fill(0, listBottom(), AppArea.width(), AppArea.height(), Theme.background());
        renderTop(graphics, entry, mouseX, mouseY);
        input.render(graphics, inputArea());
        PhoneDraw.button(graphics, sendArea(), Component.literal(">"), mouseX, mouseY);
    }

    private void renderTop(GuiGraphics graphics, Packets.FeedPost entry, int mouseX, int mouseY) {
        Post shown = entry.post();
        graphics.fill(0, 0, postWidth(), AppArea.isShort() ? AppArea.height() : POST_HEIGHT - 1, Theme.background());
        if (!AppArea.isShort()) {
            graphics.fill(0, POST_HEIGHT - 1, AppArea.width(), POST_HEIGHT, Theme.edge());
        }
        PhoneDraw.header(graphics, Component.literal(shown.ownerName()));
        PhotoTextures.drawThumbnail(graphics, shown.photo(), 4, 19);
        int y = 19;
        for (FormattedCharSequence line : PhoneDraw.wrap(shown.caption(), postWidth() - 48)) {
            if (y < 19 + PhotoTextures.THUMB_HEIGHT - 6) {
                PhoneDraw.line(graphics, line, 44, y, Theme.body());
            }
            y += LINE;
        }
        SocialApp.renderActions(graphics, entry, 69);
        if (canDelete(entry)) {
            PhoneDraw.button(graphics, deleteArea(), Component.translatable(
                    confirmDelete ? "phonecraft.gallery.confirm" : "phonecraft.gallery.delete"), mouseX, mouseY);
        }
    }

    private static void renderComment(GuiGraphics graphics, Comment comment, int y) {
        PhoneDraw.text(graphics, Component.literal(comment.author()), listLeft() + 4, y + 2, listWidth() - 8, Theme.accentText());
        int line = y + 2 + LINE;
        for (FormattedCharSequence text : PhoneDraw.wrap(comment.text(), listWidth() - 8)) {
            PhoneDraw.line(graphics, text, listLeft() + 4, line, Theme.text());
            line += LINE;
        }
    }

    private static int height(Comment comment) {
        return 5 + LINE + PhoneDraw.wrap(comment.text(), listWidth() - 8).size() * LINE;
    }

    private void sendComment() {
        if (!input.text().isBlank()) {
            RingtonePlayer.tap();
            String text = input.text();
            ClientPhone.send(number -> new Packets.WriteComment(number, post, text));
            input.set("");
            scroll = 0;
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        Packets.FeedPost entry = entry();
        if (entry == null) {
            return true;
        }
        if (sendArea().contains(x, y)) {
            sendComment();
        } else if (deleteArea().contains(x, y) && canDelete(entry)) {
            RingtonePlayer.tap();
            if (confirmDelete) {
                ClientPhone.send(number -> new Packets.DeletePost(number, post));
            }
            confirmDelete = !confirmDelete;
        } else if (x < postWidth() && SocialApp.isHeart(x, y - 69)) {
            RingtonePlayer.tap();
            ClientPhone.send(number -> new Packets.LikePost(number, post));
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        scroll += (int) (amount * 2 * LINE);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            sendComment();
            return true;
        }
        return input.keyPressed(key);
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        return input.charTyped(character);
    }

    @Override
    public boolean back() {
        phone.show(new SocialApp(phone, feedScroll));
        return true;
    }
}
