package com.phonecraft.client;

import com.phonecraft.PhoneItem;
import com.phonecraft.camera.CameraLook;
import com.phonecraft.client.call.Calls;
import com.phonecraft.client.tv.TvClient;
import com.phonecraft.data.AppInfo;
import com.phonecraft.data.Comment;
import com.phonecraft.data.Conversation;
import com.phonecraft.data.Group;
import com.phonecraft.data.Listing;
import com.phonecraft.data.MotionAlerts;
import com.phonecraft.data.NoteBook;
import com.phonecraft.data.Offer;
import com.phonecraft.data.PhoneMessage;
import com.phonecraft.data.PhoneMessage.GroupEvent;
import com.phonecraft.network.Packets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

/** What the server has told this client about the phones and televisions it runs. */
public final class ClientPhone {
    private static final long NOTICE_MILLIS = 3500;

    /** What is known about one number. */
    private static final class State {
        List<Conversation> conversations = List.of();
        List<UUID> photos = List.of();
        List<AppInfo> apps = List.of();
        Map<String, String> contacts = Map.of();
        final Map<String, Map<String, String>> saves = new HashMap<>();
        String openPeer = "";
        Packets.Thread thread;
        Packets.Library library;
        Packets.Notes notes;
        Packets.AiChat aiChat;
        Packets.CameraList cameras;
        List<MotionAlerts.Alert> alerts;
        Component notice = Component.empty();
        long noticeUntil;
    }

    private static final Map<String, State> STATES = new HashMap<>();
    /** The number that last asked the server for something, which is the one an answer without a number is for. */
    private static String lastSender = "";
    private static List<Listing> listings = List.of();
    private static Map<UUID, Integer> installs = Map.of();
    /** Source texts by hash. They never change. */
    private static final Map<String, String> SOURCES = new HashMap<>();
    private static final Set<String> REQUESTED_SOURCES = new HashSet<>();
    private static Packets.AiStatus aiStatus;
    private static List<Packets.FeedPost> feed = List.of();
    private static Packets.Comments comments;
    private static Packets.BankAccount bankAccount;
    /** What is for sale, or null while that loads for the first time. */
    private static List<Offer> offers;
    private static int offersRevision;
    /** The part of newer offers that has arrived. */
    private static final List<Offer> ARRIVING_OFFERS = new ArrayList<>();

    private ClientPhone() {}

    private static State state(String number) {
        return STATES.computeIfAbsent(number, key -> new State());
    }

    /** What is known about the device in use. */
    private static State state() {
        return state(Device.current().numberInUse());
    }

    // Requests

    /** Starts using the current device under its number. */
    public static void use(String number) {
        if (!Device.current().isTv()) {
            HandPhone.INSTANCE.use(number);
        }
        send(Packets.OpenPhone::new);
    }

    static void clear() {
        STATES.clear();
        HandPhone.INSTANCE.use("");
        listings = List.of();
        installs = Map.of();
        aiStatus = null;
        feed = List.of();
        comments = null;
        bankAccount = null;
        offers = null;
        offersRevision = 0;
        REQUESTED_SOURCES.clear();
    }

    /** Sends a packet about the device in use. */
    public static void send(Function<String, CustomPacketPayload> packet) {
        String number = Device.current().numberInUse();
        if (!number.isEmpty()) {
            lastSender = number;
            PacketDistributor.sendToServer(packet.apply(number));
        }
    }

    public static void openThread(String peer) {
        state().thread = null;
        state().openPeer = peer;
        send(own -> new Packets.OpenThread(own, peer));
    }

    public static void closeThread() {
        state().thread = null;
        state().openPeer = "";
    }

    /** Opens the photo library of the player who uses the device. */
    public static void openLibrary() {
        state().library = null;
        useLibrary(Packets.UseLibrary.Action.OPEN, Optional.empty());
    }

    public static void useLibrary(Packets.UseLibrary.Action action, Optional<UUID> photo) {
        boolean byOther = Device.current().isUsedByOther();
        send(own -> new Packets.UseLibrary(own, byOther, action, photo));
    }

    /** Opens the notes of the player who uses the device. */
    public static void openNotes() {
        state().notes = null;
        boolean byOther = Device.current().isUsedByOther();
        send(own -> new Packets.OpenNotes(own, byOther));
    }

    /** Changes a note, adds one with a new id, or removes one by leaving it empty. It shows here without waiting for the server. */
    public static void saveNote(UUID id, String text) {
        boolean byOther = Device.current().isUsedByOther();
        change(state(), new NoteBook.Note(id, text, System.currentTimeMillis()));
        send(own -> new Packets.SaveNote(own, byOther, id, text));
    }

    private static void change(State state, NoteBook.Note note) {
        if (state.notes == null || state.notes.owner().isEmpty()) {
            return;
        }
        List<NoteBook.Note> notes = new ArrayList<>(state.notes.notes());
        notes.removeIf(other -> other.id().equals(note.id()));
        if (!note.text().isBlank()) {
            notes.add(note);
        }
        state.notes = new Packets.Notes(state.notes.number(), state.notes.owner(), state.notes.yours(), NoteBook.sorted(notes));
    }

    /** Opens the cameras of the player who uses the device. */
    public static void openCameras() {
        state().cameras = null;
        useCameras(Packets.UseCameras.Action.OPEN, null, "", null);
    }

    /** Opens the alerts of those cameras, which are then no longer new. */
    public static void openAlerts() {
        state().alerts = null;
        useCameras(Packets.UseCameras.Action.OPEN_ALERTS, null, "", null);
    }

    /** The camera and the player can be null when the action is not about them. */
    public static void useCameras(Packets.UseCameras.Action action, UUID camera, String text, UUID player) {
        boolean byOther = Device.current().isUsedByOther();
        send(own -> new Packets.UseCameras(own, byOther, action, Optional.ofNullable(camera), text, Optional.ofNullable(player)));
    }

    public static void styleCamera(UUID camera, CameraLook look) {
        boolean byOther = Device.current().isUsedByOther();
        send(own -> new Packets.StyleCamera(own, byOther, camera, look));
    }

    /** Asks for what is for sale, which only comes if it has changed. */
    public static void openMarket() {
        send(own -> new Packets.OpenMarket(own, offersRevision));
    }

    /** The source text of an app, or null while it loads. */
    public static String source(String hash) {
        String source = SOURCES.get(hash);
        if (source == null && REQUESTED_SOURCES.add(hash)) {
            send(own -> new Packets.LoadApp(own, hash));
        }
        return source;
    }

    public static void loadSave(String app) {
        state().saves.remove(app);
        send(own -> new Packets.LoadSave(own, app));
    }

    /** What an app stored on this phone, or null while it loads. */
    public static Map<String, String> save(String app) {
        return state().saves.get(app);
    }

    public static void keepSave(String app, Map<String, String> values) {
        state().saves.put(app, values);
    }

    // State

    public static List<AppInfo> apps() {
        return state().apps;
    }

    /** The apps in the store, the most installed first. */
    public static List<Listing> listings() {
        return listings;
    }

    public static int installs(UUID listing) {
        return installs.getOrDefault(listing, 0);
    }

    /** How the built-in AI of the server is doing, or null while that loads. */
    public static Packets.AiStatus aiStatus() {
        return aiStatus;
    }

    /** The posts of the social app, the newest first. */
    public static List<Packets.FeedPost> feed() {
        return feed;
    }

    /** The comments of a post, empty while they load. */
    public static List<Comment> comments(UUID post) {
        return comments != null && comments.post().equals(post) ? comments.comments() : List.of();
    }

    /** The player's bank account, or null while it loads. */
    public static Packets.BankAccount bankAccount() {
        return bankAccount;
    }

    /** What is for sale in Minemazon with the newest first, or null while that loads. */
    public static List<Offer> offers() {
        return offers;
    }

    public static List<Conversation> conversations() {
        return state().conversations;
    }

    public static List<UUID> photos() {
        return state().photos;
    }

    /** The open photo library, or null while it loads. */
    public static Packets.Library library() {
        return state().library;
    }

    /** The conversation with the AI, or null while it loads. */
    public static Packets.AiChat aiChat() {
        return state().aiChat;
    }

    /** The open notes, or null while they load. */
    public static Packets.Notes notes() {
        return state().notes;
    }

    /** The cameras that the device shows, or null while they load. */
    public static Packets.CameraList cameras() {
        return state().cameras;
    }

    /** The last times that cameras saw someone walk by, or null while they load. */
    public static List<MotionAlerts.Alert> alerts() {
        return state().alerts;
    }

    public static int unread() {
        return state().conversations.stream().mapToInt(Conversation::unread).sum();
    }

    /** The texts of the open conversation, empty while they load. */
    public static List<PhoneMessage> messages() {
        Packets.Thread thread = state().thread;
        return thread == null ? List.of() : thread.messages();
    }

    /** The name given to the open conversation's number or group, or an empty text. */
    public static String openName() {
        Packets.Thread thread = state().thread;
        return thread == null ? "" : thread.name();
    }

    /** A short message to show at the bottom of the phone, empty when there is none. */
    public static Component notice() {
        return System.currentTimeMillis() < state().noticeUntil ? state().notice : Component.empty();
    }

    // Packets from the server

    public static void receive(Packets.Contents packet) {
        State state = state(packet.number());
        state.conversations = packet.conversations();
        state.photos = packet.photos();
        state.apps = packet.apps();
        state.contacts = packet.contacts();
    }

    public static void receive(Packets.Thread packet) {
        State state = state(packet.number());
        if (packet.peer().equals(state.openPeer)) {
            state.thread = packet;
        }
    }

    public static void receive(Packets.Notice packet) {
        Component text = Component.translatable(packet.key());
        showNotice(state(lastSender), text);
        Minecraft minecraft = Minecraft.getInstance();
        if (!(minecraft.screen instanceof PhoneScreen) && !CornerPhone.isShown() && !TvClient.runs(lastSender)
                && minecraft.player != null) {
            // Such as when the AI finishes an app after the phone was put away.
            minecraft.player.displayClientMessage(text, true);
        }
    }

    public static void showNotice(Component text) {
        showNotice(state(), text);
    }

    private static void showNotice(State state, Component text) {
        state.notice = text;
        state.noticeUntil = System.currentTimeMillis() + NOTICE_MILLIS;
    }

    public static void receive(Packets.StoreContents packet) {
        listings = packet.listings();
        installs = packet.installs();
    }

    public static void receive(Packets.AiStatus packet) {
        aiStatus = packet;
        if (packet.ask()) {
            AiChoiceScreen.setPending(true);
        }
    }

    public static void receive(Packets.Feed packet) {
        feed = packet.posts();
    }

    public static void receive(Packets.Comments packet) {
        comments = packet;
    }

    public static void receive(Packets.AppSource packet) {
        SOURCES.put(packet.hash(), packet.source());
    }

    public static void receive(Packets.AppSave packet) {
        state(packet.number()).saves.put(packet.name(), packet.values());
    }

    public static void receive(Packets.Library packet) {
        state(packet.number()).library = packet;
        PhotoTextures.askAgain();
    }

    public static void receive(Packets.AiChat packet) {
        state(packet.number()).aiChat = packet;
    }

    public static void receive(Packets.Notes packet) {
        state(packet.number()).notes = packet;
    }

    public static void receive(Packets.NoteChanged packet) {
        change(state(packet.number()), packet.note());
    }

    public static void receive(Packets.CameraList packet) {
        state(packet.number()).cameras = packet;
    }

    public static void receive(Packets.AlertList packet) {
        state(packet.number()).alerts = packet.alerts();
    }

    public static void receive(Packets.MotionAlert packet) {
        RingtonePlayer.play(PhoneItem.settings(carried(packet.number())));
        Minecraft.getInstance().getToasts().addToast(new MotionToast(packet.alert()));
    }

    public static void receive(Packets.CameraCode packet) {
        Minecraft.getInstance().keyboardHandler.setClipboard(packet.code());
        Minecraft.getInstance().gui.setOverlayMessage(Component.translatable("phonecraft.cameras.code_copied", packet.code()), false);
    }

    public static void receive(Packets.BankAccount packet) {
        bankAccount = packet;
    }

    public static void receive(Packets.Offers packet) {
        if (packet.first()) {
            ARRIVING_OFFERS.clear();
        }
        ARRIVING_OFFERS.addAll(packet.offers());
        if (packet.last()) {
            offers = List.copyOf(ARRIVING_OFFERS);
            offersRevision = packet.revision();
        }
    }

    public static void receive(Packets.Paid packet) {
        Inventory inventory = Minecraft.getInstance().player.getInventory();
        inventory.items.stream().filter(PhoneItem::is).findFirst().ifPresent(phone -> RingtonePlayer.play(PhoneItem.settings(phone)));
        Component title = Component.translatable("phonecraft.bank.received", packet.amount());
        Component from = Component.translatable("phonecraft.bank.from", packet.name());
        Minecraft.getInstance().getToasts().addToast(new MessageToast(MessageToast.MONEY, title,
                packet.note().isEmpty() ? from : Component.literal(packet.name() + ": " + packet.note())));
    }

    public static void receive(Packets.PhotoData packet) {
        PhotoTextures.receive(packet.photo(), packet.data());
    }

    public static void receive(Packets.Received packet) {
        Minecraft minecraft = Minecraft.getInstance();
        PhoneMessage message = packet.message();
        String name = packet.name().isEmpty() ? PhoneItem.format(packet.peer()) : packet.name();
        Component text = preview(message, packet.number());
        if (Group.isId(packet.peer()) && message.event().isEmpty()) {
            text = Component.literal((packet.sender().isEmpty() ? PhoneItem.format(message.from()) : packet.sender()) + ": ").append(text);
        }
        Device tv = TvClient.device(packet.number());
        // Whoever is in a group need not look up every time that someone else joins or leaves.
        boolean rings = message.event().isEmpty() || message.event().get() == GroupEvent.CREATED && !message.eventAbout().equals(packet.number())
                || message.event().get() == GroupEvent.ADDED && message.eventAbout().equals(packet.number());
        if (tv != null) {
            Component shown = text;
            tv.run(() -> {
                if (!refreshThread(packet.peer()) && rings) {
                    RingtonePlayer.play(tv.settings());
                    showNotice(Component.literal(name + ": ").append(shown));
                }
            });
            return;
        }
        boolean inUse = packet.number().equals(HandPhone.INSTANCE.numberInUse()) && minecraft.screen instanceof PhoneScreen;
        boolean open = (inUse || CornerPhone.shows(packet.number())) && refreshThread(packet.peer());
        if (!rings) {
            return;
        }
        if (open && inUse) {
            RingtonePlayer.tap();
            return;
        }
        RingtonePlayer.play(PhoneItem.settings(carried(packet.number())));
        minecraft.getToasts().addToast(new MessageToast(MessageToast.TEXT, Component.literal(name), text));
    }

    /** Loads what a new text changed on the device in use. Returns whether the conversation it belongs to is open. */
    private static boolean refreshThread(String peer) {
        if (peer.equals(state().openPeer)) {
            send(own -> new Packets.OpenThread(own, peer));
            return true;
        }
        send(Packets.OpenPhone::new);
        return false;
    }

    /** A text on one line, as the phone with the given number shows it. */
    public static Component preview(PhoneMessage message, String own) {
        if (message.event().isPresent()) {
            String key = "phonecraft.group." + message.event().get().name().toLowerCase(Locale.ROOT);
            return message.eventAbout().equals(own) ? Component.translatable(key + ".you")
                    : Component.translatable(key, nameOf(message.eventAbout()));
        }
        if (message.voice().isPresent()) {
            return Component.translatable("phonecraft.messages.voice", Calls.time(message.voice().get().seconds()));
        }
        return message.text().isEmpty() ? Component.translatable("phonecraft.messages.photo")
                : Component.literal(message.text());
    }

    /** What the device in use calls a number, or the number itself if it has no name. */
    public static String nameOf(String number) {
        String name = state().contacts.getOrDefault(number, "");
        return name.isEmpty() ? PhoneItem.format(number) : name;
    }

    /** Whether the phone that the player last opened has this number. */
    public static boolean isInHand(String number) {
        return HandPhone.INSTANCE.numberInUse().equals(number);
    }

    public static Map<String, String> contacts() {
        return state().contacts;
    }

    /** The numbers in the open conversation if that is a group, with its owner first. */
    public static List<String> members() {
        Packets.Thread thread = state().thread;
        return thread == null ? List.of() : thread.members();
    }

    public static ItemStack carried(String phone) {
        Inventory inventory = Minecraft.getInstance().player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (PhoneItem.number(inventory.getItem(slot)).filter(phone::equals).isPresent()) {
                return inventory.getItem(slot);
            }
        }
        return ItemStack.EMPTY;
    }
}
