package com.phonecraft.client.camera;

import com.phonecraft.network.Packets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

/** The cameras that are being watched in this game, by whichever phone or television. */
public final class Scenes {
    private static final Map<UUID, Scene> SCENES = new HashMap<>();
    private static ClientLevel level;

    private Scenes() {}

    public static void register(IEventBus bus) {
        bus.addListener((RenderFrameEvent.Pre event) -> draw());
        SceneEntities.register(bus);
    }

    /** The scene around a camera, which goes on for as long as this is called. */
    static Scene watch(UUID camera) {
        return SCENES.computeIfAbsent(camera, Scene::new);
    }

    public static void receive(Packets.CameraFeed packet) {
        Scene scene = SCENES.get(packet.camera());
        if (scene != null) {
            scene.receive(packet);
        }
    }

    private static void draw() {
        if (level != Minecraft.getInstance().level) {
            clear(); // Everything in a scene belongs to the world that this game was in.
            level = Minecraft.getInstance().level;
        }
        SCENES.values().removeIf(scene -> {
            if (scene.isAbandoned()) {
                scene.close();
                return true;
            }
            return false;
        });
        if (level != null) {
            SCENES.values().forEach(Scene::draw);
            StillCamera.tick();
        }
    }

    /** Lets go of a scene that nothing shows any more. */
    static void forget(UUID camera) {
        Scene scene = SCENES.remove(camera);
        if (scene != null) {
            scene.close();
        }
    }

    public static void clear() {
        StillCamera.clear();
        SCENES.values().forEach(Scene::close);
        SCENES.clear();
    }
}
