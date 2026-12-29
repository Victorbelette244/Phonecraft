package com.phonecraft.client.tv;

import com.phonecraft.client.ClientConfig;
import com.phonecraft.client.GameHud;
import com.phonecraft.client.ModelView;
import com.phonecraft.client.MouseCatch;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhoneModel;
import com.phonecraft.client.PhoneUi;
import com.phonecraft.client.app.browser.BrowserCursor;
import com.phonecraft.client.laptop.Cursor;
import com.phonecraft.network.Packets.TvEvent;
import com.phonecraft.network.Packets.TvEvent.Kind;
import com.phonecraft.network.TvService;
import com.phonecraft.tv.ScreenBlockEntity;
import com.phonecraft.tv.TabletBlock;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.joml.Vector2d;
import org.lwjgl.glfw.GLFW;

/** A television up close, to use it with the mouse and the keyboard. Others nearby see what happens on it. */
final class TvView extends Screen implements BrowserCursor.Shown, GameHud.Hidden, MouseCatch.Holder {
    private static final int MARGIN = 10;
    private static final int HINT = 14;
    /** In front of everything on the picture. */
    private static final int CURSOR_DEPTH = 500;
    private static final int FRAME = 4;
    private static final float OPENING_TICKS = 5;

    private final Tv tv;
    private double scale = 1;
    private int left;
    private int top;
    private int lastX;
    private int lastY;
    private int sentX;
    private int sentY;
    /** Null until it is needed, and always with the legacy view. */
    private ModelView model;
    private int openTicks;
    /** Where on the display the mouse was last while dragging. */
    private Vector2d dragged = new Vector2d();
    private boolean mouseHidden;
    private final MouseCatch mouse = new MouseCatch(this);

    TvView(Tv tv) {
        super(Component.translatable("block.phonecraft.screen"));
        this.tv = tv;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        openTicks++;
        ScreenBlockEntity block = tv.block();
        if (block == null || block.distance(minecraft.player) > block.reach() + TvService.REACH_MARGIN) {
            onClose();
        } else if (lastX != sentX || lastY != sentY) {
            sentX = lastX;
            sentY = lastY;
            send(Kind.MOVE, lastX, lastY, 0, 0, 0);
        }
    }

    /** Every unit becomes a whole number of real pixels where that is possible. */
    private void fit() {
        double guiScale = minecraft.getWindow().getGuiScale();
        double wanted = Math.min((width - 2.0 * MARGIN) / tv.width(), (height - 2.0 * MARGIN - HINT) / tv.height()) * guiScale;
        scale = (wanted >= 1 ? Math.floor(wanted) : wanted) / guiScale;
        left = (int) ((width - tv.width() * scale) / 2);
        top = (int) ((height - HINT - tv.height() * scale) / 2);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseAtX, int mouseAtY, float partialTick) {
        mouse.follow();
        int mouseX = mouse.isCaught() ? width / 2 : mouseAtX;
        int mouseY = mouse.isCaught() ? height / 2 : mouseAtY;
        if (!isFlat()) {
            renderModel(graphics, mouseX, mouseY, partialTick);
            return;
        }
        closeModel();
        graphics.fill(0, 0, width, height, 0xA0000000);
        if (tv.width() == 0) {
            return;
        }
        fit();
        Vector2d place = unit(mouseX, mouseY);
        lastX = (int) place.x;
        lastY = (int) place.y;
        int right = left + (int) Math.ceil(tv.width() * scale);
        int bottom = top + (int) Math.ceil(tv.height() * scale);
        graphics.fill(left - FRAME, top - FRAME, right + FRAME, bottom + FRAME, 0xFF14161B);
        graphics.pose().pushPose();
        graphics.pose().translate(left, top, 0);
        graphics.pose().scale((float) scale, (float) scale, 1);
        double guiScale = minecraft.getWindow().getGuiScale();
        tv.point(place.x, place.y);
        tv.drawUpClose(graphics, lastX, lastY, partialTick, new PhoneUi.Clip((int) (left * guiScale),
                (int) Math.round((top + PhoneUi.STATUS_BAR * scale) * guiScale), scale * guiScale, minecraft.getWindow().getHeight()));
        if (tv.block() != null && tv.block().hasDesktop()) {
            showDesktop(graphics, tv.block(), place);
        }
        graphics.pose().popPose();
        Component hint = Component.translatable("phonecraft.tv.leave");
        PhoneDraw.scaled(graphics, hint, (width - PhoneDraw.width(hint)) / 2, bottom + FRAME + 4, 1, 0xFFD5DAE6);
    }

    /** A desktop draws its own mouse. The real one only shows beside the display. */
    private void showDesktop(GuiGraphics graphics, ScreenBlockEntity screen, Vector2d place) {
        boolean inside = place.x >= 0 && place.y >= 0 && place.x < tv.width() && place.y < tv.height();
        hideMouse(inside && !mouse.isCaught());
        if (inside && !mouse.isCaught() && tv.isRemote()) {
            graphics.flush();
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, CURSOR_DEPTH);
            Cursor.ARROW.draw(graphics, place.x, place.y, screen.settings());
            graphics.pose().popPose();
        }
    }

    private void hideMouse(boolean hide) {
        if (mouse.isCaught()) {
            mouseHidden = false; // It is hidden already, and shows again when it is let go.
            return;
        }
        // A web page that changes the shape of the mouse makes it show again.
        long window = minecraft.getWindow().getWindow();
        int wanted = hide ? GLFW.GLFW_CURSOR_HIDDEN : GLFW.GLFW_CURSOR_NORMAL;
        if (hide != mouseHidden || hide && GLFW.glfwGetInputMode(window, GLFW.GLFW_CURSOR) != wanted) {
            GLFW.glfwSetInputMode(window, GLFW.GLFW_CURSOR, wanted);
        }
        mouseHidden = hide;
    }

    private void renderModel(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        ScreenBlockEntity block = tv.block();
        if (block == null || tv.width() == 0) {
            return;
        }
        if (model == null) {
            model = new ModelView();
        }
        ModelView.Model shown = block.getBlockState().getBlock() instanceof TabletBlock
                ? PhoneModel.tablet(block.settings(), !block.getBlockState().getValue(TabletBlock.UPRIGHT), tv.width(), tv.height())
                : block.isLaptop() ? new LaptopModel((float) width / height, tv.width(), tv.height()) : new ScreenModel(block, tv.width(), tv.height());
        float left = (float) Math.pow(1 - Math.min(1, (openTicks + partialTick) / OPENING_TICKS), 3);
        model.render(graphics, shown, new ModelView.Offset(0, 0, 0, 0, 0, 1 - 0.4F * left), Float.MAX_VALUE, block.isLaptop() ? 0 : HINT, mouseX, mouseY,
                (flat, x, y, clip) -> {
                    lastX = x;
                    lastY = y;
                    Vector2d place = unit(mouseX, mouseY);
                    tv.point(place.x, place.y);
                    tv.drawUpClose(flat, x, y, partialTick, clip);
                    if (block.hasDesktop()) {
                        showDesktop(flat, block, place);
                    }
                });
        Component hint = Component.translatable("phonecraft.tv.leave");
        int hintLeft = (width - PhoneDraw.width(hint)) / 2;
        graphics.fill(hintLeft - 3, height - HINT, hintLeft + PhoneDraw.width(hint) + 3, height - 2, 0xC01B2030);
        PhoneDraw.scaled(graphics, hint, hintLeft, height - HINT + 2, 1, 0xFFFFFFFF);
    }

    private static boolean isFlat() {
        return ClientConfig.LEGACY_PHONE.get();
    }

    private void closeModel() {
        if (model != null) {
            model.close();
            model = null;
        }
    }

    @Override
    public void removed() {
        mouse.release();
        hideMouse(false);
        closeModel();
    }

    /** Which place on the display is under a place on the screen. */
    private Vector2d unit(double x, double y) {
        if (mouse.isCaught()) {
            return new Vector2d(tv.width() / 2.0, tv.height() / 2.0);
        }
        return isFlat() || model == null ? new Vector2d((x - left) / scale, (y - top) / scale) : model.unit(x, y);
    }

    private void send(Kind kind, Vector2d place, int key) {
        send(kind, (float) place.x, (float) place.y, key, 0, 0);
    }

    private void send(Kind kind, float x, float y, int key, int scanCode, int modifiers) {
        tv.use(new TvEvent(kind, x, y, key, scanCode, modifiers));
    }

    @Override
    public boolean wantsMouse() {
        return tv.wantsMouse();
    }

    @Override
    public void mouseCaught(boolean caught) {
        tv.mouseCaught(caught);
    }

    @Override
    public void mouseTurned(double x, double y) {
        send(Kind.DRAG, (float) x, (float) y, 0, 0, 0);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        dragged = unit(x, y);
        send(Kind.PRESS, dragged, button);
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        send(Kind.RELEASE, unit(x, y), button);
        return true;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double moveX, double moveY) {
        if (mouse.isCaught()) {
            return true;
        }
        Vector2d before = dragged;
        dragged = unit(x, y);
        send(Kind.DRAG, new Vector2d(dragged).sub(before), 0);
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        send(Kind.SCROLL, unit(x, y), (int) Math.signum(scrollY));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE && mouse.isCaught()) {
            mouse.release();
        } else if (key == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
        } else {
            send(Kind.KEY_DOWN, 0, 0, key, scanCode, modifiers);
        }
        return true;
    }

    @Override
    public boolean keyReleased(int key, int scanCode, int modifiers) {
        send(Kind.KEY_UP, 0, 0, key, scanCode, modifiers);
        return true;
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        send(Kind.TYPED, 0, 0, character, 0, modifiers);
        return true;
    }

    @Override
    public void onFilesDrop(List<Path> files) {
        tv.installApps(files);
    }
}
