package com.phonecraft.client.laptop;

import com.phonecraft.client.Device;
import com.phonecraft.data.PhoneSettings;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.sounds.SoundEvent;

/** A part of the display of a laptop, or of a television with windows. It is the same device in every way, but its apps see the size of that part. */
final class WindowDevice extends Device {
    private final Device laptop;

    WindowDevice(Device laptop) {
        this.laptop = laptop;
    }

    @Override
    public Optional<String> number() {
        return laptop.number();
    }

    @Override
    public PhoneSettings settings() {
        return laptop.settings();
    }

    @Override
    public void save(PhoneSettings settings) {
        laptop.save(settings);
    }

    @Override
    public String numberInUse() {
        return laptop.numberInUse();
    }

    @Override
    public boolean isTv() {
        return true;
    }

    @Override
    public boolean isLaptop() {
        return laptop.isLaptop();
    }

    @Override
    public boolean canSwitch() {
        return laptop.canSwitch();
    }

    @Override
    public boolean isUsedByOther() {
        return laptop.isUsedByOther();
    }

    @Override
    public float hearing() {
        return laptop.hearing();
    }

    @Override
    public void passVoice(UUID voice, byte[] frame) {
        laptop.passVoice(voice, frame);
    }

    @Override
    public void playSound(SoundEvent sound, float pitch, float volume) {
        laptop.playSound(sound, pitch, volume);
    }
}
