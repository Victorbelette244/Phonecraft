package com.phonecraft.client.app.settings;

import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.Device;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.data.CasePattern;
import com.phonecraft.data.PhoneCase;
import com.phonecraft.data.PhoneCase.Back;
import java.util.Arrays;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Design the case of a phone or tablet, or the paint of a camera: its two colors, a pattern, and a drawing pixel by pixel. */
public final class CasePage {
    private static final int[] PRESETS = {0x14161B, 0xFFFFFF, 0xC9404F, 0xE07A33, 0xE8B33C, 0x3E9B4F, 0x3D6FB4, 0x7E57C2};
    private static final int MARGIN = 5;
    private static final int TOP = 20;
    private static final int PREVIEW_TOP = TOP + 24;
    private static final int PIXEL = 4;
    private static final int SAMPLE_WIDTH = 14;
    private static final int SAMPLE_HEIGHT = 18;
    private static final int SAMPLE_GAP = 3;
    private static final int ROW = 18;
    /** The palette of the drawing, in two columns. */
    private static final int PALETTE_WIDTH = 28;
    private static final int PALETTE_ROWS = PhoneCase.PALETTE.length / 2;
    private static final int TOOL = 14;

    private final Back back;
    private final Supplier<PhoneCase> stored;
    private final Consumer<PhoneCase> save;
    private boolean choosingPatternColor;
    private ColorPicker picker;
    private boolean drawing;
    private char brush = '3';
    /** The drawing while a line is being drawn, or null. */
    private char[] pixels;
    private double mouseX;
    private double mouseY;

    /** For the case of the device in use. */
    CasePage() {
        this(Device.current().isTablet() ? Back.TABLET : Back.PHONE, () -> Device.current().settings().phoneCase(),
                phoneCase -> Device.current().save(Device.current().settings().withPhoneCase(phoneCase)));
    }

    /** For a camera, there is no switch at the top, and whoever shows this page can use that place. */
    public CasePage(Back back, Supplier<PhoneCase> stored, Consumer<PhoneCase> save) {
        this.back = back;
        this.stored = stored;
        this.save = save;
    }

    private boolean isCamera() {
        return back == Back.CAMERA;
    }

    private PhoneCase stored() {
        return stored.get();
    }

    /** The case with what is being changed right now, which is stored when the mouse is released. */
    private PhoneCase shown() {
        PhoneCase phoneCase = choosingPatternColor ? stored().withPatternColor(picker().color()) : stored().withColor(picker().color());
        return pixels == null ? phoneCase : phoneCase.withDrawing(new String(pixels));
    }

    private void save(PhoneCase phoneCase) {
        save.accept(phoneCase);
    }

    private ColorPicker picker() {
        if (picker == null) {
            picker = new ColorPicker(choosingPatternColor ? stored().patternColor() : stored().color(), PRESETS);
        }
        return picker;
    }

    public boolean isDrawing() {
        return drawing;
    }

    public int height() {
        return drawing ? AppArea.height() : colorsTop() + ROW + 2 + ColorPicker.HEIGHT;
    }

    // Drawing

    public void render(GuiGraphics graphics, int mouseX, int mouseY) {
        PhoneCase phoneCase = shown();
        if (drawing) {
            renderCanvas(graphics, phoneCase, mouseX, mouseY);
            return;
        }
        if (!isCamera()) {
            PhoneDraw.row(graphics, onArea(), onArea().contains(mouseX, mouseY));
            PhoneDraw.text(graphics, Component.translatable("phonecraft.settings.case"), MARGIN + 5, TOP + 5, 60, Theme.text());
            Component state = Component.translatable(phoneCase.on() ? "phonecraft.on" : "phonecraft.off");
            PhoneDraw.text(graphics, state, AppArea.width() - MARGIN - 5 - PhoneDraw.width(state), TOP + 5, 40, phoneCase.on() ? Theme.accentText() : Theme.muted());
        }

        Area preview = preview();
        graphics.fill(preview.x() - 2, preview.y() - 3, preview.x() + preview.width() + 2, preview.y() + preview.height() + 3, 0xFF000000 | phoneCase.color());
        graphics.fill(preview.x() - 3, preview.y() - 2, preview.x() + preview.width() + 3, preview.y() + preview.height() + 2, 0xFF000000 | phoneCase.color());
        renderBack(graphics, phoneCase, back, preview.x(), preview.y(), previewPixel());
        renderCamera(graphics, preview.x(), preview.y(), previewPixel());
        for (int i = 0; i < CasePattern.values().length; i++) {
            Area area = sample(i);
            if (i == phoneCase.pattern()) {
                graphics.fill(area.x() - 1, area.y() - 1, area.x() + area.width() + 1, area.y() + area.height() + 1, Theme.text());
            }
            renderSample(graphics, phoneCase, CasePattern.values()[i], area);
        }
        PhoneDraw.button(graphics, drawArea(), Component.translatable("phonecraft.case.draw"), mouseX, mouseY);
        for (int i = 0; i < 2; i++) {
            Area tab = tab(i);
            boolean chosen = choosingPatternColor == (i == 1);
            PhoneDraw.panel(graphics, tab.x(), tab.y(), tab.width(), tab.height(), chosen ? Theme.accent() : Theme.surface(), chosen ? Theme.accentShade() : Theme.shade());
            graphics.fill(tab.x() + 4, tab.y() + 4, tab.x() + 11, tab.y() + 11, 0xFF000000 | (i == 0 ? phoneCase.color() : phoneCase.patternColor()));
            PhoneDraw.text(graphics, Component.translatable(i == 1 ? "phonecraft.case.pattern" : isCamera() ? "phonecraft.cameras.look.color" : "phonecraft.case.color"),
                    tab.x() + 14, tab.y() + 4, tab.width() - 16, chosen ? Theme.onAccent() : Theme.text());
        }
        picker().render(graphics, colorsTop() + ROW + 2);
    }

    private static void renderBack(GuiGraphics graphics, PhoneCase phoneCase, Back back, int left, int top, int size) {
        for (int y = 0; y < back.height; y++) {
            for (int x = 0; x < back.width; x++) {
                graphics.fill(left + x * size, top + y * size, left + (x + 1) * size, top + (y + 1) * size, 0xFF000000 | phoneCase.colorAt(back, x, y));
            }
        }
    }

    /** Where the camera of the device looks through the case. */
    private void renderCamera(GuiGraphics graphics, int left, int top, int size) {
        if (isCamera()) {
            return;
        }
        // From the item models: the distance from the edges, and how large it is there.
        float x = back == Back.PHONE ? 0.5F / 0.7F : 1.5F / 0.8F;
        float y = back == Back.PHONE ? 1 / 0.7F : 1.2F / 0.79F;
        float width = back == Back.PHONE ? 2.5F / 0.7F : 2 / 0.8F;
        int cameraLeft = left + Math.round(x * size);
        int cameraTop = top + Math.round(y * size);
        int end = Math.round(width * size);
        graphics.fill(cameraLeft, cameraTop, cameraLeft + end, cameraTop + end, 0xFF0D0F14);
        graphics.fill(cameraLeft + end / 6, cameraTop + end / 6, cameraLeft + end / 2, cameraTop + end / 2, 0xFF3D8EE0);
    }

    private static void renderSample(GuiGraphics graphics, PhoneCase phoneCase, CasePattern pattern, Area area) {
        graphics.fill(area.x(), area.y(), area.x() + area.width(), area.y() + area.height(), 0xFF000000 | phoneCase.color());
        for (int y = 0; y < area.height(); y++) {
            for (int x = 0; x < area.width(); x++) {
                if (pattern.covers(x, y, area.width(), area.height())) {
                    graphics.fill(area.x() + x, area.y() + y, area.x() + x + 1, area.y() + y + 1, 0xFF000000 | phoneCase.patternColor());
                }
            }
        }
    }

    private void renderCanvas(GuiGraphics graphics, PhoneCase phoneCase, int mouseX, int mouseY) {
        Area canvas = canvas();
        int size = pixelSize();
        graphics.fill(canvas.x() - 1, canvas.y() - 1, canvas.x() + canvas.width() + 1, canvas.y() + canvas.height() + 1, Theme.edge());
        renderBack(graphics, phoneCase, back, canvas.x(), canvas.y(), size);
        renderCamera(graphics, canvas.x(), canvas.y(), size);
        if (canvas.contains(mouseX, mouseY)) {
            int x = canvas.x() + (mouseX - canvas.x()) / size * size;
            int y = canvas.y() + (mouseY - canvas.y()) / size * size;
            graphics.fill(x, y, x + size, y + size, 0x80FFFFFF);
        }
        for (int i = 0; i < PhoneCase.PALETTE.length; i++) {
            Area area = paletteArea(i);
            if (brush == Character.forDigit(i, 16)) {
                graphics.fill(area.x() - 1, area.y() - 1, area.x() + area.width() + 1, area.y() + area.height() + 1, Theme.text());
            }
            graphics.fill(area.x(), area.y(), area.x() + area.width(), area.y() + area.height(), 0xFF000000 | PhoneCase.PALETTE[i]);
        }
        Area erase = toolArea(0);
        if (brush == PhoneCase.EMPTY) {
            graphics.fill(erase.x() - 1, erase.y() - 1, erase.x() + erase.width() + 1, erase.y() + erase.height(), Theme.text());
        }
        PhoneDraw.button(graphics, erase, Component.translatable("phonecraft.case.erase"), mouseX, mouseY);
        PhoneDraw.button(graphics, toolArea(1), Component.translatable("phonecraft.case.clear"), mouseX, mouseY);
    }

    // Input

    public void mouseClicked(double x, double y) {
        if (drawing) {
            clickCanvas(x, y);
            return;
        }
        PhoneCase phoneCase = stored();
        if (onArea().contains(x, y) && !isCamera()) {
            RingtonePlayer.tap();
            save(phoneCase.withOn(!phoneCase.on()));
        } else if (drawArea().contains(x, y)) {
            RingtonePlayer.tap();
            drawing = true;
        } else if (picker().clicked(x, y, colorsTop() + ROW + 2)) {
            save(shown().withOn(true));
        }
        for (int i = 0; i < CasePattern.values().length; i++) {
            if (sample(i).contains(x, y)) {
                RingtonePlayer.tap();
                save(phoneCase.withPattern(i).withOn(true));
            }
        }
        for (int i = 0; i < 2; i++) {
            if (tab(i).contains(x, y)) {
                RingtonePlayer.tap();
                choosingPatternColor = i == 1;
                picker = null;
            }
        }
    }

    private void clickCanvas(double x, double y) {
        for (int i = 0; i < PhoneCase.PALETTE.length; i++) {
            if (paletteArea(i).contains(x, y)) {
                RingtonePlayer.tap();
                brush = Character.forDigit(i, 16);
            }
        }
        if (toolArea(0).contains(x, y)) {
            RingtonePlayer.tap();
            brush = PhoneCase.EMPTY;
        } else if (toolArea(1).contains(x, y)) {
            RingtonePlayer.tap();
            save(stored().withDrawing(""));
        } else if (canvas().contains(x, y)) {
            pixels = stored().drawing().toCharArray();
            if (pixels.length != back.pixels()) {
                pixels = new char[back.pixels()];
                Arrays.fill(pixels, PhoneCase.EMPTY);
            }
            mouseX = x;
            mouseY = y;
            paint(x, y);
        }
    }

    public boolean mouseDragged(double moveX, double moveY) {
        if (pixels == null) {
            return !drawing && picker().dragged(moveX);
        }
        // Every place on the way, because the mouse can cross several pixels at once.
        int steps = Math.max(1, (int) Math.ceil(Math.max(Math.abs(moveX), Math.abs(moveY))));
        for (int i = 1; i <= steps; i++) {
            paint(mouseX + moveX * i / steps, mouseY + moveY * i / steps);
        }
        mouseX += moveX;
        mouseY += moveY;
        return true;
    }

    private void paint(double x, double y) {
        if (canvas().contains(x, y)) {
            int column = (int) (x - canvas().x()) / pixelSize();
            int row = (int) (y - canvas().y()) / pixelSize();
            pixels[row * back.width + column] = brush;
        }
    }

    public void mouseReleased() {
        if (pixels != null) {
            PhoneCase drawn = shown().withOn(true);
            pixels = null;
            save(drawn);
        } else if (picker != null && picker.released()) {
            save(shown().withOn(true));
        }
    }

    /** Returns false when the page itself is to close. */
    public boolean back() {
        boolean wasDrawing = drawing;
        drawing = false;
        return wasDrawing;
    }

    // Places

    private static Area onArea() {
        return new Area(MARGIN, TOP, AppArea.width() - 2 * MARGIN, ROW);
    }

    private Area preview() {
        return new Area(MARGIN + 4, PREVIEW_TOP, back.width * previewPixel(), back.height * previewPixel());
    }

    private int previewPixel() {
        return isCamera() ? 3 : PIXEL;
    }

    private int samplesLeft() {
        return preview().x() + preview().width() + 10;
    }

    private int sampleColumns() {
        return Math.min(CasePattern.values().length, (AppArea.width() - MARGIN - samplesLeft() + SAMPLE_GAP) / (SAMPLE_WIDTH + SAMPLE_GAP));
    }

    private Area sample(int index) {
        int columns = sampleColumns();
        return new Area(samplesLeft() + index % columns * (SAMPLE_WIDTH + SAMPLE_GAP), PREVIEW_TOP + index / columns * (SAMPLE_HEIGHT + SAMPLE_GAP - 1),
                SAMPLE_WIDTH, SAMPLE_HEIGHT);
    }

    private Area drawArea() {
        Area preview = preview();
        if (isCamera()) {
            return new Area(MARGIN, preview.y() + preview.height() + 8, preview.width() + 8, 18);
        }
        return new Area(samplesLeft(), preview.y() + preview.height() - 15, AppArea.width() - MARGIN - samplesLeft(), 18);
    }

    private int colorsTop() {
        Area lastSample = sample(CasePattern.values().length - 1);
        return isCamera() ? Math.max(drawArea().y() + drawArea().height(), lastSample.y() + lastSample.height()) + 5 : PREVIEW_TOP + preview().height() + 9;
    }

    private Area tab(int index) {
        int width = (AppArea.width() - 2 * MARGIN - 2) / 2;
        return new Area(MARGIN + index * (width + 2), colorsTop(), width, 16);
    }

    private int pixelSize() {
        return Math.min((AppArea.height() - TOP - 4) / back.height, (AppArea.width() - PALETTE_WIDTH - 3 * MARGIN) / back.width);
    }

    private Area canvas() {
        int size = pixelSize();
        int room = AppArea.width() - PALETTE_WIDTH - 2 * MARGIN;
        return new Area(MARGIN + (room - back.width * size) / 2, TOP + (AppArea.height() - TOP - back.height * size) / 2, back.width * size, back.height * size);
    }

    private static Area paletteArea(int index) {
        int height = Math.min(14, (AppArea.height() - TOP - 2 * TOOL - 6) / PALETTE_ROWS);
        return new Area(AppArea.width() - MARGIN - PALETTE_WIDTH + index / PALETTE_ROWS * (PALETTE_WIDTH / 2), TOP + 1 + index % PALETTE_ROWS * height,
                PALETTE_WIDTH / 2 - 1, height - 1);
    }

    private static Area toolArea(int index) {
        return new Area(AppArea.width() - MARGIN - PALETTE_WIDTH, AppArea.height() - (2 - index) * (TOOL + 1), PALETTE_WIDTH, TOOL);
    }
}
