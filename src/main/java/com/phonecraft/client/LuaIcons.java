package com.phonecraft.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.phonecraft.PhoneCraft;
import com.phonecraft.data.AppInfo;
import com.phonecraft.lua.AppManifest;
import com.phonecraft.lua.PixelArt;
import com.phonecraft.network.StoreService;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/** Icons of Lua apps. An app that draws none gets a plain tile, in a color of its own. */
public final class LuaIcons {
    private static final ResourceLocation LOADING = PhoneCraft.id("textures/app/lua.png");
    private static final ResourceLocation CAMERAS = PhoneCraft.id("textures/app/cameras.png");
    private static final ResourceLocation VERSUS = PhoneCraft.id("textures/app/versus.png");
    private static final String TILE_COLORS = "24689cde";
    private static final List<String> PLAIN = List.of(
            "..############..", ".##############.", "################", "################", "################",
            "####7######7####", "###7########7###", "##7##########7##", "##7##########7##", "###7########7###",
            "####7######7####", "################", "################", "################", ".55555555555555.", "..555555555555..");

    private static final Map<String, ResourceLocation> ICONS = new HashMap<>();

    private LuaIcons() {}

    public static ResourceLocation of(AppInfo app) {
        if (app.hash().equals(StoreService.CAMERAS_HASH)) {
            return CAMERAS;
        }
        if (app.hash().equals(StoreService.VERSUS_HASH)) {
            return VERSUS;
        }
        ResourceLocation icon = ICONS.get(app.hash());
        if (icon != null) {
            return icon;
        }
        String source = ClientPhone.source(app.hash());
        if (source == null) {
            return LOADING;
        }
        NativeImage image = app.hash().equals(StoreService.SLIME_HASH) ? SlimeIcon.draw() : null;
        ResourceLocation id = PhoneCraft.id("lua_icon/" + app.hash());
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(image == null ? draw(app, source) : image));
        ICONS.put(app.hash(), id);
        return id;
    }

    private static NativeImage draw(AppInfo app, String source) {
        List<String> rows = AppManifest.parse(source, app.name()).icon();
        if (rows.isEmpty()) {
            rows = PLAIN;
        }
        char tile = TILE_COLORS.charAt(Math.floorMod(app.name().hashCode(), TILE_COLORS.length()));
        NativeImage image = new NativeImage(AppManifest.ICON_SIZE, AppManifest.ICON_SIZE, true);
        for (int y = 0; y < rows.size(); y++) {
            for (int x = 0; x < AppManifest.ICON_SIZE; x++) {
                char pixel = rows.get(y).charAt(x);
                int argb = PixelArt.color(pixel == '#' ? tile : pixel);
                image.setPixelRGBA(x, y, argb & 0xFF00FF00 | argb >> 16 & 0xFF | (argb & 0xFF) << 16);
            }
        }
        return image;
    }

    static void clear() {
        ICONS.values().forEach(Minecraft.getInstance().getTextureManager()::release);
        ICONS.clear();
    }
}
