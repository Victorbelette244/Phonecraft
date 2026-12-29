package com.phonecraft.client.app.market;

import com.phonecraft.PhoneItem;
import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.Device;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.PhoneTextField;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.data.Goods;
import com.phonecraft.data.Market;
import com.phonecraft.network.Packets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/** Offers something from the inventory: first which item, then how many for how much. */
final class SellPage {
    private static final int GRID_TOP = 31;
    private static final int CELL = 22;

    /** The numbers to fill in: how many a buyer gets at once, for how many diamonds, and how many times that is for sale. */
    private enum Field { EACH, PRICE, SALES }

    private final Runnable onOffered;
    private final PhoneTextField[] fields = new PhoneTextField[Field.values().length];
    private Field focus = Field.PRICE;
    /** The slot of the chosen item, and the item as it was then. */
    private int slot;
    private ItemStack chosen = ItemStack.EMPTY;
    private int scroll;

    SellPage(Runnable onOffered) {
        this.onOffered = onOffered;
        for (int i = 0; i < fields.length; i++) {
            fields[i] = new PhoneTextField(6, true, Component.literal("0"));
        }
    }

    void reset() {
        chosen = ItemStack.EMPTY;
        scroll = 0;
    }

    private static Inventory inventory() {
        return Minecraft.getInstance().player.getInventory();
    }

    /** The first slot of every kind of item that the player has, except the device that this runs on. */
    private static List<Integer> slots() {
        List<ItemStack> items = inventory().items;
        String own = Device.current().numberInUse();
        List<Integer> slots = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            ItemStack stack = items.get(i);
            if (!stack.isEmpty() && PhoneItem.number(stack).filter(own::equals).isEmpty()
                    && slots.stream().noneMatch(other -> ItemStack.isSameItemSameComponents(items.get(other), stack))) {
                slots.add(i);
            }
        }
        return slots;
    }

    private static int columns() {
        return (AppArea.width() - 8) / CELL;
    }

    private Area cell(int index) {
        int left = (AppArea.width() - columns() * CELL) / 2;
        return new Area(left + index % columns() * CELL, GRID_TOP + index / columns() * CELL - scroll, CELL - 1, CELL - 1);
    }

    /** The label of a field starts here, and what can be clicked is below it. */
    private static Area fieldArea(Field field) {
        return AppArea.isShort() ? new Area(AppArea.width() / 2 + 2, 17 + field.ordinal() * 24, AppArea.width() / 2 - 6, 24)
                : new Area(5, 42 + field.ordinal() * 26, AppArea.width() - 10, 26);
    }

    private static Area boxArea(Field field) {
        Area all = fieldArea(field);
        return new Area(all.x() + 18, all.y() + 9, all.width() - 36, 15);
    }

    private static Area lessArea(Field field) {
        Area all = fieldArea(field);
        return new Area(all.x(), all.y() + 9, 16, 15);
    }

    private static Area moreArea(Field field) {
        Area all = fieldArea(field);
        return new Area(all.x() + all.width() - 16, all.y() + 9, 16, 15);
    }

    private static Area offerArea(int bottom) {
        return AppArea.isShort() ? new Area(5, bottom - 20, AppArea.width() / 2 - 8, 18) : new Area(5, bottom - 20, AppArea.width() - 10, 18);
    }

    private int value(Field field) {
        String text = fields[field.ordinal()].text();
        return text.isEmpty() ? 0 : Integer.parseInt(text);
    }

    private void set(Field field, int value) {
        fields[field.ordinal()].set(value <= 0 ? "" : String.valueOf(value));
    }

    private int owned() {
        return Goods.count(inventory(), chosen);
    }

    /** Why this can not be offered, or null if it can. */
    private String problem() {
        long all = (long) value(Field.EACH) * value(Field.SALES);
        return all == 0 ? "phonecraft.market.fill_in" : all > Math.min(owned(), Market.MAX_ITEMS) ? "phonecraft.market.not_enough"
                : value(Field.PRICE) == 0 ? "phonecraft.market.no_price" : null;
    }

    void render(GuiGraphics graphics, int mouseX, int mouseY, int bottom) {
        if (!MarketApp.canTrade()) {
            int y = 40;
            for (var line : PhoneDraw.wrap(Component.translatable("phonecraft.notice.market_in_hand").getString(), AppArea.width() - 20)) {
                PhoneDraw.line(graphics, line, (AppArea.width() - PhoneDraw.width(line)) / 2, y, Theme.muted());
                y += 10;
            }
        } else if (chosen.isEmpty()) {
            renderChoice(graphics, mouseX, mouseY, bottom);
        } else {
            renderForm(graphics, mouseX, mouseY, bottom);
        }
    }

    private void renderChoice(GuiGraphics graphics, int mouseX, int mouseY, int bottom) {
        List<Integer> slots = slots();
        scroll = Math.clamp(scroll, 0, Math.max(0, GRID_TOP + Math.ceilDiv(slots.size(), columns()) * CELL - bottom));
        for (int i = 0; i < slots.size(); i++) {
            Area area = cell(i);
            if (area.y() + CELL > GRID_TOP && area.y() < bottom) {
                ItemStack stack = inventory().items.get(slots.get(i));
                PhoneDraw.row(graphics, area, mouseY >= GRID_TOP && mouseY < bottom && area.contains(mouseX, mouseY));
                Wares.item(graphics, stack, area.x() + 2, area.y() + 1, 1);
                int count = Goods.count(inventory(), stack);
                if (count > 1) {
                    Component text = Component.literal(String.valueOf(count));
                    graphics.pose().pushPose();
                    graphics.pose().translate(0, 0, Wares.IN_FRONT - 50);
                    int x = area.x() + area.width() - PhoneDraw.width(text) - 1;
                    PhoneDraw.text(graphics, text, x + 1, area.y() + 12, CELL, 0xFF14161B);
                    PhoneDraw.text(graphics, text, x, area.y() + 11, CELL, 0xFFFFFFFF);
                    graphics.pose().popPose();
                }
            }
        }
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, Wares.IN_FRONT);
        graphics.fill(0, 16, AppArea.width(), GRID_TOP - 1, Theme.background());
        PhoneDraw.centered(graphics, Component.translatable(slots.isEmpty() ? "phonecraft.market.nothing" : "phonecraft.market.choose"),
                AppArea.width() / 2, 20, AppArea.width() - 8, Theme.muted(), false);
        graphics.pose().popPose();
    }

    private void renderForm(GuiGraphics graphics, int mouseX, int mouseY, int bottom) {
        int textWidth = (AppArea.isShort() ? AppArea.width() / 2 : AppArea.width()) - 30;
        Wares.item(graphics, chosen, 6, 21, 1);
        PhoneDraw.text(graphics, chosen.getHoverName(), 26, 20, textWidth, Theme.text());
        PhoneDraw.text(graphics, Component.translatable("phonecraft.market.you_have", owned()), 26, 30, textWidth, Theme.muted());
        for (Field field : Field.values()) {
            Area all = fieldArea(field);
            PhoneDraw.text(graphics, Component.translatable("phonecraft.market.field." + field.name().toLowerCase(Locale.ROOT)),
                    all.x() + 1, all.y(), all.width(), Theme.muted());
            PhoneDraw.button(graphics, lessArea(field), Component.literal("-"), mouseX, mouseY);
            fields[field.ordinal()].render(graphics, boxArea(field), field == focus);
            PhoneDraw.button(graphics, moreArea(field), Component.literal("+"), mouseX, mouseY);
        }
        String problem = problem();
        int y = AppArea.isShort() ? 42 : 121;
        int width = (AppArea.isShort() ? AppArea.width() / 2 : AppArea.width()) - 10;
        Component summary = problem != null ? Component.translatable(problem) : Component.translatable("phonecraft.market.summary",
                value(Field.EACH) * value(Field.SALES), String.valueOf((long) value(Field.PRICE) * value(Field.SALES)));
        for (var line : PhoneDraw.wrap(summary.getString(), width)) {
            if (y <= offerArea(bottom).y() - 9) {
                PhoneDraw.line(graphics, line, 6, y, problem != null ? Theme.faint() : Theme.body());
            }
            y += 9;
        }
        PhoneDraw.button(graphics, offerArea(bottom), Component.translatable("phonecraft.market.offer"), mouseX, mouseY);
    }

    void mouseClicked(double x, double y, int bottom) {
        if (!MarketApp.canTrade()) {
            return;
        }
        if (chosen.isEmpty()) {
            List<Integer> slots = slots();
            for (int i = 0; i < slots.size() && y >= GRID_TOP && y < bottom; i++) {
                if (cell(i).contains(x, y)) {
                    RingtonePlayer.tap();
                    choose(slots.get(i));
                    return;
                }
            }
            return;
        }
        for (Field field : Field.values()) {
            if (lessArea(field).contains(x, y) || moreArea(field).contains(x, y)) {
                RingtonePlayer.tap();
                set(field, value(field) + (moreArea(field).contains(x, y) ? 1 : -1));
                focus = field;
            } else if (boxArea(field).contains(x, y)) {
                focus = field;
            }
        }
        if (offerArea(bottom).contains(x, y)) {
            offer();
        }
    }

    /** Fills in to sell everything, a stack at a time. */
    private void choose(int newSlot) {
        slot = newSlot;
        chosen = inventory().items.get(newSlot).copyWithCount(1);
        int each = Math.min(owned(), chosen.getMaxStackSize());
        set(Field.EACH, each);
        set(Field.SALES, owned() / each);
        set(Field.PRICE, 0);
        focus = Field.PRICE;
    }

    private void offer() {
        RingtonePlayer.tap();
        String problem = problem();
        if (problem != null) {
            ClientPhone.showNotice(Component.translatable(problem));
            return;
        }
        if (!ItemStack.isSameItemSameComponents(inventory().items.get(slot), chosen)) {
            // It was moved in the meantime, but there may still be some in another slot.
            slot = slots().stream().filter(other -> ItemStack.isSameItemSameComponents(inventory().items.get(other), chosen)).findFirst().orElse(slot);
        }
        ClientPhone.send(number -> new Packets.SellItem(number, slot, BuiltInRegistries.ITEM.getKey(chosen.getItem()),
                value(Field.EACH), value(Field.PRICE), value(Field.SALES)));
        ClientPhone.openMarket();
        reset();
        onOffered.run();
    }

    void mouseScrolled(double amount) {
        scroll -= (int) (amount * CELL);
    }

    boolean keyPressed(int key) {
        if (chosen.isEmpty()) {
            return false;
        }
        if (key == GLFW.GLFW_KEY_TAB) {
            focus = Field.values()[(focus.ordinal() + 1) % Field.values().length];
            return true;
        }
        return fields[focus.ordinal()].keyPressed(key);
    }

    boolean charTyped(char character) {
        return !chosen.isEmpty() && fields[focus.ordinal()].charTyped(character);
    }

    boolean back() {
        boolean wasOpen = !chosen.isEmpty();
        chosen = ItemStack.EMPTY;
        return wasOpen;
    }
}
