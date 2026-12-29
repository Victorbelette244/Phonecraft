package com.phonecraft.client.game;

import com.phonecraft.PhoneCraft;
import com.phonecraft.client.MessageToast;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.game.party.PartyGame;
import com.phonecraft.network.PartyPackets;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** Hands what the server says about parties to the game on the device that it is for. */
public final class Parties {
    private static final Map<String, Together> OPEN = new HashMap<>();

    private Parties() {}

    static void open(String number, Together together) {
        OPEN.put(number, together);
    }

    static void close(String number, Together together) {
        OPEN.remove(number, together);
    }

    public static void receive(PartyPackets.Parties packet) {
        Together together = OPEN.get(packet.number());
        if (together != null) {
            together.receive(packet);
        }
    }

    public static void receive(PartyPackets.PartyState packet) {
        Together together = OPEN.get(packet.number());
        if (together != null) {
            together.receive(packet);
        } else if (packet.id() != 0) { // The game was closed in the meantime.
            PacketDistributor.sendToServer(new PartyPackets.LeaveParty(packet.number(), packet.self()));
        }
    }

    public static void receive(PartyPackets.Heard packet) {
        Together together = OPEN.get(packet.number());
        if (together != null) {
            together.receive(packet);
        }
    }

    public static void receive(PartyPackets.Invitation packet) {
        String icon = packet.game() == PartyGame.SKYLOTS ? "skylots" : "voltbay";
        RingtonePlayer.note("pling", 12);
        Minecraft.getInstance().getToasts().addToast(new MessageToast(PhoneCraft.id("textures/app/" + icon + ".png"), Component.literal(packet.host()),
                Component.translatable("phonecraft.party.invitation", packet.game().title)));
    }

    public static void clear() {
        OPEN.clear();
    }
}
