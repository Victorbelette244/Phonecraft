package com.phonecraft.client;

import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/** What the game shows at the bottom, such as the hotbar and the hearts. Pieces of it would stick out behind a device up close. */
public final class GameHud {
    /** A screen that hides it, and the player's hand. */
    public interface Hidden {}

    private static final Set<ResourceLocation> LAYERS = Set.of(VanillaGuiLayers.HOTBAR, VanillaGuiLayers.SELECTED_ITEM_NAME,
            VanillaGuiLayers.EXPERIENCE_BAR, VanillaGuiLayers.EXPERIENCE_LEVEL, VanillaGuiLayers.JUMP_METER, VanillaGuiLayers.PLAYER_HEALTH,
            VanillaGuiLayers.ARMOR_LEVEL, VanillaGuiLayers.FOOD_LEVEL, VanillaGuiLayers.AIR_LEVEL, VanillaGuiLayers.VEHICLE_HEALTH);

    private GameHud() {}

    static void register(IEventBus bus) {
        bus.addListener((RenderGuiLayerEvent.Pre event) -> {
            if (isHidden() && LAYERS.contains(event.getName())) {
                event.setCanceled(true);
            }
        });
    }

    static boolean isHidden() {
        return Minecraft.getInstance().screen instanceof Hidden;
    }
}
