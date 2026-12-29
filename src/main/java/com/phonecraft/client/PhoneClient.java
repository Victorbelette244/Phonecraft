package com.phonecraft.client;

import com.phonecraft.PhoneCraft;
import com.phonecraft.PhoneItem;
import com.phonecraft.client.app.PhoneApp;
import com.phonecraft.client.app.PhoneApps;
import com.phonecraft.client.app.ai.AiApp;
import com.phonecraft.client.app.browser.BrowserApp;
import com.phonecraft.client.app.browser.BrowserCursor;
import com.phonecraft.client.app.gallery.GalleryApp;
import com.phonecraft.client.app.lua.AppsApp;
import com.phonecraft.client.app.lua.StoreApp;
import com.phonecraft.client.app.messages.MessagesApp;
import com.phonecraft.client.app.music.MusicApp;
import com.phonecraft.client.app.notes.NotesApp;
import com.phonecraft.client.app.photos.PhotosApp;
import com.phonecraft.client.app.settings.SettingsApp;
import com.phonecraft.client.app.social.SocialApp;
import com.phonecraft.client.app.versus.Matches;
import com.phonecraft.client.game.Parties;
import com.phonecraft.client.call.Calls;
import com.phonecraft.client.call.DialerApp;
import com.phonecraft.client.camera.CameraRenderer;
import com.phonecraft.client.camera.Scenes;
import com.phonecraft.client.light.Flashlights;
import com.phonecraft.client.map.ExploredMap;
import com.phonecraft.client.map.RouteTrail;
import com.phonecraft.client.music.MusicPlayer;
import com.phonecraft.client.tv.TvClient;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = PhoneCraft.MOD_ID, dist = Dist.CLIENT)
public final class PhoneClient {
    public PhoneClient(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);
        PhoneApps.register(new PhoneApp(PhoneCraft.id("phone"),
                Component.translatable("phonecraft.app.phone"),
                PhoneCraft.id("textures/app/phone.png"), phone -> phone.show(new DialerApp()), Calls::missed, false));
        PhoneApps.register(new PhoneApp(PhoneCraft.id("messages"),
                Component.translatable("phonecraft.app.messages"),
                PhoneCraft.id("textures/app/messages.png"), phone -> phone.show(new MessagesApp(phone, null)), ClientPhone::unread, false));
        PhoneApps.register(new PhoneApp(PhoneCraft.id("camera"),
                Component.translatable("phonecraft.app.camera"),
                PhoneCraft.id("textures/app/camera.png"), phone -> CameraMode.start(), () -> 0, true));
        PhoneApps.register(new PhoneApp(Flashlights.APP,
                Component.translatable("phonecraft.app.flashlight"),
                PhoneCraft.id("textures/app/flashlight.png"), phone -> Flashlights.toggle(HandPhone.INSTANCE.stack()), () -> 0, true));
        PhoneApps.register(new PhoneApp(PhoneCraft.id("gallery"),
                Component.translatable("phonecraft.app.gallery"),
                PhoneCraft.id("textures/app/gallery.png"), phone -> phone.show(
                        new GalleryApp(photo -> phone.show(new MessagesApp(phone, photo)))), () -> 0, false));
        PhoneApps.register(new PhoneApp(PhoneCraft.id("photos"),
                Component.translatable("phonecraft.app.photos"),
                PhoneCraft.id("textures/app/photos.png"), phone -> phone.show(
                        new PhotosApp(photo -> phone.show(new MessagesApp(phone, photo)))), () -> 0, false));
        PhoneApps.register(new PhoneApp(PhoneCraft.id("music"),
                Component.translatable("phonecraft.app.music"),
                PhoneCraft.id("textures/app/music.png"), phone -> phone.show(new MusicApp(phone)), () -> 0, false));
        PhoneApps.register(new PhoneApp(PhoneCraft.id("notes"),
                Component.translatable("phonecraft.app.notes"),
                PhoneCraft.id("textures/app/notes.png"), phone -> phone.show(new NotesApp()), () -> 0, false));
        PhoneApps.register(new PhoneApp(PhoneCraft.id("ai"),
                Component.translatable("phonecraft.app.ai"),
                PhoneCraft.id("textures/app/ai.png"), phone -> phone.show(new AiApp(phone)), () -> 0, false));
        PhoneApps.register(new PhoneApp(PhoneCraft.id("social"),
                Component.translatable("phonecraft.app.social"),
                PhoneCraft.id("textures/app/social.png"), phone -> phone.show(new SocialApp(phone)), () -> 0, false));
        PhoneApps.register(new PhoneApp(PhoneCraft.id("browser"),
                Component.translatable("phonecraft.app.browser"),
                PhoneCraft.id("textures/app/browser.png"), phone -> phone.show(new BrowserApp(phone)), () -> 0, false));
        PhoneApps.register(new PhoneApp(PhoneCraft.id("store"),
                Component.translatable("phonecraft.app.store"),
                PhoneCraft.id("textures/app/store.png"), phone -> phone.show(new StoreApp(phone)), () -> 0, false));
        PhoneApps.register(new PhoneApp(PhoneCraft.id("apps"),
                Component.translatable("phonecraft.app.apps"),
                PhoneCraft.id("textures/app/apps.png"), phone -> phone.show(new AppsApp(phone)), () -> 0, false));
        PhoneApps.register(new PhoneApp(PhoneCraft.id("settings"),
                Component.translatable("phonecraft.app.settings"),
                PhoneCraft.id("textures/app/settings.png"), phone -> phone.show(new SettingsApp()), () -> 0, false));
        CameraMode.register(NeoForge.EVENT_BUS);
        GameHud.register(NeoForge.EVENT_BUS);
        CornerPhone.register(modBus, NeoForge.EVENT_BUS);
        Scenes.register(NeoForge.EVENT_BUS);
        Flashlights.register(modBus, NeoForge.EVENT_BUS);
        Calls.register(modBus, NeoForge.EVENT_BUS);
        CameraRenderer.register(modBus);
        TvClient.register(modBus, NeoForge.EVENT_BUS);
        MusicPlayer.register(NeoForge.EVENT_BUS);
        NeoForge.EVENT_BUS.addListener((ScreenEvent.Closing event) -> BrowserCursor.reset());
        modBus.addListener(PhoneClient::onSetup);
        modBus.addListener(CaseModel::addTo);

        NeoForge.EVENT_BUS.addListener(RouteTrail::render);
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> {
            RingtonePlayer.tick();
            Calls.tick();
            ExploredMap.tick();
            CornerPhone.tick();
            Flashlights.tick();
            TvClient.tick();
            MusicPlayer.tick();
            AiChoiceScreen.openIfPending();
        });
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> {
            RingtonePlayer.stop();
            Calls.clear();
            Matches.clear();
            Parties.clear();
            CameraMode.stop();
            CornerPhone.close();
            Flashlights.clear();
            TvClient.close();
            MusicPlayer.clear();
            Scenes.clear();
            ClientPhone.clear();
            AiChoiceScreen.setPending(false);
            PhotoTextures.clear();
            LuaIcons.clear();
            ExploredMap.close();
        });
    }

    /** Lets the item model show the wallpaper of each phone. */
    private static void onSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            for (PhoneItem item : List.of(PhoneCraft.PHONE.get(), PhoneCraft.TABLET.get())) {
                ItemProperties.register(item, PhoneCraft.id("wallpaper"), (stack, level, holder, seed) -> PhoneItem.settings(stack).wallpaper());
            }
        });
    }

    public static void openPhone(InteractionHand hand) {
        if (hand == InteractionHand.MAIN_HAND) {
            CornerPhone.close(); // Only one phone runs at a time.
        }
        HandPhone.INSTANCE.hold(hand);
        Minecraft.getInstance().setScreen(new PhoneScreen(CornerPhone.toOpen()));
    }
}
