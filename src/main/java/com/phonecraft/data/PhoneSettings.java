package com.phonecraft.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.VarInt;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;

/**
 * What was chosen in a phone's Settings app. Wallpaper and ringtone are indexes into
 * the lists the client draws and plays. A photo covers the wallpaper, which shows until the photo has loaded.
 * Desktop is for a television, which then shows windows instead of the interface of a phone.
 */
public record PhoneSettings(int wallpaper, int ringtone, int volume, boolean tapSounds, boolean sideways, int browserSize,
        int theme, int accent, PhoneCase phoneCase, Optional<UUID> photo, int cursor, boolean desktop) {
    public static final int WALLPAPERS = 6;
    public static final int RINGTONES = 5;
    public static final int MAX_VOLUME = 10;
    /** How large web pages show, in percent. */
    public static final int MIN_BROWSER_SIZE = 50;
    public static final int MAX_BROWSER_SIZE = 200;
    public static final int BROWSER_SIZE_STEP = 25;
    public static final int THEMES = 6;
    /** How the mouse of a laptop can look. */
    public static final int CURSORS = 5;
    /** The color of title bars and buttons, as 0xRRGGBB. */
    public static final int DEFAULT_ACCENT = 0x3D6FB4;
    public static final PhoneSettings DEFAULT = new PhoneSettings(0, 0, 7, true, false, 100, 0, DEFAULT_ACCENT, PhoneCase.NONE,
            Optional.empty(), 0, false);

    public static final Codec<PhoneSettings> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.optionalFieldOf("wallpaper", 0).forGetter(PhoneSettings::wallpaper),
            Codec.INT.optionalFieldOf("ringtone", 0).forGetter(PhoneSettings::ringtone),
            Codec.INT.optionalFieldOf("volume", 7).forGetter(PhoneSettings::volume),
            Codec.BOOL.optionalFieldOf("tap_sounds", true).forGetter(PhoneSettings::tapSounds),
            Codec.BOOL.optionalFieldOf("sideways", false).forGetter(PhoneSettings::sideways),
            Codec.INT.optionalFieldOf("browser_size", 100).forGetter(PhoneSettings::browserSize),
            Codec.INT.optionalFieldOf("theme", 0).forGetter(PhoneSettings::theme),
            Codec.INT.optionalFieldOf("accent", DEFAULT_ACCENT).forGetter(PhoneSettings::accent),
            PhoneCase.CODEC.optionalFieldOf("case", PhoneCase.NONE).forGetter(PhoneSettings::phoneCase),
            UUIDUtil.CODEC.optionalFieldOf("photo").forGetter(PhoneSettings::photo),
            Codec.INT.optionalFieldOf("cursor", 0).forGetter(PhoneSettings::cursor),
            Codec.BOOL.optionalFieldOf("desktop", false).forGetter(PhoneSettings::desktop)
    ).apply(instance, PhoneSettings::new));

    private static final StreamCodec<ByteBuf, Optional<UUID>> PHOTO_STREAM_CODEC = ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC);

    /** Written out, because there are more values than a composite codec takes. */
    public static final StreamCodec<ByteBuf, PhoneSettings> STREAM_CODEC = StreamCodec.of((buffer, settings) -> {
        VarInt.write(buffer, settings.wallpaper);
        VarInt.write(buffer, settings.ringtone);
        VarInt.write(buffer, settings.volume);
        buffer.writeBoolean(settings.tapSounds);
        buffer.writeBoolean(settings.sideways);
        VarInt.write(buffer, settings.browserSize);
        VarInt.write(buffer, settings.theme);
        VarInt.write(buffer, settings.accent);
        PhoneCase.STREAM_CODEC.encode(buffer, settings.phoneCase);
        PHOTO_STREAM_CODEC.encode(buffer, settings.photo);
        VarInt.write(buffer, settings.cursor);
        buffer.writeBoolean(settings.desktop);
    }, buffer -> new PhoneSettings(VarInt.read(buffer), VarInt.read(buffer), VarInt.read(buffer), buffer.readBoolean(),
            buffer.readBoolean(), VarInt.read(buffer), VarInt.read(buffer), VarInt.read(buffer), PhoneCase.STREAM_CODEC.decode(buffer),
            PHOTO_STREAM_CODEC.decode(buffer), VarInt.read(buffer), buffer.readBoolean()));

    /** Clamps everything, because values arrive from other people's clients and from save files. */
    public PhoneSettings {
        wallpaper = Mth.clamp(wallpaper, 0, WALLPAPERS - 1);
        ringtone = Mth.clamp(ringtone, 0, RINGTONES - 1);
        volume = Mth.clamp(volume, 0, MAX_VOLUME);
        browserSize = Mth.clamp(browserSize, MIN_BROWSER_SIZE, MAX_BROWSER_SIZE);
        theme = Mth.clamp(theme, 0, THEMES - 1);
        accent &= 0xFFFFFF;
        cursor = Mth.clamp(cursor, 0, CURSORS - 1);
    }

    /** For a device without a mouse. */
    public PhoneSettings(int wallpaper, int ringtone, int volume, boolean tapSounds, boolean sideways, int browserSize, int theme, int accent,
            PhoneCase phoneCase, Optional<UUID> photo) {
        this(wallpaper, ringtone, volume, tapSounds, sideways, browserSize, theme, accent, phoneCase, photo, 0, false);
    }

    /** Chooses one of the wallpapers that come with the phone. */
    public PhoneSettings withWallpaper(int value) {
        return new PhoneSettings(value, ringtone, volume, tapSounds, sideways, browserSize, theme, accent, phoneCase, Optional.empty(), cursor, desktop);
    }

    /** Chooses a photo as the wallpaper. */
    public PhoneSettings withPhoto(Optional<UUID> value) {
        return new PhoneSettings(wallpaper, ringtone, volume, tapSounds, sideways, browserSize, theme, accent, phoneCase, value, cursor, desktop);
    }

    public PhoneSettings withRingtone(int value) {
        return new PhoneSettings(wallpaper, value, volume, tapSounds, sideways, browserSize, theme, accent, phoneCase, photo, cursor, desktop);
    }

    public PhoneSettings withVolume(int value) {
        return new PhoneSettings(wallpaper, ringtone, value, tapSounds, sideways, browserSize, theme, accent, phoneCase, photo, cursor, desktop);
    }

    public PhoneSettings withTapSounds(boolean value) {
        return new PhoneSettings(wallpaper, ringtone, volume, value, sideways, browserSize, theme, accent, phoneCase, photo, cursor, desktop);
    }

    public PhoneSettings withSideways(boolean value) {
        return new PhoneSettings(wallpaper, ringtone, volume, tapSounds, value, browserSize, theme, accent, phoneCase, photo, cursor, desktop);
    }

    public PhoneSettings withBrowserSize(int value) {
        return new PhoneSettings(wallpaper, ringtone, volume, tapSounds, sideways, value, theme, accent, phoneCase, photo, cursor, desktop);
    }

    public PhoneSettings withTheme(int value) {
        return new PhoneSettings(wallpaper, ringtone, volume, tapSounds, sideways, browserSize, value, accent, phoneCase, photo, cursor, desktop);
    }

    public PhoneSettings withAccent(int value) {
        return new PhoneSettings(wallpaper, ringtone, volume, tapSounds, sideways, browserSize, theme, value, phoneCase, photo, cursor, desktop);
    }

    public PhoneSettings withPhoneCase(PhoneCase value) {
        return new PhoneSettings(wallpaper, ringtone, volume, tapSounds, sideways, browserSize, theme, accent, value, photo, cursor, desktop);
    }

    public PhoneSettings withCursor(int value) {
        return new PhoneSettings(wallpaper, ringtone, volume, tapSounds, sideways, browserSize, theme, accent, phoneCase, photo, value, desktop);
    }

    public PhoneSettings withDesktop(boolean value) {
        return new PhoneSettings(wallpaper, ringtone, volume, tapSounds, sideways, browserSize, theme, accent, phoneCase, photo, cursor, value);
    }
}
