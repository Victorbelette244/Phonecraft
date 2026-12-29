package com.phonecraft.client.music;

import com.phonecraft.music.Track;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.JukeboxPlayable;
import net.minecraft.world.item.JukeboxSong;

/** The music discs of the game, also those of other mods and data packs, and how tracks look. */
public final class MusicDiscs {
    private static List<Track> discs = List.of();
    private static ClientLevel level;
    /** The items by the id of their song, in the order of the creative menu. */
    private static final Map<String, Item> ITEMS = new HashMap<>();

    private MusicDiscs() {}

    /** All discs, by title. */
    public static List<Track> all() {
        ClientLevel now = Minecraft.getInstance().level;
        if (now != level && now != null) {
            level = now;
            List<Track> found = new ArrayList<>();
            now.registryAccess().registryOrThrow(Registries.JUKEBOX_SONG).entrySet().forEach(entry -> {
                JukeboxSong song = entry.getValue();
                String[] names = names(song.description().getString());
                found.add(new Track(entry.getKey().location().toString(), names[1], names[0],
                        Math.clamp((long) (song.lengthInSeconds() * 1000), Track.MIN_MILLIS, Track.MAX_MILLIS)));
            });
            found.sort(Comparator.comparing(Track::title, String.CASE_INSENSITIVE_ORDER));
            discs = List.copyOf(found);
            ITEMS.clear();
            for (Item item : BuiltInRegistries.ITEM) {
                JukeboxPlayable playable = item.components().get(DataComponents.JUKEBOX_PLAYABLE);
                if (playable != null) {
                    ITEMS.putIfAbsent(playable.song().key().location().toString(), item);
                }
            }
        }
        return discs;
    }

    /** The artist and the title. Discs are described as "artist - title". */
    private static String[] names(String description) {
        int dash = description.indexOf(" - ");
        return dash < 0 ? new String[] {"", description} : new String[] {description.substring(0, dash), description.substring(dash + 3)};
    }

    private static Track named(Track track) {
        return track.isDisc() ? all().stream().filter(disc -> disc.id().equals(track.id())).findFirst().orElse(track) : track;
    }

    public static String title(Track track) {
        String title = named(track).title();
        return title.isEmpty() ? track.id() : title;
    }

    public static String artist(Track track) {
        return named(track).artist();
    }

    /** The picture of its disc. A song that a player added looks like one of the discs, always the same one. Null if there are none. */
    public static TextureAtlasSprite sprite(Track track) {
        List<Track> all = all();
        Item item = ITEMS.get(track.id());
        if (item == null && !all.isEmpty()) {
            item = ITEMS.get(all.get(Math.floorMod(track.id().hashCode(), all.size())).id());
        }
        return item == null ? null : Minecraft.getInstance().getItemRenderer().getItemModelShaper().getItemModel(item).getParticleIcon();
    }

    /** The strongest color of its disc. */
    public static int color(Track track) {
        TextureAtlasSprite sprite = sprite(track);
        int best = 0xFF4AA3C8;
        int strongest = 40;
        for (int i = 0; sprite != null && i < sprite.contents().width() * sprite.contents().height(); i++) {
            int abgr = sprite.getPixelRGBA(0, i % sprite.contents().width(), i / sprite.contents().width());
            int red = abgr & 0xFF;
            int green = abgr >> 8 & 0xFF;
            int blue = abgr >> 16 & 0xFF;
            int strength = Math.max(red, Math.max(green, blue)) - Math.min(red, Math.min(green, blue));
            if (abgr >>> 24 > 128 && strength > strongest) {
                strongest = strength;
                best = 0xFF000000 | red << 16 | green << 8 | blue;
            }
        }
        return best;
    }
}
