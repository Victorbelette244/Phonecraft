package com.phonecraft.client;

import com.phonecraft.data.PhoneSettings;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.sounds.SoundEvent;

/**
 * What the phone's interface runs on: the phone in the player's hand, or a television. Several can run at the same time,
 * so everything an interface does happens inside {@link #run}, which makes its device the current one.
 */
public abstract class Device {
    /** Null outside of any interface, when the phone in the hand is meant. */
    private static Device current;

    int appWidth = AppArea.UPRIGHT_WIDTH;
    int appHeight = AppArea.UPRIGHT_HEIGHT;

    /** For a part of a display that has no {@link PhoneUi}. */
    public void setAppSize(int width, int height) {
        appWidth = width;
        appHeight = height;
    }

    public static Device current() {
        return current == null ? HandPhone.INSTANCE : current;
    }

    public void run(Runnable action) {
        get(() -> {
            action.run();
            return null;
        });
    }

    public <T> T get(Supplier<T> action) {
        Device before = current;
        current = this;
        try {
            return action.get();
        } finally {
            current = before;
        }
    }

    /** Empty for the moment before the server has numbered a new phone. */
    public abstract Optional<String> number();

    public abstract PhoneSettings settings();

    /** Applies the change here at once and asks the server to store it. */
    public abstract void save(PhoneSettings settings);

    /** The number that requests to the server are about. An app that is closing still needs it after the phone has left. */
    public abstract String numberInUse();

    public abstract boolean isTv();

    /** Whether it is a window of a laptop, which works like a television but is always used up close. */
    public boolean isLaptop() {
        return false;
    }

    /** Whether it can show either the interface of a phone or a desktop with windows. */
    public boolean canSwitch() {
        return false;
    }

    /** Whether it is a tablet in the hand. */
    public boolean isTablet() {
        return false;
    }

    /** Whether the last tap was that of a player whose game does not run this device, as can happen with a television. */
    public boolean isUsedByOther() {
        return false;
    }

    /** How well this player hears what the device plays, from 0 to 1. */
    public float hearing() {
        return 1;
    }

    /** Lets others hear a moment of a voice message, if the device is one that everyone around hears. */
    public void passVoice(UUID voice, byte[] frame) {}

    public abstract void playSound(SoundEvent sound, float pitch, float volume);
}
