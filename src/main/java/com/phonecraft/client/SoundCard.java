package com.phonecraft.client;

import net.minecraft.client.Minecraft;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.ALC;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.ALCCapabilities;
import org.lwjgl.openal.EXTThreadLocalContext;

/**
 * A connection to the sound card for the thread that opens it, so that neither the game's sounds nor another mod can get in the
 * way. It has to be closed on the same thread.
 */
public final class SoundCard implements AutoCloseable {
    private final long device;
    private final long context;

    /** Uses the device with this name if there is one, or else the one that the player chose in the game. */
    public SoundCard(String name) {
        long opened = name.isEmpty() ? 0 : ALC10.alcOpenDevice(name);
        if (opened == 0) {
            String chosen = Minecraft.getInstance().options.soundDevice().get();
            opened = chosen.isEmpty() ? 0 : ALC10.alcOpenDevice(chosen);
        }
        if (opened == 0) {
            opened = ALC10.alcOpenDevice((CharSequence) null);
        }
        device = opened;
        ALCCapabilities capabilities = device == 0 ? null : ALC.createCapabilities(device);
        if (capabilities == null || !capabilities.ALC_EXT_thread_local_context) {
            context = 0;
        } else {
            context = ALC10.alcCreateContext(device, (int[]) null);
            EXTThreadLocalContext.alcSetThreadContext(context);
            AL.createCapabilities(capabilities);
        }
    }

    /** Whether there is a device to play on. */
    public boolean works() {
        return context != 0;
    }

    @Override
    public void close() {
        if (context != 0) {
            AL.setCurrentThread(null);
            EXTThreadLocalContext.alcSetThreadContext(0);
            ALC10.alcDestroyContext(context);
        }
        if (device != 0) {
            ALC10.alcCloseDevice(device);
        }
    }
}
