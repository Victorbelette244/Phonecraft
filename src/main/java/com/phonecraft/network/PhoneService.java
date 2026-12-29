package com.phonecraft.network;

import com.phonecraft.PhoneCraft;
import com.phonecraft.PhoneItem;
import com.phonecraft.data.Group;
import com.phonecraft.data.MotionAlerts;
import com.phonecraft.data.PhoneDirectory;
import com.phonecraft.data.PhoneMessage;
import com.phonecraft.data.PhoneSettings;
import com.phonecraft.data.PhoneStorage;
import com.phonecraft.data.Photo;
import com.phonecraft.data.PhotoFiles;
import com.phonecraft.data.PhotoLibrary;
import com.phonecraft.data.SocialFeed;
import com.phonecraft.data.VoiceFiles;
import com.phonecraft.data.VoiceNote;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringUtil;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

/** What the server does for phones. Every request here comes from a player who is holding the phone it names. */
public final class PhoneService {
    private static final int TICKS_BETWEEN_TEXTS = 5;
    private static final int TICKS_BETWEEN_PHOTOS = 10;

    /** The server tick at which each player last sent something or took a photo, to stop floods. */
    private static final Map<UUID, Integer> LAST_SENT = new HashMap<>();

    private PhoneService() {}

    public static ItemStack heldPhone(Player player, String number) {
        for (InteractionHand hand : InteractionHand.values()) {
            if (isPhone(player.getItemInHand(hand), number)) {
                return player.getItemInHand(hand);
            }
        }
        return ItemStack.EMPTY;
    }

    static boolean isPhone(ItemStack stack, String number) {
        return PhoneItem.number(stack).filter(number::equals).isPresent();
    }

    static void saveSettings(ServerPlayer player, Packets.SaveSettings packet) {
        ItemStack phone = heldPhone(player, packet.number());
        if (phone.isEmpty()) {
            TvService.saveSettings(player, packet);
        } else {
            phone.set(PhoneCraft.SETTINGS.get(), checked(player, packet));
        }
    }

    /** Everyone who sees the player gets the item in the hand as it is, and so knows about the light. */
    public static void setFlashlight(ServerPlayer player, Packets.SetFlashlight packet) {
        ItemStack phone = heldPhone(player, packet.number());
        if (PhoneItem.is(phone) && PhoneItem.isLit(phone) != packet.on()) {
            PhoneItem.setLit(phone, packet.on());
            player.serverLevel().playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.LEVER_CLICK, SoundSource.PLAYERS,
                    0.25F, packet.on() ? 1.9F : 1.6F);
        }
    }

    /**
     * The settings that a player sends, with the wallpaper from before if this phone may not see the photo. Settings are on
     * the item, which can be anywhere, so the storage keeps track of which photos are wallpapers.
     */
    static PhoneSettings checked(ServerPlayer player, Packets.SaveSettings packet) {
        PhoneStorage storage = PhoneStorage.get(player.server);
        Optional<UUID> before = storage.wallpaper(packet.number());
        PhoneSettings settings = packet.settings();
        if (settings.photo().isPresent() && !settings.photo().equals(before)
                && !LibraryService.canSee(player, packet.number(), settings.photo().get())) {
            settings = settings.withPhoto(before);
        }
        if (!settings.photo().equals(before)) {
            storage.setWallpaper(packet.number(), settings.photo());
            before.ifPresent(photo -> deletePhotoIfUnused(player.server, photo));
        }
        return settings;
    }

    static void loadWallpaper(ServerPlayer player, Packets.LoadWallpaper packet) {
        if (PhoneStorage.get(player.server).isWallpaper(packet.photo())) {
            sendPhoto(player, packet.photo());
        }
    }

    private static void sendPhoto(ServerPlayer player, UUID photo) {
        PhotoFiles.read(player.server, photo).ifPresent(data -> send(player, new Packets.PhotoData(photo, data)));
    }

    static void openPhone(ServerPlayer player, Packets.OpenPhone packet) {
        sendContents(player, packet.number());
        CallService.sendLog(player, packet.number());
        VersusService.send(player, packet.number());
    }

    static void openThread(ServerPlayer player, Packets.OpenThread packet) {
        PhoneStorage storage = PhoneStorage.get(player.server);
        storage.markRead(packet.number(), packet.peer());
        sendThread(player, packet.number(), packet.peer());
        sendContents(player, packet.number());
    }

    static void sendText(ServerPlayer player, Packets.SendText packet) {
        MinecraftServer server = player.server;
        String text = StringUtil.filterText(packet.text()).strip();
        if (text.isEmpty() && packet.photo().isEmpty()
                || packet.photo().filter(photo -> !LibraryService.canSee(player, packet.number(), photo)).isPresent()) {
            return;
        }
        if (canSend(player, packet.number(), packet.peer())) {
            send(player, packet.peer(), new PhoneMessage(packet.number(), text, packet.photo(), Optional.empty(),
                    server.overworld().getDayTime(), System.currentTimeMillis()));
        }
    }

    static void sendVoice(ServerPlayer player, Packets.SendVoice packet) {
        MinecraftServer server = player.server;
        if (!canSend(player, packet.number(), packet.peer())) {
            return;
        }
        VoiceNote voice = VoiceNote.of(UUID.randomUUID(), packet.sound());
        if (voice != null && VoiceFiles.write(server, voice.id(), packet.sound())
                && !send(player, packet.peer(), new PhoneMessage(packet.number(), "", Optional.empty(), Optional.of(voice),
                        server.overworld().getDayTime(), System.currentTimeMillis()))) {
            VoiceFiles.delete(server, voice.id());
        }
    }

    static void loadVoice(ServerPlayer player, Packets.LoadVoice packet) {
        if (PhoneStorage.get(player.server).canHear(packet.number(), packet.voice())) {
            send(player, new Packets.VoiceData(packet.voice(), VoiceFiles.read(player.server, packet.voice())));
        }
    }

    /** Whether a number can get a text now. If not, the player is told why. */
    private static boolean canSend(ServerPlayer player, String number, String peer) {
        String problem = peer.equals(number) ? "own_number"
                : !Group.isId(peer) && !PhoneDirectory.get(player.server).isIssued(peer) ? "unknown_number"
                : tooSoon(player, TICKS_BETWEEN_TEXTS) ? "too_fast" : null;
        if (problem != null) {
            notice(player, "phonecraft.notice." + problem);
        }
        return problem == null;
    }

    /** Sends a text to a number or a group. Returns false if the phone is not in that group. */
    private static boolean send(ServerPlayer player, String peer, PhoneMessage message) {
        MinecraftServer server = player.server;
        boolean sent = true;
        if (Group.isId(peer)) {
            sent = GroupService.sendText(server, peer, message);
            if (!sent) {
                notice(player, "phonecraft.notice.not_in_group");
            }
        } else {
            deleteFiles(server, PhoneStorage.get(server).addMessage(peer, message));
            deliver(server, peer, message.from(), message);
        }
        sendThread(player, message.from(), peer);
        sendContents(player, message.from());
        return sent;
    }

    /**
     * Has a phone ring for whoever carries it, or runs it as a television. Left in a chest, it keeps the text until someone
     * opens it. The peer is the other number of the conversation, or the group.
     */
    static void deliver(MinecraftServer server, String number, String peer, PhoneMessage message) {
        PhoneStorage storage = PhoneStorage.get(server);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (TvService.isHost(player, number) || player.getInventory().contains(stack -> isPhone(stack, number))) {
                send(player, new Packets.Received(number, peer, storage.contactName(number, peer),
                        storage.contactName(number, message.from()), message));
            }
        }
    }

    static void nameContact(ServerPlayer player, Packets.NameContact packet) {
        if (Group.isId(packet.peer())) {
            GroupService.rename(player, packet);
            return;
        }
        if (!PhoneDirectory.get(player.server).isIssued(packet.peer())) {
            return;
        }
        PhoneStorage.get(player.server).setContact(packet.number(), packet.peer(), StringUtil.filterText(packet.name()));
        sendThread(player, packet.number(), packet.peer());
        sendContents(player, packet.number());
    }

    static void takePhoto(ServerPlayer player, Packets.TakePhoto packet) {
        PhoneStorage storage = PhoneStorage.get(player.server);
        if (!Photo.isValid(packet.photo()) || tooSoon(player, TICKS_BETWEEN_PHOTOS)) {
            return;
        }
        boolean screenshot = packet.screenshotAt().isPresent();
        UUID id = screenshot ? Photo.screenshotId(player.getUUID(), packet.photo()) : UUID.randomUUID();
        if (!PhotoFiles.write(player.server, id, packet.photo())) {
            return;
        }
        boolean inGallery = storage.addPhoto(packet.number(), id);
        // A photo edited on a television need not be from the player who runs it, so that goes in no library.
        boolean backsUp = (screenshot || !heldPhone(player, packet.number()).isEmpty())
                && PhotoLibrary.get(player.server).backsUp(player.getUUID());
        boolean inLibrary = backsUp && backUp(player, new PhotoLibrary.Entry(id,
                LibraryService.notInFuture(packet.screenshotAt().orElse(System.currentTimeMillis())), screenshot));
        if (!inGallery && !inLibrary) {
            deletePhotoIfUnused(player.server, id);
            notice(player, "phonecraft.notice.gallery_full");
        } else if (!inGallery) {
            notice(player, "phonecraft.notice.library_only");
        } else if (backsUp && !inLibrary) {
            notice(player, "phonecraft.notice.library_full");
        }
        sendContents(player, packet.number());
    }

    /** Returns false when the player's library is full. */
    private static boolean backUp(ServerPlayer player, PhotoLibrary.Entry entry) {
        boolean added = PhotoLibrary.get(player.server).add(player.getUUID(), entry);
        LibraryService.refreshTelevisions(player.server, player.getUUID(), "");
        return added;
    }

    static void keepPhoto(ServerPlayer player, Packets.KeepPhoto packet) {
        PhoneStorage storage = PhoneStorage.get(player.server);
        if (LibraryService.canSee(player, packet.number(), packet.photo())) {
            boolean kept = storage.addPhoto(packet.number(), packet.photo());
            notice(player, kept ? "phonecraft.notice.photo_saved" : "phonecraft.notice.gallery_full");
            // Whoever saves a photo on a television need not be the player who runs it, so that goes in no library.
            if (kept && !heldPhone(player, packet.number()).isEmpty() && PhotoLibrary.get(player.server).backsUp(player.getUUID())) {
                backUp(player, new PhotoLibrary.Entry(packet.photo(), System.currentTimeMillis(), false));
            }
            sendContents(player, packet.number());
        }
    }

    static void deletePhoto(ServerPlayer player, Packets.DeletePhoto packet) {
        PhoneStorage storage = PhoneStorage.get(player.server);
        if (storage.photos(packet.number()).contains(packet.photo())) {
            storage.removePhoto(packet.number(), packet.photo());
            deletePhotoIfUnused(player.server, packet.photo());
        }
        sendContents(player, packet.number());
    }

    /** Deletes the files of texts that are gone, but not a photo that is still used elsewhere. */
    static void deleteFiles(MinecraftServer server, List<UUID> files) {
        for (UUID file : files) {
            VoiceFiles.delete(server, file);
            deletePhotoIfUnused(server, file);
        }
    }

    static void deletePhotoIfUnused(MinecraftServer server, UUID photo) {
        if (!PhoneStorage.get(server).isPhotoUsed(photo) && !SocialFeed.get(server).isPhotoUsed(photo)
                && !PhotoLibrary.get(server).isPhotoUsed(photo) && !MotionAlerts.get(server).isPhotoUsed(photo)) {
            PhotoLibrary.get(server).forget(photo);
            PhotoFiles.delete(server, photo);
        }
    }

    static void loadPhoto(ServerPlayer player, Packets.LoadPhoto packet) {
        if (LibraryService.canSee(player, packet.number(), packet.photo())
                || SocialFeed.get(player.server).isPhotoUsed(packet.photo())) {
            sendPhoto(player, packet.photo());
        }
    }

    static boolean tooSoon(ServerPlayer player, int ticks) {
        int now = player.server.getTickCount();
        Integer last = LAST_SENT.get(player.getUUID());
        // A smaller tick count than last time means that another world was opened since.
        if (last != null && now >= last && now - last < ticks) {
            return true;
        }
        LAST_SENT.put(player.getUUID(), now);
        return false;
    }

    static void sendContents(ServerPlayer player, String number) {
        PhoneStorage storage = PhoneStorage.get(player.server);
        send(player, new Packets.Contents(number, storage.conversations(number), storage.photos(number),
                storage.apps(number), storage.contacts(number)));
    }

    static void sendThread(ServerPlayer player, String number, String peer) {
        PhoneStorage storage = PhoneStorage.get(player.server);
        send(player, new Packets.Thread(number, peer, storage.contactName(number, peer),
                storage.group(peer).filter(group -> group.member(number).isPresent()).map(Group::numbers).orElse(List.of()),
                storage.thread(number, peer)));
    }

    static void notice(ServerPlayer player, String key) {
        send(player, new Packets.Notice(key));
    }

    static void send(ServerPlayer player, CustomPacketPayload packet) {
        PacketDistributor.sendToPlayer(player, packet);
    }
}
