package com.phonecraft.client.call;

import com.phonecraft.PhoneCraft;
import de.maxhenkel.voicechat.api.ForgeVoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatClientApi;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.ClientReceiveSoundEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MicrophoneMuteEvent;
import java.util.UUID;
import net.minecraft.client.Minecraft;

/** Simple Voice Chat finds and loads this by itself. Without that mod it is never touched. */
@ForgeVoicechatPlugin
public final class VoiceChatPlugin implements VoicechatPlugin {
    @Override
    public String getPluginId() {
        return PhoneCraft.MOD_ID;
    }

    @Override
    public void initialize(VoicechatApi api) {
        if (api instanceof VoicechatClientApi client) {
            VoiceChatBridge.settings = name -> client.getClientConfig().getString(name, "");
        }
    }

    @Override
    public void registerEvents(EventRegistration registration) {
        registration.registerEvent(ClientReceiveSoundEvent.EntitySound.class, event -> silence(event, event.getEntityId()));
        registration.registerEvent(ClientReceiveSoundEvent.LocationalSound.class, event -> silence(event, event.getId()));
        registration.registerEvent(ClientReceiveSoundEvent.StaticSound.class, event -> silence(event, event.getId()));
        registration.registerEvent(MicrophoneMuteEvent.class, event -> {
            boolean muted = event.isDisabled();
            Minecraft.getInstance().execute(() -> Calls.mute(muted));
        });
    }

    /** Two players in a call who stand near each other, or are in one group, would hear everything twice. */
    private static void silence(ClientReceiveSoundEvent event, UUID speaker) {
        if (VoiceChatBridge.isHeardOnPhone(speaker)) {
            event.setRawAudio(null);
        }
    }
}
