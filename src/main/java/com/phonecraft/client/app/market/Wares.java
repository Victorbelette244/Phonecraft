package com.phonecraft.client.app.market;

import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.Theme;
import com.phonecraft.data.Offer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/** Draws items and prices for the pages of Minemazon. */
final class Wares {
    private static final ResourceLocation DIAMOND = ResourceLocation.withDefaultNamespace("textures/item/diamond.png");
    private static final int DIAMOND_SIZE = 8;
    /** Items stick out of the page. What covers a list that scrolls has to be in front of them. */
    static final int IN_FRONT = 300;

    private Wares() {}

    static void item(GuiGraphics graphics, ItemStack item, int x, int y, int scale) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale(scale, scale, 1);
        graphics.renderItem(item, 0, 0);
        graphics.renderItemDecorations(Minecraft.getInstance().font, item, 0, 0, "");
        graphics.pose().popPose();
    }

    /** Draws a text, a diamond and an amount after each other, and returns where they end. */
    static int price(GuiGraphics graphics, Component before, int amount, int x, int y, int color) {
        int at = x;
        if (!before.getString().isEmpty()) {
            PhoneDraw.text(graphics, before, at, y, AppArea.width(), color);
            at += PhoneDraw.width(before) + 3;
        }
        graphics.blit(DIAMOND, at, y, DIAMOND_SIZE, DIAMOND_SIZE, 0, 0, 16, 16, 16, 16);
        at += DIAMOND_SIZE + 2;
        Component number = Component.literal(String.valueOf(amount));
        PhoneDraw.text(graphics, number, at, y, AppArea.width(), color);
        return at + PhoneDraw.width(number);
    }

    /** Such as "16 for", before the price. */
    static Component amount(Offer offer) {
        return Component.translatable("phonecraft.market.for", offer.each());
    }

    /** What the game says about an item below its name, such as enchantments. */
    static List<Component> about(ItemStack item) {
        Minecraft minecraft = Minecraft.getInstance();
        List<Component> lines = item.getTooltipLines(Item.TooltipContext.of(minecraft.level), minecraft.player, TooltipFlag.NORMAL);
        List<Component> about = new ArrayList<>(lines.subList(Math.min(1, lines.size()), lines.size()));
        about.removeIf(line -> line.getString().isBlank());
        if (item.isDamaged()) {
            about.addFirst(Component.translatable("item.durability", item.getMaxDamage() - item.getDamageValue(), item.getMaxDamage()));
        }
        return about;
    }

    static void tab(GuiGraphics graphics, Area area, Component label, boolean chosen, int mouseX, int mouseY) {
        PhoneDraw.panel(graphics, area.x(), area.y(), area.width(), area.height(),
                chosen ? Theme.accent() : area.contains(mouseX, mouseY) ? Theme.hover() : Theme.surface(), chosen ? Theme.accentShade() : Theme.shade());
        PhoneDraw.centered(graphics, label, area.x() + area.width() / 2, area.y() + (area.height() - 9) / 2, area.width() - 4,
                chosen ? Theme.onAccent() : Theme.text(), false);
    }
}
