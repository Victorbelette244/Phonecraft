package com.phonecraft.client.tv;

import com.phonecraft.client.Device;
import com.phonecraft.data.PhoneSettings;
import com.phonecraft.network.Packets;
import com.phonecraft.tv.ScreenBlockEntity;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/** A television whose apps run in this game. */
final class TvDevice extends Device {
    private final Tv tv;

    TvDevice(Tv tv) {
        this.tv = tv;
    }

    @Override
    public Optional<String> number() {
        return Optional.of(tv.number());
    }

    @Override
    public PhoneSettings settings() {
        ScreenBlockEntity block = tv.block();
        return block == null ? PhoneSettings.DEFAULT : block.settings();
    }

    @Override
    public void save(PhoneSettings settings) {
        ScreenBlockEntity block = tv.block();
        if (block != null && !settings.equals(block.settings())) {
            block.showSettings(settings);
            PacketDistributor.sendToServer(new Packets.SaveSettings(tv.number(), settings));
        }
    }

    @Override
    public String numberInUse() {
        return tv.number();
    }

    @Override
    public boolean isTv() {
        return true;
    }

    @Override
    public boolean isLaptop() {
        ScreenBlockEntity block = tv.block();
        return block != null && block.isLaptop();
    }

    @Override
    public boolean canSwitch() {
        ScreenBlockEntity block = tv.block();
        return block != null && block.canSwitch();
    }

    @Override
    public boolean isUsedByOther() {
        return tv.isUsedByOther();
    }

    @Override
    public float hearing() {
        ScreenBlockEntity block = tv.block();
        Player player = Minecraft.getInstance().player;
        return block == null || player == null ? 0 : (float) Math.clamp(1 - block.distance(player) / block.range(), 0, 1);
    }

    @Override
    public void passVoice(UUID voice, byte[] frame) {
        if (tv.isWatched()) {
            PacketDistributor.sendToServer(new Packets.PassVoice(tv.number(), voice, frame));
        }
    }

    /** Sounds come from the television itself, and the others hear them too. */
    @Override
    public void playSound(SoundEvent sound, float pitch, float volume) {
        ScreenBlockEntity block = tv.block();
        if (block != null) {
            Vec3 middle = block.middle();
            Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(sound, SoundSource.RECORDS,
                    volume * block.loudness(), pitch, RandomSource.create(), middle.x, middle.y, middle.z));
        }
        if (tv.isWatched()) {
            PacketDistributor.sendToServer(new Packets.TvSound(tv.number(), sound.getLocation(), pitch, volume));
        }
    }
}
