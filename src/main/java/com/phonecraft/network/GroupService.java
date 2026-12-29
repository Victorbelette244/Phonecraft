package com.phonecraft.network;

import com.phonecraft.data.Group;
import com.phonecraft.data.PhoneDirectory;
import com.phonecraft.data.PhoneMessage;
import com.phonecraft.data.PhoneMessage.GroupEvent;
import com.phonecraft.data.PhoneStorage;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringUtil;

/** What the server does for conversations between several phones. Everyone in a group can rename it and add others. */
final class GroupService {
    private static final int TICKS_BETWEEN_CHANGES = 5;

    private GroupService() {}

    static void createGroup(ServerPlayer player, Packets.CreateGroup packet) {
        PhoneStorage storage = PhoneStorage.get(player.server);
        String name = StringUtil.filterText(packet.name()).strip();
        List<String> numbers = new ArrayList<>(List.of(packet.number()));
        packet.others().stream().filter(other -> !numbers.contains(other)).distinct().forEach(numbers::add);
        if (name.isEmpty() || numbers.size() < 2 || !mayAdd(player, numbers, 0)) {
            return;
        }
        String id = storage.createGroup(name, numbers, System.currentTimeMillis());
        tell(player.server, id, GroupEvent.CREATED, packet.number(), List.of());
        PhoneService.sendContents(player, packet.number());
    }

    static void addMembers(ServerPlayer player, Packets.AddMembers packet) {
        PhoneStorage storage = PhoneStorage.get(player.server);
        Group group = storage.group(packet.group()).filter(found -> found.member(packet.number()).isPresent()).orElse(null);
        if (group == null) {
            PhoneService.notice(player, "phonecraft.notice.not_in_group");
            return;
        }
        List<String> added = packet.added().stream().distinct().filter(number -> group.member(number).isEmpty()).toList();
        if (added.isEmpty() || !mayAdd(player, added, group.members().size())) {
            return;
        }
        for (String number : added) {
            storage.addMember(packet.group(), number, System.currentTimeMillis());
            tell(player.server, packet.group(), GroupEvent.ADDED, number, List.of());
        }
        PhoneService.sendThread(player, packet.number(), packet.group());
        PhoneService.sendContents(player, packet.number());
    }

    private static boolean mayAdd(ServerPlayer player, List<String> numbers, int already) {
        String problem = null;
        if (!numbers.stream().allMatch(PhoneDirectory.get(player.server)::isIssued)) {
            problem = "phonecraft.notice.unknown_number";
        } else if (already + numbers.size() > Group.MAX_MEMBERS) {
            problem = "phonecraft.notice.group_full";
        } else if (PhoneService.tooSoon(player, TICKS_BETWEEN_CHANGES)) {
            problem = "phonecraft.notice.too_fast";
        }
        if (problem != null) {
            PhoneService.notice(player, problem);
        }
        return problem == null;
    }

    static void removeMember(ServerPlayer player, Packets.RemoveMember packet) {
        MinecraftServer server = player.server;
        PhoneStorage storage = PhoneStorage.get(server);
        boolean leaves = packet.member().equals(packet.number());
        if (storage.group(packet.group()).filter(group -> group.member(packet.member()).isPresent()
                && (leaves || group.isOwner(packet.number()))).isPresent()) {
            PhoneService.deleteFiles(server, storage.removeMember(packet.group(), packet.member()));
            tell(server, packet.group(), leaves ? GroupEvent.LEFT : GroupEvent.REMOVED, packet.member(), List.of(packet.member()));
        }
        PhoneService.sendThread(player, packet.number(), packet.group());
        PhoneService.sendContents(player, packet.number());
    }

    static void rename(ServerPlayer player, Packets.NameContact packet) {
        PhoneStorage storage = PhoneStorage.get(player.server);
        String name = StringUtil.filterText(packet.name()).strip();
        if (!name.isEmpty() && storage.group(packet.peer()).filter(group -> group.member(packet.number()).isPresent()
                && !group.name().equals(name)).isPresent()) {
            storage.renameGroup(packet.peer(), name);
            tell(player.server, packet.peer(), GroupEvent.RENAMED, packet.number(), List.of());
        }
        PhoneService.sendThread(player, packet.number(), packet.peer());
        PhoneService.sendContents(player, packet.number());
    }

    /** Writes what happened into the conversation, if someone is left in it, and tells everyone it concerns. */
    private static void tell(MinecraftServer server, String id, GroupEvent event, String about, List<String> gone) {
        PhoneStorage storage = PhoneStorage.get(server);
        PhoneMessage message = PhoneMessage.event(event, about, server.overworld().getDayTime(), System.currentTimeMillis());
        List<String> numbers = new ArrayList<>(gone);
        storage.group(id).ifPresent(group -> {
            PhoneService.deleteFiles(server, storage.addMessage(id, message));
            numbers.addAll(group.numbers());
        });
        for (String number : numbers) {
            PhoneService.deliver(server, number, id, message);
        }
    }

    /** Sends a text to everyone in a group. Returns false if the phone is not in it. */
    static boolean sendText(MinecraftServer server, String id, PhoneMessage message) {
        PhoneStorage storage = PhoneStorage.get(server);
        Group group = storage.group(id).filter(found -> found.member(message.from()).isPresent()).orElse(null);
        if (group == null) {
            return false;
        }
        PhoneService.deleteFiles(server, storage.addMessage(id, message));
        for (String number : group.numbers()) {
            if (!number.equals(message.from())) {
                PhoneService.deliver(server, number, id, message);
            }
        }
        return true;
    }
}
