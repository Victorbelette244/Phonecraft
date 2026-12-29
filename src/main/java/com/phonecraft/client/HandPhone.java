package com.phonecraft.client;

import com.phonecraft.PhoneCraft;
import com.phonecraft.PhoneItem;
import com.phonecraft.TabletItem;
import com.phonecraft.data.PhoneSettings;
import com.phonecraft.network.Packets;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

/** The phone or tablet the player is looking at: the one in the hand they opened it with. */
final class HandPhone extends Device {
    static final HandPhone INSTANCE = new HandPhone();

    private InteractionHand hand = InteractionHand.MAIN_HAND;
    private String numberInUse = "";

    private HandPhone() {}

    void hold(InteractionHand openedWith) {
        hand = openedWith;
    }

    boolean isInOffhand() {
        return hand == InteractionHand.OFF_HAND;
    }

    ItemStack stack() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player == null ? ItemStack.EMPTY : minecraft.player.getItemInHand(hand);
    }

    /** Whether the hand still has a phone in it. */
    boolean isHeld() {
        return PhoneItem.is(stack());
    }

    @Override
    public boolean isTablet() {
        return stack().getItem() instanceof TabletItem;
    }

    void use(String number) {
        numberInUse = number;
    }

    @Override
    public Optional<String> number() {
        return PhoneItem.number(stack());
    }

    @Override
    public PhoneSettings settings() {
        return PhoneItem.settings(stack());
    }

    @Override
    public void save(PhoneSettings settings) {
        number().filter(number -> !settings.equals(settings())).ifPresent(number -> {
            stack().set(PhoneCraft.SETTINGS.get(), settings);
            PacketDistributor.sendToServer(new Packets.SaveSettings(number, settings));
        });
    }

    @Override
    public String numberInUse() {
        return numberInUse;
    }

    @Override
    public boolean isTv() {
        return false;
    }

    @Override
    public void playSound(SoundEvent sound, float pitch, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
    }
}
