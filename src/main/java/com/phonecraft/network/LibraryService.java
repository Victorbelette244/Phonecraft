package com.phonecraft.network;

import com.phonecraft.data.PhoneStorage;
import com.phonecraft.data.Photo;
import com.phonecraft.data.PhotoFiles;
import com.phonecraft.data.PhotoLibrary;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * The photo library on the server. It belongs to a player. On a phone that is whoever holds it. A television shows the
 * library of the player who opened it there, who need not be the one whose game runs the television.
 */
public final class LibraryService {
    private static final int TICKS_BETWEEN_SCREENSHOTS = 2;

    private LibraryService() {}

    /** The player whose library a device shows, or null if it shows none. */
    private static UUID owner(ServerPlayer player, String number) {
        return PhoneService.heldPhone(player, number).isEmpty() ? TvService.libraryOwner(number) : player.getUUID();
    }

    /** The player who just did something on a device, or null if nobody did. */
    private static UUID user(ServerPlayer player, String number, boolean byOther) {
        return byOther && PhoneService.heldPhone(player, number).isEmpty() ? TvService.lastUser(number) : player.getUUID();
    }

    /** Whether a device may show, send and keep a photo: it has the photo itself, or it is in the library or among the alerts of cameras it shows. */
    static boolean canSee(ServerPlayer player, String number, UUID photo) {
        UUID owner = owner(player, number);
        return PhoneStorage.get(player.server).canSee(number, photo)
                || owner != null && PhotoLibrary.get(player.server).contains(owner, photo)
                || CameraService.showsAlert(player, number, photo);
    }

    static void use(ServerPlayer player, Packets.UseLibrary packet) {
        String number = packet.number();
        UUID user = user(player, number, packet.byOther());
        if (packet.action() == Packets.UseLibrary.Action.OPEN) {
            TvService.setLibraryOwner(number, user);
            send(player, number);
            return;
        }
        if (user == null || !user.equals(owner(player, number))) {
            PhoneService.notice(player, "phonecraft.notice.not_your_photos");
            return;
        }
        PhotoLibrary library = PhotoLibrary.get(player.server);
        switch (packet.action()) {
            case DELETE -> packet.photo().ifPresent(photo -> {
                library.remove(user, photo);
                PhoneService.deletePhotoIfUnused(player.server, photo);
            });
            case BACKUP_ON -> library.setBackup(user, true);
            case BACKUP_OFF -> library.setBackup(user, false);
            case ADD_FROM_DEVICE -> addAll(player, number, user);
            case OPEN -> throw new IllegalStateException();
        }
        changed(player, number, user);
    }

    private static void addAll(ServerPlayer player, String number, UUID user) {
        PhotoLibrary library = PhotoLibrary.get(player.server);
        for (UUID photo : library.missing(user, PhoneStorage.get(player.server).photos(number))) {
            if (!library.add(user, new PhotoLibrary.Entry(photo, PhotoFiles.savedAt(player.server, photo), false))) {
                PhoneService.notice(player, "phonecraft.notice.library_full");
                return;
            }
        }
    }

    static void addScreenshot(ServerPlayer player, Packets.AddScreenshot packet) {
        UUID user = user(player, packet.number(), packet.byOther());
        // Screenshots come from the computer of the player whose game asks, so they go in no one else's library.
        if (!Photo.isValid(packet.photo()) || !player.getUUID().equals(user) || !user.equals(owner(player, packet.number()))) {
            return;
        }
        if (PhoneService.tooSoon(player, TICKS_BETWEEN_SCREENSHOTS)) {
            PhoneService.notice(player, "phonecraft.notice.too_fast");
            return;
        }
        UUID id = Photo.screenshotId(user, packet.photo());
        if (PhotoFiles.write(player.server, id, packet.photo())
                && !PhotoLibrary.get(player.server).add(user, new PhotoLibrary.Entry(id, notInFuture(packet.takenAt()), true))) {
            PhoneService.deletePhotoIfUnused(player.server, id);
            PhoneService.notice(player, "phonecraft.notice.library_full");
        }
        changed(player, packet.number(), user);
    }

    static long notInFuture(long takenAt) {
        return Math.clamp(takenAt, 0, System.currentTimeMillis());
    }

    /** Sends the library to the device in use and to every television that shows it. */
    private static void changed(ServerPlayer player, String number, UUID owner) {
        send(player, number);
        refreshTelevisions(player.server, owner, number);
    }

    /** Sends a library that changed to the televisions that show it, except to the one with the given number. */
    static void refreshTelevisions(MinecraftServer server, UUID owner, String except) {
        TvService.hostsShowing(owner).forEach((number, host) -> {
            ServerPlayer player = server.getPlayerList().getPlayer(host);
            if (player != null && !number.equals(except)) {
                send(player, number);
            }
        });
    }

    static void send(ServerPlayer player, String number) {
        UUID owner = owner(player, number);
        ServerPlayer known = owner == null ? null : player.server.getPlayerList().getPlayer(owner);
        if (known == null) {
            PhoneService.send(player, new Packets.Library(number, "", false, false, 0, List.of()));
            return;
        }
        PhotoLibrary library = PhotoLibrary.get(player.server);
        PhoneService.send(player, new Packets.Library(number, known.getGameProfile().getName(), known == player, library.backsUp(owner),
                library.missing(owner, PhoneStorage.get(player.server).photos(number)).size(), library.photos(owner)));
    }
}
