package com.phonecraft.client.camera;

import com.phonecraft.camera.CameraLook;
import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.client.app.settings.CasePage;
import com.phonecraft.data.PhoneCase;
import com.phonecraft.data.PhoneCase.Back;
import com.phonecraft.network.Packets;
import com.phonecraft.network.Packets.UseCameras.Action;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/** Where the owner of a camera changes how it looks: like new, in their own colors, or camouflaged as a block. */
final class LookPage {
    private static final int MARGIN = 5;
    private static final int TOP = 20;
    private static final int MATCH_TOP = TOP + 24;
    private static final int GRID_TOP = MATCH_TOP + 24;
    private static final int CELL = 20;
    private static final int SCROLL = 18;

    private enum Tab { NEW, COLORS, BLOCK }

    private final UUID camera;
    private final CasePage colors = new CasePage(Back.CAMERA, () -> look().colors(), changed -> save(look().withColors(changed.withOn(true))));
    /** What the server said last, and what it is with the changes made here since. */
    private CameraLook known;
    private CameraLook look;
    private Tab tab;
    private int scroll;

    LookPage(Packets.CameraInfo info) {
        camera = info.id();
        known = info.look();
        look = known;
        tab = current();
    }

    private CameraLook look() {
        return look;
    }

    private Tab current() {
        return look.block().isPresent() ? Tab.BLOCK : look.colors().on() ? Tab.COLORS : Tab.NEW;
    }

    private void save(CameraLook changed) {
        look = changed;
        ClientPhone.styleCamera(camera, changed);
    }

    /** The blocks that the player carries. */
    private static List<BlockState> blocks() {
        List<BlockState> blocks = new ArrayList<>();
        for (ItemStack stack : Minecraft.getInstance().player.getInventory().items) {
            if (stack.getItem() instanceof BlockItem item) {
                BlockState state = item.getBlock().defaultBlockState();
                if (CameraLook.canBe(state) && !blocks.contains(state)) {
                    blocks.add(state);
                }
            }
        }
        return blocks;
    }

    private static Area tabArea(Tab tab) {
        int width = (AppArea.width() - 2 * MARGIN - 4) / 3;
        return new Area(MARGIN + tab.ordinal() * (width + 2), TOP, width, 17);
    }

    private static Area matchArea() {
        return new Area(MARGIN, MATCH_TOP, AppArea.width() - 2 * MARGIN, 18);
    }

    private static int columns() {
        return (AppArea.width() - 2 * MARGIN) / CELL;
    }

    private static Area cell(int index) {
        return new Area(MARGIN + index % columns() * CELL, GRID_TOP + index / columns() * CELL, CELL - 1, CELL - 1);
    }

    private static int gridBottom() {
        return GRID_TOP + (blocks().size() + columns() - 1) / columns() * CELL;
    }

    private int height() {
        return switch (tab) {
            case NEW -> 0;
            case COLORS -> colors.height();
            case BLOCK -> gridBottom() + 50;
        };
    }

    void render(GuiGraphics graphics, Packets.CameraInfo info, int mouseX, int shownY) {
        if (!info.look().equals(known)) {
            known = info.look();
            look = known;
        }
        scroll = Math.clamp(scroll, 0, Math.max(0, height() - AppArea.height()));
        int mouseY = shownY < TOP - 4 ? shownY : shownY + scroll;
        graphics.pose().pushPose();
        graphics.pose().translate(0, -scroll, 0);
        if (tab == Tab.COLORS) {
            colors.render(graphics, mouseX, mouseY);
        }
        if (tab != Tab.COLORS || !colors.isDrawing()) {
            for (Tab each : Tab.values()) {
                Area area = tabArea(each);
                boolean chosen = each == tab;
                PhoneDraw.panel(graphics, area.x(), area.y(), area.width(), area.height(), chosen ? Theme.accent() : area.contains(mouseX, mouseY) ? Theme.hover() : Theme.surface(),
                        chosen ? Theme.accentShade() : Theme.shade());
                PhoneDraw.centered(graphics, Component.translatable("phonecraft.cameras.look." + each.name().toLowerCase(Locale.ROOT)),
                        area.x() + area.width() / 2, area.y() + 4, area.width() - 2, chosen ? Theme.onAccent() : Theme.text(), false);
            }
        }
        if (tab == Tab.NEW) {
            lines(graphics, "phonecraft.cameras.look.new_text", MATCH_TOP);
        } else if (tab == Tab.BLOCK) {
            renderBlocks(graphics, mouseX, mouseY);
        }
        graphics.pose().popPose();
        PhoneDraw.header(graphics, Component.translatable("phonecraft.cameras.look"));
    }

    private void renderBlocks(GuiGraphics graphics, int mouseX, int mouseY) {
        PhoneDraw.button(graphics, matchArea(), Component.translatable("phonecraft.cameras.look.match"), mouseX, mouseY);
        List<BlockState> blocks = blocks();
        for (int i = 0; i < blocks.size(); i++) {
            Area area = cell(i);
            BlockState state = blocks.get(i);
            boolean chosen = look.block().filter(worn -> worn.is(state.getBlock())).isPresent();
            PhoneDraw.panel(graphics, area.x(), area.y(), area.width(), area.height(), chosen ? Theme.accent() : area.contains(mouseX, mouseY) ? Theme.hover() : Theme.surface(),
                    chosen ? Theme.accentShade() : Theme.shade());
            graphics.renderItem(new ItemStack(state.getBlock()), area.x() + 1, area.y() + 1);
        }
        int y = gridBottom() + 3;
        if (look.block().isPresent()) {
            PhoneDraw.text(graphics, Component.translatable("phonecraft.cameras.look.now", look.block().get().getBlock().getName()), MARGIN, y, AppArea.width() - 2 * MARGIN, Theme.text());
            y += 11;
        }
        lines(graphics, "phonecraft.cameras.look.block_text", y);
    }

    private static void lines(GuiGraphics graphics, String key, int y) {
        for (var line : PhoneDraw.wrap(Component.translatable(key).getString(), AppArea.width() - 2 * MARGIN)) {
            PhoneDraw.line(graphics, line, MARGIN, y, Theme.muted());
            y += 9;
        }
    }

    void mouseClicked(double x, double shownY) {
        if (shownY < TOP - 4) {
            return;
        }
        double y = shownY + scroll;
        if (tab == Tab.COLORS && colors.isDrawing()) {
            colors.mouseClicked(x, y);
            return;
        }
        for (Tab each : Tab.values()) {
            if (tabArea(each).contains(x, y)) {
                RingtonePlayer.tap();
                open(each);
                return;
            }
        }
        if (tab == Tab.COLORS) {
            colors.mouseClicked(x, y);
        } else if (tab == Tab.BLOCK) {
            clickBlocks(x, y);
        }
    }

    /** The first two change the camera at once, but for the last one the player has to choose a block. */
    private void open(Tab chosen) {
        tab = chosen;
        scroll = 0;
        if (chosen != Tab.BLOCK && current() != chosen) {
            PhoneCase phoneCase = look.colors().withOn(chosen == Tab.COLORS);
            save(look.withColors(phoneCase));
        }
    }

    private void clickBlocks(double x, double y) {
        if (matchArea().contains(x, y)) {
            RingtonePlayer.tap();
            ClientPhone.useCameras(Action.MATCH_WALL, camera, "", null);
            return;
        }
        List<BlockState> blocks = blocks();
        for (int i = 0; i < blocks.size(); i++) {
            if (cell(i).contains(x, y)) {
                RingtonePlayer.tap();
                save(look.withBlock(Optional.of(blocks.get(i))));
            }
        }
    }

    void mouseScrolled(double amount) {
        scroll -= (int) (amount * SCROLL);
    }

    boolean mouseDragged(double moveX, double moveY) {
        return tab == Tab.COLORS && colors.mouseDragged(moveX, moveY);
    }

    void mouseReleased() {
        colors.mouseReleased();
    }

    /** Returns false when the page itself is to close. */
    boolean back() {
        return tab == Tab.COLORS && colors.back();
    }
}
