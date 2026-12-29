package com.phonecraft.client.app.gallery;

import com.mojang.blaze3d.platform.NativeImage;
import com.phonecraft.PhoneCraft;
import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhotoEncoder;
import com.phonecraft.client.PixelIcon;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.client.app.AppView;
import com.phonecraft.client.app.gallery.Look.Filter;
import com.phonecraft.client.app.gallery.Picture.Part;
import com.phonecraft.data.PhoneStorage;
import com.phonecraft.data.Photo;
import com.phonecraft.network.Packets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Changes a photo. What it saves is a new photo, so the one it started from stays as it was. */
final class EditorView implements AppView {
    private enum Tool {
        CUT(PixelIcon.CUT), LIGHT(PixelIcon.LIGHT), FILTER(PixelIcon.FILTER), DRAW(PixelIcon.DRAW);

        final PixelIcon icon;
        final Component title = Component.translatable("phonecraft.edit." + name().toLowerCase(Locale.ROOT));

        Tool(PixelIcon icon) {
            this.icon = icon;
        }
    }

    /** What the mouse is moving: a corner of the frame (left or right, top or bottom), all of it, a slider or the brush. */
    private enum Grab { NOTHING, LEFT_TOP, RIGHT_TOP, LEFT_BOTTOM, RIGHT_BOTTOM, FRAME, SLIDER, BRUSH }

    private static final int[] COLORS = {0xFFFFFF, 0x14161B, 0xE0485A, 0xF08A4A, 0xFFE26B, 0x4CB85C, 0x3D8EE0, 0x7A5FD0, 0xE88AC0, 0x8A5A3A};
    /** The brushes, for a photo that is 162 pixels high. */
    private static final double[] BRUSHES = {1, 2.5, 5};
    private static final String[] SLIDERS = {"phonecraft.edit.slider.light", "phonecraft.edit.slider.contrast", "phonecraft.edit.slider.color"};
    private static final int MOST_UNDO = 15;
    private static final int BUTTON = 18;
    /** The height of what belongs to the chosen tool. */
    private static final int OPTIONS = 36;
    private static final int ROW = 12;
    private static final int LABEL_WIDTH = 42;
    private static final int GRAB_DISTANCE = 9;
    /** The smallest frame, in pixels of the picture. */
    private static final double MIN_FRAME = 20;
    private static final int SMALL_WIDTH = 12;
    private static final int SMALL_HEIGHT = 16;
    private static final int SHADE = 0xA0000000;

    private final ResourceLocation shownId = PhoneCraft.id("photo_editor/" + System.identityHashCode(this));
    private final ResourceLocation filtersId = PhoneCraft.id("photo_editor/filters_" + System.identityHashCode(this));
    private final Runnable onSaved;
    private final Deque<Picture> before = new ArrayDeque<>();
    private Picture picture;
    /** What the sliders and filters say. It becomes part of the picture when another tool is chosen, and so does the frame. */
    private Look look = Look.PLAIN;
    private Part frame;
    private Tool tool = Tool.CUT;
    private DynamicTexture shown;
    private DynamicTexture filters;
    private boolean shownIsOld = true;
    private boolean filtersAreOld = true;
    private boolean sureToLeave;
    private int color = COLORS[2];
    private int brush = 1;
    private Grab grab = Grab.NOTHING;
    private int slider;
    private double mouseX;
    private double mouseY;

    EditorView(Picture picture, Runnable onSaved) {
        this.picture = picture;
        this.onSaved = onSaved;
        frame = picture.kept();
    }

    // Where everything goes: the tools are below the picture, or beside it when the display is wide.

    private static boolean isWide() {
        return AppArea.width() > AppArea.height();
    }

    private static int toolsWidth() {
        return isWide() ? Math.clamp(AppArea.width() * 2 / 5, 80, 124) : AppArea.width();
    }

    private static int toolsLeft() {
        return AppArea.width() - toolsWidth();
    }

    private static int optionsTop() {
        return isWide() ? BUTTON + 5 : AppArea.height() - BUTTON - OPTIONS - 3;
    }

    private static Area undoArea() {
        return new Area(toolsLeft() + 2, 1, 22, BUTTON);
    }

    private static Area saveArea() {
        return new Area(toolsLeft() + 26, 1, toolsWidth() - 28, BUTTON);
    }

    private static Area toolArea(Tool tool) {
        return part(tool.ordinal(), Tool.values().length, AppArea.height() - BUTTON - 1, BUTTON);
    }

    /** One of several equal parts of the width that the tools have. */
    private static Area part(int index, int count, int y, int height) {
        int width = toolsWidth() - 2;
        int left = index * width / count;
        return new Area(toolsLeft() + 2 + left, y, (index + 1) * width / count - left - 2, height);
    }

    private static Area sliderArea(int index) {
        return new Area(toolsLeft() + LABEL_WIDTH + 4, optionsTop() + index * ROW + 1, toolsWidth() - LABEL_WIDTH - 8, ROW - 2);
    }

    private static Area colorArea(int index) {
        return part(index, COLORS.length, optionsTop() + 1, 13);
    }

    private static Area brushArea(int index) {
        return part(index, BRUSHES.length, optionsTop() + 18, 16);
    }

    private static Area filterArea(int index) {
        return part(index, Filter.values().length, optionsTop() + 1, 18);
    }

    private static Area cutArea(int index) {
        return part(index, 3, optionsTop() + 1, BUTTON);
    }

    private double scale() {
        int width = isWide() ? toolsLeft() - 2 : AppArea.width();
        int height = isWide() ? AppArea.height() - 4 : optionsTop() - BUTTON - 7;
        return Math.min((double) width / picture.width(), (double) height / picture.height());
    }

    private Area pictureArea() {
        int width = (int) Math.round(picture.width() * scale());
        int height = (int) Math.round(picture.height() * scale());
        return isWide() ? new Area((toolsLeft() - width) / 2, (AppArea.height() - height) / 2, width, height)
                : new Area((AppArea.width() - width) / 2, (BUTTON + 2 + optionsTop() - height) / 2, width, height);
    }

    private double pictureX(double x) {
        return (x - pictureArea().x()) / scale();
    }

    private double pictureY(double y) {
        return (y - pictureArea().y()) / scale();
    }

    // Drawing

    @Override
    public void render(GuiGraphics graphics, int newMouseX, int newMouseY, float partialTick) {
        renderPicture(graphics);
        switch (tool) {
            case CUT -> {
                PixelIcon.TURN.button(graphics, cutArea(0), Component.translatable("phonecraft.edit.turn"), newMouseX, newMouseY);
                PixelIcon.MIRROR.button(graphics, cutArea(1), Component.translatable("phonecraft.edit.mirror"), newMouseX, newMouseY);
                PixelIcon.CUT.button(graphics, cutArea(2), Component.translatable("phonecraft.edit.apply_cut"), newMouseX, newMouseY);
                PhoneDraw.centered(graphics, Component.translatable("phonecraft.edit.cut_hint"), toolsLeft() + toolsWidth() / 2,
                        optionsTop() + 24, toolsWidth() - 4, Theme.muted(), false);
            }
            case LIGHT -> renderSliders(graphics);
            case FILTER -> renderFilters(graphics);
            case DRAW -> renderBrushes(graphics);
        }
        PhoneDraw.button(graphics, saveArea(), Component.translatable("phonecraft.edit.save"), newMouseX, newMouseY);
        for (Tool each : Tool.values()) {
            Area area = toolArea(each);
            boolean chosen = each == tool;
            PhoneDraw.panel(graphics, area.x(), area.y(), area.width(), area.height(), chosen ? Theme.accent()
                    : area.contains(newMouseX, newMouseY) ? Theme.hover() : Theme.surface(), chosen ? Theme.accentShade() : Theme.shade());
            each.icon.drawIn(graphics, area, chosen ? Theme.onAccent() : Theme.text());
        }
        PixelIcon.UNDO.button(graphics, undoArea(), Component.translatable("phonecraft.edit.undo"), newMouseX, newMouseY);
        for (Tool each : Tool.values()) {
            if (toolArea(each).contains(newMouseX, newMouseY)) {
                PixelIcon.label(graphics, toolArea(each), each.title);
            }
        }
    }

    private void renderPicture(GuiGraphics graphics) {
        if (shownIsOld) {
            shownIsOld = false;
            shown = show(shownId, shown, look.equals(Look.PLAIN) ? picture : picture.recolored(look::apply));
        }
        Area area = pictureArea();
        graphics.blit(shownId, area.x(), area.y(), area.width(), area.height(), 0, 0, picture.width(), picture.height(), picture.width(), picture.height());
        Part kept = tool == Tool.CUT ? frame : picture.kept();
        int left = area.x() + (int) Math.round(kept.x() * scale());
        int top = area.y() + (int) Math.round(kept.y() * scale());
        int right = area.x() + (int) Math.round((kept.x() + kept.width()) * scale());
        int bottom = area.y() + (int) Math.round((kept.y() + kept.height()) * scale());
        graphics.fill(area.x(), area.y(), area.x() + area.width(), top, SHADE);
        graphics.fill(area.x(), bottom, area.x() + area.width(), area.y() + area.height(), SHADE);
        graphics.fill(area.x(), top, left, bottom, SHADE);
        graphics.fill(right, top, area.x() + area.width(), bottom, SHADE);
        if (tool == Tool.CUT) {
            graphics.renderOutline(left, top, right - left, bottom - top, 0xC0FFFFFF);
            for (int x : new int[] {left, right - 2}) {
                for (int y : new int[] {top, bottom - 2}) {
                    graphics.fill(x == left ? x : x - 5, y, x == left ? x + 7 : x + 2, y + 2, 0xFFFFFFFF);
                    graphics.fill(x, y == top ? y : y - 5, x + 2, y == top ? y + 7 : y + 2, 0xFFFFFFFF);
                }
            }
        }
    }

    private void renderSliders(GuiGraphics graphics) {
        for (int i = 0; i < Look.SLIDERS; i++) {
            Area area = sliderArea(i);
            PhoneDraw.text(graphics, Component.translatable(SLIDERS[i]), toolsLeft() + 3, area.y() + 1, LABEL_WIDTH, Theme.text());
            int middle = area.y() + area.height() / 2;
            graphics.fill(area.x(), middle - 1, area.x() + area.width(), middle + 1, Theme.edge());
            int center = area.x() + area.width() / 2;
            int knob = area.x() + Math.round((look.slider(i) + 1) / 2 * (area.width() - 1));
            graphics.fill(Math.min(center, knob), middle - 1, Math.max(center, knob), middle + 1, Theme.accentText());
            graphics.fill(center, middle - 3, center + 1, middle + 3, Theme.muted());
            graphics.fill(knob - 2, area.y(), knob + 3, area.y() + area.height(), 0xFF14161B);
            graphics.fill(knob - 1, area.y() + 1, knob + 2, area.y() + area.height() - 1, 0xFFFFFFFF);
        }
    }

    private void renderFilters(GuiGraphics graphics) {
        int count = Filter.values().length;
        if (filtersAreOld) {
            filtersAreOld = false;
            filters = show(filtersId, filters, filterSamples());
        }
        for (Filter filter : Filter.values()) {
            Area area = filterArea(filter.ordinal());
            if (filter == look.filter()) {
                graphics.fill(area.x() - 1, area.y() - 1, area.x() + area.width() + 1, area.y() + area.height() + 1, Theme.highlight());
            }
            graphics.blit(filtersId, area.x(), area.y(), area.width(), area.height(), filter.ordinal() * SMALL_WIDTH, 0,
                    SMALL_WIDTH, SMALL_HEIGHT, count * SMALL_WIDTH, SMALL_HEIGHT);
        }
        PhoneDraw.centered(graphics, look.filter().title(), toolsLeft() + toolsWidth() / 2, optionsTop() + 24, toolsWidth() - 4, Theme.text(), false);
    }

    /** The middle of the picture through each filter, next to each other. */
    private Picture filterSamples() {
        Filter[] all = Filter.values();
        double width = Math.min(picture.width(), picture.height() * (double) SMALL_WIDTH / SMALL_HEIGHT);
        double height = width * SMALL_HEIGHT / SMALL_WIDTH;
        Picture small = picture.scaled(new Part((picture.width() - width) / 2, (picture.height() - height) / 2, width, height), SMALL_WIDTH, SMALL_HEIGHT);
        int[] pixels = new int[all.length * SMALL_WIDTH * SMALL_HEIGHT];
        for (int i = 0; i < pixels.length; i++) {
            int x = i % (all.length * SMALL_WIDTH);
            pixels[i] = all[x / SMALL_WIDTH].apply(small.at(x % SMALL_WIDTH, i / (all.length * SMALL_WIDTH)));
        }
        return new Picture(all.length * SMALL_WIDTH, SMALL_HEIGHT, pixels);
    }

    private void renderBrushes(GuiGraphics graphics) {
        for (int i = 0; i < COLORS.length; i++) {
            Area area = colorArea(i);
            graphics.fill(area.x() - 1, area.y() - 1, area.x() + area.width() + 1, area.y() + area.height() + 1,
                    COLORS[i] == color ? Theme.highlight() : Theme.edge());
            graphics.fill(area.x(), area.y(), area.x() + area.width(), area.y() + area.height(), 0xFF000000 | COLORS[i]);
        }
        for (int i = 0; i < BRUSHES.length; i++) {
            Area area = brushArea(i);
            PhoneDraw.panel(graphics, area.x(), area.y(), area.width(), area.height(), i == brush ? Theme.accent() : Theme.surface(),
                    i == brush ? Theme.accentShade() : Theme.shade());
            int size = 2 + i * 3;
            int x = area.x() + (area.width() - size) / 2;
            int y = area.y() + (area.height() - 2 - size) / 2;
            graphics.fill(x, y, x + size, y + size, i == brush ? Theme.onAccent() : Theme.text());
        }
    }

    /** Puts a picture in a texture. The one from before is used again if it has the right size. */
    private static DynamicTexture show(ResourceLocation id, DynamicTexture old, Picture picture) {
        DynamicTexture texture = old;
        if (old == null || old.getPixels().getWidth() != picture.width() || old.getPixels().getHeight() != picture.height()) {
            texture = new DynamicTexture(new NativeImage(picture.width(), picture.height(), false));
            Minecraft.getInstance().getTextureManager().register(id, texture); // This lets go of the old one.
            texture.setFilter(picture.height() > Photo.HEIGHT, false);
        }
        for (int y = 0; y < picture.height(); y++) {
            for (int x = 0; x < picture.width(); x++) {
                int pixel = picture.at(x, y);
                texture.getPixels().setPixelRGBA(x, y, 0xFF000000 | (pixel & 0xFF) << 16 | pixel & 0xFF00 | pixel >> 16 & 0xFF);
            }
        }
        texture.upload();
        return texture;
    }

    // Changing the picture

    private boolean isPending() {
        return !look.equals(Look.PLAIN) || !frame.equals(picture.kept());
    }

    /** Makes the frame and the look part of the picture. */
    private void finish() {
        if (!look.equals(Look.PLAIN)) {
            change(picture.recolored(look::apply));
        } else if (!frame.equals(picture.kept())) {
            change(picture.cut(frame));
        }
    }

    private void change(Picture changed) {
        before.push(picture);
        if (before.size() > MOST_UNDO) {
            before.removeLast();
        }
        set(changed);
    }

    private void set(Picture next) {
        picture = next;
        look = Look.PLAIN;
        frame = next.kept();
        shownIsOld = true;
        filtersAreOld = true;
        sureToLeave = false;
    }

    private void setLook(Look next) {
        look = next;
        shownIsOld = true;
        sureToLeave = false;
    }

    private void undo() {
        if (isPending() || before.isEmpty()) {
            set(picture);
        } else {
            set(before.pop());
        }
    }

    private void save() {
        finish();
        if (before.isEmpty()) {
            onSaved.run(); // Nothing changed, so there is nothing to keep a copy of.
            return;
        }
        if (ClientPhone.photos().size() >= PhoneStorage.MAX_PHOTOS) {
            ClientPhone.showNotice(Component.translatable("phonecraft.edit.full"));
            return;
        }
        Picture photo = picture.asPhoto();
        byte[] data = PhotoEncoder.encode(photo.pixels(), photo.width(), photo.height());
        ClientPhone.send(number -> new Packets.TakePhoto(number, data, Optional.empty()));
        ClientPhone.showNotice(Component.translatable("phonecraft.edit.saved"));
        onSaved.run();
    }

    // Input

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        mouseX = x;
        mouseY = y;
        if (undoArea().contains(x, y)) {
            RingtonePlayer.tap();
            undo();
            return true;
        }
        if (saveArea().contains(x, y)) {
            RingtonePlayer.tap();
            save();
            return true;
        }
        for (Tool each : Tool.values()) {
            if (toolArea(each).contains(x, y)) {
                RingtonePlayer.tap();
                if (each != tool) {
                    finish();
                    tool = each;
                }
                return true;
            }
        }
        switch (tool) {
            case CUT -> clickCut(x, y);
            case LIGHT -> {
                for (int i = 0; i < Look.SLIDERS; i++) {
                    if (sliderArea(i).contains(x, y)) {
                        grab = Grab.SLIDER;
                        slider = i;
                        moveSlider();
                    }
                }
            }
            case FILTER -> {
                for (Filter filter : Filter.values()) {
                    if (filterArea(filter.ordinal()).contains(x, y)) {
                        RingtonePlayer.tap();
                        setLook(look.withFilter(filter));
                    }
                }
            }
            case DRAW -> clickDraw(x, y);
        }
        return true;
    }

    private void clickCut(double x, double y) {
        for (int i = 0; i < 3; i++) {
            if (cutArea(i).contains(x, y)) {
                RingtonePlayer.tap();
                finish();
                if (i < 2) {
                    change(i == 0 ? picture.turned() : picture.mirrored());
                }
                return;
            }
        }
        double near = GRAB_DISTANCE / scale();
        double fromLeft = Math.abs(pictureX(x) - frame.x());
        double fromRight = Math.abs(pictureX(x) - frame.x() - frame.width());
        double fromTop = Math.abs(pictureY(y) - frame.y());
        double fromBottom = Math.abs(pictureY(y) - frame.y() - frame.height());
        if (Math.min(fromLeft, fromRight) <= near && Math.min(fromTop, fromBottom) <= near) {
            grab = fromLeft < fromRight ? fromTop < fromBottom ? Grab.LEFT_TOP : Grab.LEFT_BOTTOM
                    : fromTop < fromBottom ? Grab.RIGHT_TOP : Grab.RIGHT_BOTTOM;
        } else if (pictureArea().contains(x, y)) {
            grab = Grab.FRAME;
        }
    }

    private void clickDraw(double x, double y) {
        for (int i = 0; i < COLORS.length; i++) {
            if (colorArea(i).contains(x, y)) {
                RingtonePlayer.tap();
                color = COLORS[i];
            }
        }
        for (int i = 0; i < BRUSHES.length; i++) {
            if (brushArea(i).contains(x, y)) {
                RingtonePlayer.tap();
                brush = i;
            }
        }
        if (pictureArea().contains(x, y)) {
            grab = Grab.BRUSH;
            change(line(x, y, x, y));
        }
    }

    private Picture line(double fromX, double fromY, double toX, double toY) {
        double radius = BRUSHES[brush] * Math.min(picture.width(), picture.height()) / Photo.WIDTH;
        return picture.withLine(pictureX(fromX), pictureY(fromY), pictureX(toX), pictureY(toY), radius, color);
    }

    @Override
    public boolean mouseDragged(double moveX, double moveY) {
        double oldX = mouseX;
        double oldY = mouseY;
        mouseX += moveX;
        mouseY += moveY;
        switch (grab) {
            case NOTHING -> {}
            case SLIDER -> moveSlider();
            case BRUSH -> {
                picture = line(oldX, oldY, mouseX, mouseY);
                shownIsOld = true;
                filtersAreOld = true;
            }
            case FRAME -> frame = new Part(Mth.clamp(frame.x() + moveX / scale(), 0, picture.width() - frame.width()),
                    Mth.clamp(frame.y() + moveY / scale(), 0, picture.height() - frame.height()), frame.width(), frame.height());
            default -> moveCorner(grab == Grab.LEFT_TOP || grab == Grab.LEFT_BOTTOM, grab == Grab.LEFT_TOP || grab == Grab.RIGHT_TOP);
        }
        return grab != Grab.NOTHING;
    }

    /** Moves a corner to the mouse. The opposite one stays, and the frame keeps a shape that a photo can have. */
    private void moveCorner(boolean left, boolean top) {
        double fixedX = left ? frame.x() + frame.width() : frame.x();
        double fixedY = top ? frame.y() + frame.height() : frame.y();
        double roomX = left ? fixedX : picture.width() - fixedX;
        double roomY = top ? fixedY : picture.height() - fixedY;
        double width = Mth.clamp(left ? fixedX - pictureX(mouseX) : pictureX(mouseX) - fixedX, Math.min(MIN_FRAME, roomX), roomX);
        double height = Mth.clamp(top ? fixedY - pictureY(mouseY) : pictureY(mouseY) - fixedY, Math.min(MIN_FRAME, roomY), roomY);
        width = Math.min(width, height * Picture.MAX_SHAPE);
        height = Math.min(height, width / Picture.MIN_SHAPE);
        frame = new Part(left ? fixedX - width : fixedX, top ? fixedY - height : fixedY, width, height);
        sureToLeave = false;
    }

    private void moveSlider() {
        Area area = sliderArea(slider);
        float value = (float) Mth.clamp((mouseX - area.x()) / (area.width() - 1) * 2 - 1, -1, 1);
        setLook(look.withSlider(slider, Math.abs(value) < 0.06F ? 0 : value)); // The middle is easy to hit again.
    }

    @Override
    public void mouseReleased(double x, double y, int button) {
        grab = Grab.NOTHING;
    }

    /** Asks before throwing changes away. */
    @Override
    public boolean back() {
        if (sureToLeave || !isPending() && before.isEmpty()) {
            return false;
        }
        sureToLeave = true;
        ClientPhone.showNotice(Component.translatable("phonecraft.edit.leave"));
        return true;
    }

    @Override
    public void closed() {
        Minecraft.getInstance().getTextureManager().release(shownId);
        Minecraft.getInstance().getTextureManager().release(filtersId);
    }
}
