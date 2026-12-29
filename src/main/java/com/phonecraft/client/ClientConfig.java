package com.phonecraft.client;

import net.neoforged.neoforge.common.ModConfigSpec;

/** config/phonecraft-client.toml: choices of this player on this computer. */
public final class ClientConfig {
    /** Where the phone in the offhand shows. */
    public enum Corner {
        TOP_LEFT(false, false),
        TOP_RIGHT(true, false),
        BOTTOM_LEFT(false, true),
        BOTTOM_RIGHT(true, true),
        OFF(false, false);

        final boolean right;
        final boolean bottom;

        Corner(boolean right, boolean bottom) {
            this.right = right;
            this.bottom = bottom;
        }
    }

    public static final ModConfigSpec.EnumValue<Corner> CORNER;
    /** In percent. */
    public static final ModConfigSpec.IntValue CORNER_SIZE;
    /** Whether devices show flat up close, as they did before they were models that turn. */
    public static final ModConfigSpec.BooleanValue LEGACY_PHONE;
    /** Whether a route of the Maps app shows in the world. */
    public static final ModConfigSpec.BooleanValue ROUTE_ARROWS;
    public static final ModConfigSpec.BooleanValue FLASHLIGHT_SHADOWS;
    public static final ModConfigSpec.IntValue FLASHLIGHTS;
    /** The name of the microphone for calls, or an empty text for the one that the system prefers. */
    public static final ModConfigSpec.ConfigValue<String> MICROPHONE;
    /** In percent. */
    public static final ModConfigSpec.IntValue CALL_VOLUME;
    /** From 0 to 10. */
    public static final ModConfigSpec.IntValue MUSIC_VOLUME;
    private static final int MAX_CALL_VOLUME = 200;
    private static final int CALL_VOLUME_STEP = 10;
    private static final int CORNER_SIZE_STEP = 25;
    static final ModConfigSpec SPEC;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        CORNER = builder.comment("The corner of the screen that shows the phone in the offhand, or OFF.").defineEnum("corner", Corner.TOP_LEFT);
        CORNER_SIZE = builder.comment("The size of the phone in that corner, in percent.").defineInRange("cornerSize", 100, 50, 250);
        LEGACY_PHONE = builder.comment("Show the phone, tablet and Screen as a flat picture when you use them, like before version 0.30.0, instead of as a 3D model that turns a little to the mouse.")
                .define("legacyPhone", false);
        ROUTE_ARROWS = builder.comment("Show arrows in the world along a route of the Maps app.").define("routeArrows", true);
        FLASHLIGHT_SHADOWS = builder.comment("Let the flashlights of phones and tablets cast shadows. Switching it off helps slow computers.").define("flashlightShadows", true);
        FLASHLIGHTS = builder.comment("How many flashlights shine at once, the nearest first. 0 switches them all off for you.").defineInRange("flashlights", 4, 0, 16);
        MICROPHONE = builder.comment("The microphone for calls. Leave it empty for the one that the system prefers.").define("microphone", "");
        CALL_VOLUME = builder.comment("How loud voices are in calls, in percent.").defineInRange("callVolume", 100, 0, MAX_CALL_VOLUME);
        MUSIC_VOLUME = builder.comment("How loud the Music app plays on a phone, from 0 to 10.").defineInRange("musicVolume", 7, 0, 10);
        SPEC = builder.build();
    }

    private ClientConfig() {}

    /** Goes to the next corner, and after the last one to off. */
    public static void nextCorner() {
        CORNER.set(Corner.values()[(CORNER.get().ordinal() + 1) % Corner.values().length]);
        CORNER.save();
    }

    public static void showRouteArrows(boolean shown) {
        ROUTE_ARROWS.set(shown);
        ROUTE_ARROWS.save();
    }

    public static void openLegacyPhone(boolean legacy) {
        LEGACY_PHONE.set(legacy);
        LEGACY_PHONE.save();
    }

    public static void changeCornerSize(int steps) {
        CORNER_SIZE.set(Math.clamp(CORNER_SIZE.get() + steps * CORNER_SIZE_STEP, 50, 250));
        CORNER_SIZE.save();
    }

    public static void setMusicVolume(int volume) {
        MUSIC_VOLUME.set(volume);
        MUSIC_VOLUME.save();
    }

    public static void setMicrophone(String name) {
        MICROPHONE.set(name);
        MICROPHONE.save();
    }

    public static void changeCallVolume(int steps) {
        CALL_VOLUME.set(Math.clamp(CALL_VOLUME.get() + steps * CALL_VOLUME_STEP, 0, MAX_CALL_VOLUME));
        CALL_VOLUME.save();
    }
}
