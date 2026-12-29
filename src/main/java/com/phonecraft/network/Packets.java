package com.phonecraft.network;

import com.phonecraft.PhoneCraft;
import com.phonecraft.call.VoiceCodec;
import com.phonecraft.camera.CameraLook;
import com.phonecraft.camera.CameraRegistry;
import com.phonecraft.data.AiChats;
import com.phonecraft.data.AppFiles;
import com.phonecraft.data.AppInfo;
import com.phonecraft.data.AppStore;
import com.phonecraft.data.BankLedger;
import com.phonecraft.data.CallLog;
import com.phonecraft.data.Comment;
import com.phonecraft.data.Conversation;
import com.phonecraft.data.Group;
import com.phonecraft.data.Listing;
import com.phonecraft.data.MotionAlerts;
import com.phonecraft.data.NoteBook;
import com.phonecraft.data.Offer;
import com.phonecraft.data.PhoneMessage;
import com.phonecraft.data.PhoneSettings;
import com.phonecraft.data.PhoneStorage;
import com.phonecraft.data.Photo;
import com.phonecraft.data.PhotoLibrary;
import com.phonecraft.data.Post;
import com.phonecraft.data.SocialFeed;
import com.phonecraft.data.VoiceNote;
import com.phonecraft.lua.AppManifest;
import com.phonecraft.lua.LuaApp;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ByIdMap;

/**
 * Every packet of the mod. Each one names the phone it is about, and the server only serves a phone that is
 * held, or a television that this player runs.
 */
public final class Packets {
    private static final StreamCodec<ByteBuf, String> NUMBER = ByteBufCodecs.stringUtf8(16);
    private static final StreamCodec<ByteBuf, String> NAME = ByteBufCodecs.stringUtf8(PhoneStorage.MAX_NAME);
    private static final StreamCodec<ByteBuf, List<String>> NUMBERS = NUMBER.apply(ByteBufCodecs.list(Group.MAX_MEMBERS));
    private static final StreamCodec<ByteBuf, Map<String, String>> CONTACTS = ByteBufCodecs.map(HashMap::new, NUMBER, NAME);
    private static final StreamCodec<ByteBuf, String> NAME_KEY = ByteBufCodecs.stringUtf8(64);
    private static final StreamCodec<ByteBuf, String> TEXT = ByteBufCodecs.stringUtf8(PhoneMessage.MAX_LENGTH);
    private static final StreamCodec<ByteBuf, byte[]> PHOTO = ByteBufCodecs.byteArray(Photo.MAX_BYTES);
    private static final StreamCodec<ByteBuf, Optional<UUID>> OPTIONAL_ID = ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC);

    private static final StreamCodec<ByteBuf, String> HASH = ByteBufCodecs.stringUtf8(64);
    private static final StreamCodec<ByteBuf, String> APP_NAME = ByteBufCodecs.stringUtf8(AppManifest.MAX_NAME);
    private static final StreamCodec<ByteBuf, String> REQUEST = ByteBufCodecs.stringUtf8(AppFiles.MAX_REQUEST);
    private static final StreamCodec<ByteBuf, byte[]> APP_UPLOAD = ByteBufCodecs.byteArray(AppFiles.MAX_PACKED);
    private static final StreamCodec<ByteBuf, String> SOURCE = ByteBufCodecs.stringUtf8(AppManifest.MAX_SOURCE);
    private static final StreamCodec<ByteBuf, Map<String, String>> SAVE = ByteBufCodecs.map(HashMap::new,
            ByteBufCodecs.stringUtf8(LuaApp.MAX_SAVED_LENGTH), ByteBufCodecs.stringUtf8(LuaApp.MAX_SAVED_LENGTH),
            LuaApp.MAX_SAVED_KEYS);

    private static final StreamCodec<ByteBuf, String> DESCRIPTION = ByteBufCodecs.stringUtf8(Listing.MAX_DESCRIPTION);
    private static final StreamCodec<ByteBuf, Map<UUID, Integer>> INSTALLS =
            ByteBufCodecs.map(HashMap::new, UUIDUtil.STREAM_CODEC, ByteBufCodecs.VAR_INT);

    private static final StreamCodec<ByteBuf, String> CAPTION = ByteBufCodecs.stringUtf8(Post.MAX_CAPTION);
    private static final StreamCodec<ByteBuf, String> COMMENT = ByteBufCodecs.stringUtf8(Comment.MAX_LENGTH);

    private static final StreamCodec<ByteBuf, String> PLAYER_NAME = ByteBufCodecs.stringUtf8(64);
    private static final StreamCodec<ByteBuf, String> NOTE = ByteBufCodecs.stringUtf8(BankLedger.MAX_NOTE);

    private static final StreamCodec<ByteBuf, String> CAMERA_NAME = ByteBufCodecs.stringUtf8(CameraRegistry.MAX_NAME);

    /** Largest part of a television's picture to send at once. Packets to the server have a limit just above this. */
    public static final int MAX_TILES = 30_000;
    private static final StreamCodec<ByteBuf, byte[]> TILES = ByteBufCodecs.byteArray(MAX_TILES);

    private Packets() {}

    /** Any packet about one phone. */
    public interface PhonePacket extends CustomPacketPayload {
        String number();
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String name) {
        return new CustomPacketPayload.Type<>(PhoneCraft.id(name));
    }

    // From the client to the server

    /** The player changed something in the Settings app. */
    public record SaveSettings(String number, PhoneSettings settings) implements PhonePacket {
        public static final Type<SaveSettings> TYPE = Packets.type("save_settings");
        static final StreamCodec<ByteBuf, SaveSettings> CODEC = StreamCodec.composite(
                NUMBER, SaveSettings::number,
                PhoneSettings.STREAM_CODEC, SaveSettings::settings,
                SaveSettings::new);

        @Override
        public Type<SaveSettings> type() {
            return TYPE;
        }
    }

    /** Switches the flashlight of a phone or tablet in the hand. */
    public record SetFlashlight(String number, boolean on) implements PhonePacket {
        public static final Type<SetFlashlight> TYPE = Packets.type("set_flashlight");
        static final StreamCodec<ByteBuf, SetFlashlight> CODEC = StreamCodec.composite(
                NUMBER, SetFlashlight::number,
                ByteBufCodecs.BOOL, SetFlashlight::on,
                SetFlashlight::new);

        @Override
        public Type<SetFlashlight> type() {
            return TYPE;
        }
    }

    /** Asks for the conversations and photos of a phone that was just opened. */
    public record OpenPhone(String number) implements PhonePacket {
        public static final Type<OpenPhone> TYPE = Packets.type("open_phone");
        static final StreamCodec<ByteBuf, OpenPhone> CODEC = StreamCodec.composite(
                NUMBER, OpenPhone::number,
                OpenPhone::new);

        @Override
        public Type<OpenPhone> type() {
            return TYPE;
        }
    }

    /** Asks for the texts exchanged with another number, and marks them as read. */
    public record OpenThread(String number, String peer) implements PhonePacket {
        public static final Type<OpenThread> TYPE = Packets.type("open_thread");
        static final StreamCodec<ByteBuf, OpenThread> CODEC = StreamCodec.composite(
                NUMBER, OpenThread::number,
                NUMBER, OpenThread::peer,
                OpenThread::new);

        @Override
        public Type<OpenThread> type() {
            return TYPE;
        }
    }

    /** Sends a text, a photo, or both. */
    public record SendText(String number, String peer, String text, Optional<UUID> photo) implements PhonePacket {
        public static final Type<SendText> TYPE = Packets.type("send_text");
        static final StreamCodec<ByteBuf, SendText> CODEC = StreamCodec.composite(
                NUMBER, SendText::number,
                NUMBER, SendText::peer,
                TEXT, SendText::text,
                OPTIONAL_ID, SendText::photo,
                SendText::new);

        @Override
        public Type<SendText> type() {
            return TYPE;
        }
    }

    /** Sends a voice message to another number or a group. */
    public record SendVoice(String number, String peer, byte[] sound) implements PhonePacket {
        public static final Type<SendVoice> TYPE = Packets.type("send_voice");
        static final StreamCodec<ByteBuf, SendVoice> CODEC = StreamCodec.composite(
                NUMBER, SendVoice::number,
                NUMBER, SendVoice::peer,
                ByteBufCodecs.byteArray(VoiceNote.MAX_BYTES), SendVoice::sound,
                SendVoice::new);

        @Override
        public Type<SendVoice> type() {
            return TYPE;
        }
    }

    /** Asks for the sound of a voice message. */
    public record LoadVoice(String number, UUID voice) implements PhonePacket {
        public static final Type<LoadVoice> TYPE = Packets.type("load_voice");
        static final StreamCodec<ByteBuf, LoadVoice> CODEC = StreamCodec.composite(
                NUMBER, LoadVoice::number,
                UUIDUtil.STREAM_CODEC, LoadVoice::voice,
                LoadVoice::new);

        @Override
        public Type<LoadVoice> type() {
            return TYPE;
        }
    }

    /** A moment of a voice message that a television plays, for the others around it. */
    public record PassVoice(String number, UUID voice, byte[] frame) implements PhonePacket {
        public static final Type<PassVoice> TYPE = Packets.type("pass_voice");
        static final StreamCodec<ByteBuf, PassVoice> CODEC = StreamCodec.composite(
                NUMBER, PassVoice::number,
                UUIDUtil.STREAM_CODEC, PassVoice::voice,
                ByteBufCodecs.byteArray(VoiceCodec.PACKET), PassVoice::frame,
                PassVoice::new);

        @Override
        public Type<PassVoice> type() {
            return TYPE;
        }
    }

    /** The sound of a voice message, or nothing at all if it is gone. */
    public record VoiceData(UUID voice, byte[] sound) implements CustomPacketPayload {
        public static final Type<VoiceData> TYPE = Packets.type("voice_data");
        static final StreamCodec<ByteBuf, VoiceData> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, VoiceData::voice,
                ByteBufCodecs.byteArray(VoiceNote.MAX_BYTES), VoiceData::sound,
                VoiceData::new);

        @Override
        public Type<VoiceData> type() {
            return TYPE;
        }
    }

    /** Starts a group with these other numbers. */
    public record CreateGroup(String number, String name, List<String> others) implements PhonePacket {
        public static final Type<CreateGroup> TYPE = Packets.type("create_group");
        static final StreamCodec<ByteBuf, CreateGroup> CODEC = StreamCodec.composite(
                NUMBER, CreateGroup::number,
                NAME, CreateGroup::name,
                NUMBERS, CreateGroup::others,
                CreateGroup::new);

        @Override
        public Type<CreateGroup> type() {
            return TYPE;
        }
    }

    /** Adds numbers to a group that this phone is in. */
    public record AddMembers(String number, String group, List<String> added) implements PhonePacket {
        public static final Type<AddMembers> TYPE = Packets.type("add_members");
        static final StreamCodec<ByteBuf, AddMembers> CODEC = StreamCodec.composite(
                NUMBER, AddMembers::number,
                NUMBER, AddMembers::group,
                NUMBERS, AddMembers::added,
                AddMembers::new);

        @Override
        public Type<AddMembers> type() {
            return TYPE;
        }
    }

    /** Leaves a group, or has its owner remove someone else. */
    public record RemoveMember(String number, String group, String member) implements PhonePacket {
        public static final Type<RemoveMember> TYPE = Packets.type("remove_member");
        static final StreamCodec<ByteBuf, RemoveMember> CODEC = StreamCodec.composite(
                NUMBER, RemoveMember::number,
                NUMBER, RemoveMember::group,
                NUMBER, RemoveMember::member,
                RemoveMember::new);

        @Override
        public Type<RemoveMember> type() {
            return TYPE;
        }
    }

    /** Names another number on this phone, or a group for everyone in it. An empty name forgets that of a number. */
    public record NameContact(String number, String peer, String name) implements PhonePacket {
        public static final Type<NameContact> TYPE = Packets.type("name_contact");
        static final StreamCodec<ByteBuf, NameContact> CODEC = StreamCodec.composite(
                NUMBER, NameContact::number,
                NUMBER, NameContact::peer,
                NAME, NameContact::name,
                NameContact::new);

        @Override
        public Type<NameContact> type() {
            return TYPE;
        }
    }

    /** Stores a new photo on this phone. A screenshot comes with the time at which it was taken. */
    public record TakePhoto(String number, byte[] photo, Optional<Long> screenshotAt) implements PhonePacket {
        public static final Type<TakePhoto> TYPE = Packets.type("take_photo");
        static final StreamCodec<ByteBuf, TakePhoto> CODEC = StreamCodec.composite(
                NUMBER, TakePhoto::number,
                PHOTO, TakePhoto::photo,
                ByteBufCodecs.optional(ByteBufCodecs.VAR_LONG), TakePhoto::screenshotAt,
                TakePhoto::new);

        @Override
        public Type<TakePhoto> type() {
            return TYPE;
        }
    }

    /** Adds a received photo to this phone's gallery. */
    public record KeepPhoto(String number, UUID photo) implements PhonePacket {
        public static final Type<KeepPhoto> TYPE = Packets.type("keep_photo");
        static final StreamCodec<ByteBuf, KeepPhoto> CODEC = StreamCodec.composite(
                NUMBER, KeepPhoto::number,
                UUIDUtil.STREAM_CODEC, KeepPhoto::photo,
                KeepPhoto::new);

        @Override
        public Type<KeepPhoto> type() {
            return TYPE;
        }
    }

    /** Removes a photo from this phone's gallery. */
    public record DeletePhoto(String number, UUID photo) implements PhonePacket {
        public static final Type<DeletePhoto> TYPE = Packets.type("delete_photo");
        static final StreamCodec<ByteBuf, DeletePhoto> CODEC = StreamCodec.composite(
                NUMBER, DeletePhoto::number,
                UUIDUtil.STREAM_CODEC, DeletePhoto::photo,
                DeletePhoto::new);

        @Override
        public Type<DeletePhoto> type() {
            return TYPE;
        }
    }

    /** Asks for a photo's pixels. */
    public record LoadPhoto(String number, UUID photo) implements PhonePacket {
        public static final Type<LoadPhoto> TYPE = Packets.type("load_photo");
        static final StreamCodec<ByteBuf, LoadPhoto> CODEC = StreamCodec.composite(
                NUMBER, LoadPhoto::number,
                UUIDUtil.STREAM_CODEC, LoadPhoto::photo,
                LoadPhoto::new);

        @Override
        public Type<LoadPhoto> type() {
            return TYPE;
        }
    }

    /** Asks for the pixels of a photo that is the wallpaper of some phone, held by anyone. */
    public record LoadWallpaper(UUID photo) implements CustomPacketPayload {
        public static final Type<LoadWallpaper> TYPE = Packets.type("load_wallpaper");
        static final StreamCodec<ByteBuf, LoadWallpaper> CODEC = UUIDUtil.STREAM_CODEC.map(LoadWallpaper::new, LoadWallpaper::photo);

        @Override
        public Type<LoadWallpaper> type() {
            return TYPE;
        }
    }

    /**
     * Does something with the photo library that this phone or television shows. By other means that the player who tapped
     * is not the one whose game runs the television. The server knows who that is.
     */
    public record UseLibrary(String number, boolean byOther, Action action, Optional<UUID> photo) implements PhonePacket {
        /** ADD_FROM_DEVICE adds every photo in the gallery of the device. Only DELETE is about one photo. */
        public enum Action { OPEN, DELETE, BACKUP_ON, BACKUP_OFF, ADD_FROM_DEVICE }

        public static final Type<UseLibrary> TYPE = Packets.type("use_library");
        static final StreamCodec<ByteBuf, UseLibrary> CODEC = StreamCodec.composite(
                NUMBER, UseLibrary::number,
                ByteBufCodecs.BOOL, UseLibrary::byOther,
                ByteBufCodecs.idMapper(ByIdMap.continuous(Action::ordinal, Action.values(), ByIdMap.OutOfBoundsStrategy.ZERO), Action::ordinal), UseLibrary::action,
                OPTIONAL_ID, UseLibrary::photo,
                UseLibrary::new);

        @Override
        public Type<UseLibrary> type() {
            return TYPE;
        }
    }

    /** Opens the notes of the player who uses this phone or television. By other means the same as for the photo library. */
    public record OpenNotes(String number, boolean byOther) implements PhonePacket {
        public static final Type<OpenNotes> TYPE = Packets.type("open_notes");
        static final StreamCodec<ByteBuf, OpenNotes> CODEC = StreamCodec.composite(
                NUMBER, OpenNotes::number,
                ByteBufCodecs.BOOL, OpenNotes::byOther,
                OpenNotes::new);

        @Override
        public Type<OpenNotes> type() {
            return TYPE;
        }
    }

    /** Changes a note or adds one with a new id. An empty text removes it. */
    public record SaveNote(String number, boolean byOther, UUID note, String text) implements PhonePacket {
        public static final Type<SaveNote> TYPE = Packets.type("save_note");
        static final StreamCodec<ByteBuf, SaveNote> CODEC = StreamCodec.composite(
                NUMBER, SaveNote::number,
                ByteBufCodecs.BOOL, SaveNote::byOther,
                UUIDUtil.STREAM_CODEC, SaveNote::note,
                ByteBufCodecs.stringUtf8(NoteBook.MAX_LENGTH), SaveNote::text,
                SaveNote::new);

        @Override
        public Type<SaveNote> type() {
            return TYPE;
        }
    }

    /**
     * Does something with the cameras that this phone or television shows, or with one of them. The text is a new name or the code to link, and
     * the player is the one to share with or no longer. By other means the same as for the photo library.
     */
    public record UseCameras(String number, boolean byOther, Action action, Optional<UUID> camera, String text, Optional<UUID> player) implements PhonePacket {
        public enum Action { OPEN, REFRESH, RENAME, EVERYONE_ON, EVERYONE_OFF, SHARE, UNSHARE, FORGET, MATCH_WALL, LINK, UNLINK, NEW_CODE, ALERTS_ON, ALERTS_OFF, OPEN_ALERTS, CLEAR_ALERTS }

        public static final Type<UseCameras> TYPE = Packets.type("use_cameras");
        static final StreamCodec<ByteBuf, UseCameras> CODEC = StreamCodec.composite(
                NUMBER, UseCameras::number,
                ByteBufCodecs.BOOL, UseCameras::byOther,
                ByteBufCodecs.idMapper(ByIdMap.continuous(Action::ordinal, Action.values(), ByIdMap.OutOfBoundsStrategy.ZERO), Action::ordinal), UseCameras::action,
                OPTIONAL_ID, UseCameras::camera,
                CAMERA_NAME, UseCameras::text,
                OPTIONAL_ID, UseCameras::player,
                UseCameras::new);

        @Override
        public Type<UseCameras> type() {
            return TYPE;
        }
    }

    /** Changes how a camera looks. By other means the same as above. */
    public record StyleCamera(String number, boolean byOther, UUID camera, CameraLook look) implements PhonePacket {
        public static final Type<StyleCamera> TYPE = Packets.type("style_camera");
        static final StreamCodec<ByteBuf, StyleCamera> CODEC = StreamCodec.composite(
                NUMBER, StyleCamera::number,
                ByteBufCodecs.BOOL, StyleCamera::byOther,
                UUIDUtil.STREAM_CODEC, StyleCamera::camera,
                CameraLook.STREAM_CODEC, StyleCamera::look,
                StyleCamera::new);

        @Override
        public Type<StyleCamera> type() {
            return TYPE;
        }
    }

    /** Sent again and again while the picture of a camera shows. Fresh means that the client knows nothing about its surroundings. */
    public record WatchCamera(String number, UUID camera, boolean fresh) implements PhonePacket {
        public static final Type<WatchCamera> TYPE = Packets.type("watch_camera");
        static final StreamCodec<ByteBuf, WatchCamera> CODEC = StreamCodec.composite(
                NUMBER, WatchCamera::number,
                UUIDUtil.STREAM_CODEC, WatchCamera::camera,
                ByteBufCodecs.BOOL, WatchCamera::fresh,
                WatchCamera::new);

        @Override
        public Type<WatchCamera> type() {
            return TYPE;
        }
    }

    /** Points a camera somewhere else. */
    public record TurnCamera(String number, UUID camera, float yaw, float pitch, float zoom) implements PhonePacket {
        public static final Type<TurnCamera> TYPE = Packets.type("turn_camera");
        static final StreamCodec<ByteBuf, TurnCamera> CODEC = StreamCodec.composite(
                NUMBER, TurnCamera::number,
                UUIDUtil.STREAM_CODEC, TurnCamera::camera,
                ByteBufCodecs.FLOAT, TurnCamera::yaw,
                ByteBufCodecs.FLOAT, TurnCamera::pitch,
                ByteBufCodecs.FLOAT, TurnCamera::zoom,
                TurnCamera::new);

        @Override
        public Type<TurnCamera> type() {
            return TYPE;
        }
    }

    /** Adds a screenshot of the game to the player's photo library, without putting it on the phone. */
    public record AddScreenshot(String number, boolean byOther, long takenAt, byte[] photo) implements PhonePacket {
        public static final Type<AddScreenshot> TYPE = Packets.type("add_screenshot");
        static final StreamCodec<ByteBuf, AddScreenshot> CODEC = StreamCodec.composite(
                NUMBER, AddScreenshot::number,
                ByteBufCodecs.BOOL, AddScreenshot::byOther,
                ByteBufCodecs.VAR_LONG, AddScreenshot::takenAt,
                PHOTO, AddScreenshot::photo,
                AddScreenshot::new);

        @Override
        public Type<AddScreenshot> type() {
            return TYPE;
        }
    }

    /** Does something with the bank account of the player who holds the phone. The name and note are for sending. */
    public record UseBank(String number, Action action, int amount, String name, String note) implements PhonePacket {
        public enum Action { OPEN, DEPOSIT, WITHDRAW, SEND }

        public static final Type<UseBank> TYPE = Packets.type("use_bank");
        static final StreamCodec<ByteBuf, UseBank> CODEC = StreamCodec.composite(
                NUMBER, UseBank::number,
                ByteBufCodecs.idMapper(ByIdMap.continuous(Action::ordinal, Action.values(), ByIdMap.OutOfBoundsStrategy.ZERO), Action::ordinal), UseBank::action,
                ByteBufCodecs.VAR_INT, UseBank::amount,
                PLAYER_NAME, UseBank::name,
                NOTE, UseBank::note,
                UseBank::new);

        @Override
        public Type<UseBank> type() {
            return TYPE;
        }
    }

    /** Asks for what is for sale, if that is not what the client already has. */
    public record OpenMarket(String number, int revision) implements PhonePacket {
        public static final Type<OpenMarket> TYPE = Packets.type("open_market");
        static final StreamCodec<ByteBuf, OpenMarket> CODEC = StreamCodec.composite(
                NUMBER, OpenMarket::number,
                ByteBufCodecs.VAR_INT, OpenMarket::revision,
                OpenMarket::new);

        @Override
        public Type<OpenMarket> type() {
            return TYPE;
        }
    }

    /** Offers what is in a slot of the inventory, and more of the same. The item tells whether the slot still holds what the player saw. */
    public record SellItem(String number, int slot, ResourceLocation item, int each, int price, int sales) implements PhonePacket {
        public static final Type<SellItem> TYPE = Packets.type("sell_item");
        static final StreamCodec<ByteBuf, SellItem> CODEC = StreamCodec.composite(
                NUMBER, SellItem::number,
                ByteBufCodecs.VAR_INT, SellItem::slot,
                ResourceLocation.STREAM_CODEC, SellItem::item,
                ByteBufCodecs.VAR_INT, SellItem::each,
                ByteBufCodecs.VAR_INT, SellItem::price,
                ByteBufCodecs.VAR_INT, SellItem::sales,
                SellItem::new);

        @Override
        public Type<SellItem> type() {
            return TYPE;
        }
    }

    /** Buys from an offer, as many times as the player wants. */
    public record BuyOffer(String number, UUID offer, int sales) implements PhonePacket {
        public static final Type<BuyOffer> TYPE = Packets.type("buy_offer");
        static final StreamCodec<ByteBuf, BuyOffer> CODEC = StreamCodec.composite(
                NUMBER, BuyOffer::number,
                UUIDUtil.STREAM_CODEC, BuyOffer::offer,
                ByteBufCodecs.VAR_INT, BuyOffer::sales,
                BuyOffer::new);

        @Override
        public Type<BuyOffer> type() {
            return TYPE;
        }
    }

    /** Ends an offer of the player, who gets back what was not sold. */
    public record TakeBackOffer(String number, UUID offer) implements PhonePacket {
        public static final Type<TakeBackOffer> TYPE = Packets.type("take_back_offer");
        static final StreamCodec<ByteBuf, TakeBackOffer> CODEC = StreamCodec.composite(
                NUMBER, TakeBackOffer::number,
                UUIDUtil.STREAM_CODEC, TakeBackOffer::offer,
                TakeBackOffer::new);

        @Override
        public Type<TakeBackOffer> type() {
            return TYPE;
        }
    }

    /** Installs an app from the player's computer. The source text is compressed. */
    public record InstallApp(String number, String fileName, byte[] source) implements PhonePacket {
        public static final Type<InstallApp> TYPE = Packets.type("install_app");
        static final StreamCodec<ByteBuf, InstallApp> CODEC = StreamCodec.composite(
                NUMBER, InstallApp::number,
                NAME, InstallApp::fileName,
                APP_UPLOAD, InstallApp::source,
                InstallApp::new);

        @Override
        public Type<InstallApp> type() {
            return TYPE;
        }
    }

    /** Removes an app and what it stored. */
    public record RemoveApp(String number, String name) implements PhonePacket {
        public static final Type<RemoveApp> TYPE = Packets.type("remove_app");
        static final StreamCodec<ByteBuf, RemoveApp> CODEC = StreamCodec.composite(
                NUMBER, RemoveApp::number,
                APP_NAME, RemoveApp::name,
                RemoveApp::new);

        @Override
        public Type<RemoveApp> type() {
            return TYPE;
        }
    }

    /** Asks for the source text of an installed app. */
    public record LoadApp(String number, String hash) implements PhonePacket {
        public static final Type<LoadApp> TYPE = Packets.type("load_app");
        static final StreamCodec<ByteBuf, LoadApp> CODEC = StreamCodec.composite(
                NUMBER, LoadApp::number,
                HASH, LoadApp::hash,
                LoadApp::new);

        @Override
        public Type<LoadApp> type() {
            return TYPE;
        }
    }

    /** Asks for what an app stored on this phone. */
    public record LoadSave(String number, String name) implements PhonePacket {
        public static final Type<LoadSave> TYPE = Packets.type("load_save");
        static final StreamCodec<ByteBuf, LoadSave> CODEC = StreamCodec.composite(
                NUMBER, LoadSave::number,
                APP_NAME, LoadSave::name,
                LoadSave::new);

        @Override
        public Type<LoadSave> type() {
            return TYPE;
        }
    }

    /** Replaces what an app stored on this phone. */
    public record StoreSave(String number, String name, Map<String, String> values) implements PhonePacket {
        public static final Type<StoreSave> TYPE = Packets.type("store_save");
        static final StreamCodec<ByteBuf, StoreSave> CODEC = StreamCodec.composite(
                NUMBER, StoreSave::number,
                APP_NAME, StoreSave::name,
                SAVE, StoreSave::values,
                StoreSave::new);

        @Override
        public Type<StoreSave> type() {
            return TYPE;
        }
    }

    /** Asks for the conversation of a phone or television with the AI. */
    public record OpenAiChat(String number) implements PhonePacket {
        public static final Type<OpenAiChat> TYPE = Packets.type("open_ai_chat");
        static final StreamCodec<ByteBuf, OpenAiChat> CODEC = NUMBER.map(OpenAiChat::new, OpenAiChat::number);

        @Override
        public Type<OpenAiChat> type() {
            return TYPE;
        }
    }

    /** Forgets that conversation, to start a new one. */
    public record ClearAiChat(String number) implements PhonePacket {
        public static final Type<ClearAiChat> TYPE = Packets.type("clear_ai_chat");
        static final StreamCodec<ByteBuf, ClearAiChat> CODEC = NUMBER.map(ClearAiChat::new, ClearAiChat::number);

        @Override
        public Type<ClearAiChat> type() {
            return TYPE;
        }
    }

    /** Says something to the AI, or asks it for a new app, or to change the app with the given name if it is not empty. */
    public record AskAi(String number, boolean wantsApp, String app, String text) implements PhonePacket {
        public static final Type<AskAi> TYPE = Packets.type("ask_ai");
        static final StreamCodec<ByteBuf, AskAi> CODEC = StreamCodec.composite(
                NUMBER, AskAi::number,
                ByteBufCodecs.BOOL, AskAi::wantsApp,
                APP_NAME, AskAi::app,
                REQUEST, AskAi::text,
                AskAi::new);

        @Override
        public Type<AskAi> type() {
            return TYPE;
        }
    }

    /** Asks for the apps in the store. */
    public record OpenStore(String number) implements PhonePacket {
        public static final Type<OpenStore> TYPE = Packets.type("open_store");
        static final StreamCodec<ByteBuf, OpenStore> CODEC = StreamCodec.composite(
                NUMBER, OpenStore::number,
                OpenStore::new);

        @Override
        public Type<OpenStore> type() {
            return TYPE;
        }
    }

    /** Installs an app from the store, or updates it. */
    public record InstallListing(String number, UUID listing) implements PhonePacket {
        public static final Type<InstallListing> TYPE = Packets.type("install_listing");
        static final StreamCodec<ByteBuf, InstallListing> CODEC = StreamCodec.composite(
                NUMBER, InstallListing::number,
                UUIDUtil.STREAM_CODEC, InstallListing::listing,
                InstallListing::new);

        @Override
        public Type<InstallListing> type() {
            return TYPE;
        }
    }

    /** Puts an app of this phone in the store, or updates it there. */
    public record Publish(String number, String name, String description) implements PhonePacket {
        public static final Type<Publish> TYPE = Packets.type("publish");
        static final StreamCodec<ByteBuf, Publish> CODEC = StreamCodec.composite(
                NUMBER, Publish::number,
                APP_NAME, Publish::name,
                DESCRIPTION, Publish::description,
                Publish::new);

        @Override
        public Type<Publish> type() {
            return TYPE;
        }
    }

    /** Takes an app out of the store. */
    public record Unpublish(String number, UUID listing) implements PhonePacket {
        public static final Type<Unpublish> TYPE = Packets.type("unpublish");
        static final StreamCodec<ByteBuf, Unpublish> CODEC = StreamCodec.composite(
                NUMBER, Unpublish::number,
                UUIDUtil.STREAM_CODEC, Unpublish::listing,
                Unpublish::new);

        @Override
        public Type<Unpublish> type() {
            return TYPE;
        }
    }

    /** Asks for the newest posts of the social app. */
    public record OpenFeed(String number) implements PhonePacket {
        public static final Type<OpenFeed> TYPE = Packets.type("open_feed");
        static final StreamCodec<ByteBuf, OpenFeed> CODEC = StreamCodec.composite(
                NUMBER, OpenFeed::number,
                OpenFeed::new);

        @Override
        public Type<OpenFeed> type() {
            return TYPE;
        }
    }

    /** Asks for the comments of a post. */
    public record OpenComments(String number, UUID post) implements PhonePacket {
        public static final Type<OpenComments> TYPE = Packets.type("open_comments");
        static final StreamCodec<ByteBuf, OpenComments> CODEC = StreamCodec.composite(
                NUMBER, OpenComments::number,
                UUIDUtil.STREAM_CODEC, OpenComments::post,
                OpenComments::new);

        @Override
        public Type<OpenComments> type() {
            return TYPE;
        }
    }

    /** Shares a photo of this phone with everyone. */
    public record CreatePost(String number, UUID photo, String caption) implements PhonePacket {
        public static final Type<CreatePost> TYPE = Packets.type("create_post");
        static final StreamCodec<ByteBuf, CreatePost> CODEC = StreamCodec.composite(
                NUMBER, CreatePost::number,
                UUIDUtil.STREAM_CODEC, CreatePost::photo,
                CAPTION, CreatePost::caption,
                CreatePost::new);

        @Override
        public Type<CreatePost> type() {
            return TYPE;
        }
    }

    /** Likes a post, or takes the like back. */
    public record LikePost(String number, UUID post) implements PhonePacket {
        public static final Type<LikePost> TYPE = Packets.type("like_post");
        static final StreamCodec<ByteBuf, LikePost> CODEC = StreamCodec.composite(
                NUMBER, LikePost::number,
                UUIDUtil.STREAM_CODEC, LikePost::post,
                LikePost::new);

        @Override
        public Type<LikePost> type() {
            return TYPE;
        }
    }

    /** Writes under a post. */
    public record WriteComment(String number, UUID post, String text) implements PhonePacket {
        public static final Type<WriteComment> TYPE = Packets.type("write_comment");
        static final StreamCodec<ByteBuf, WriteComment> CODEC = StreamCodec.composite(
                NUMBER, WriteComment::number,
                UUIDUtil.STREAM_CODEC, WriteComment::post,
                COMMENT, WriteComment::text,
                WriteComment::new);

        @Override
        public Type<WriteComment> type() {
            return TYPE;
        }
    }

    /** Removes a post of this player, or any for an operator. */
    public record DeletePost(String number, UUID post) implements PhonePacket {
        public static final Type<DeletePost> TYPE = Packets.type("delete_post");
        static final StreamCodec<ByteBuf, DeletePost> CODEC = StreamCodec.composite(
                NUMBER, DeletePost::number,
                UUIDUtil.STREAM_CODEC, DeletePost::post,
                DeletePost::new);

        @Override
        public Type<DeletePost> type() {
            return TYPE;
        }
    }

    /** Asks how the built-in AI is doing. This is about the server, not about a phone. */
    public record OpenAiStatus() implements CustomPacketPayload {
        public static final Type<OpenAiStatus> TYPE = Packets.type("open_ai_status");
        static final StreamCodec<ByteBuf, OpenAiStatus> CODEC = StreamCodec.unit(new OpenAiStatus());

        @Override
        public Type<OpenAiStatus> type() {
            return TYPE;
        }
    }

    /** An operator chose whether the server has the built-in AI. */
    public record SetBuiltInAi(boolean on) implements CustomPacketPayload {
        public static final Type<SetBuiltInAi> TYPE = Packets.type("set_built_in_ai");
        static final StreamCodec<ByteBuf, SetBuiltInAi> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, SetBuiltInAi::on,
                SetBuiltInAi::new);

        @Override
        public Type<SetBuiltInAi> type() {
            return TYPE;
        }
    }

    // From the server to the client

    /** The state of the built-in AI. Ask is true when the player should choose now. */
    public record AiStatus(boolean ask, boolean mayChange, boolean on, boolean ready, int percent) implements CustomPacketPayload {
        public static final Type<AiStatus> TYPE = Packets.type("ai_status");
        static final StreamCodec<ByteBuf, AiStatus> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, AiStatus::ask,
                ByteBufCodecs.BOOL, AiStatus::mayChange,
                ByteBufCodecs.BOOL, AiStatus::on,
                ByteBufCodecs.BOOL, AiStatus::ready,
                ByteBufCodecs.VAR_INT, AiStatus::percent,
                AiStatus::new);

        @Override
        public Type<AiStatus> type() {
            return TYPE;
        }
    }

    /** The posts of the social app, the newest first. */
    public record Feed(List<FeedPost> posts) implements CustomPacketPayload {
        public static final Type<Feed> TYPE = Packets.type("feed");
        static final StreamCodec<ByteBuf, Feed> CODEC = StreamCodec.composite(
                FeedPost.CODEC.apply(ByteBufCodecs.list(SocialFeed.MAX_POSTS)), Feed::posts,
                Feed::new);

        @Override
        public Type<Feed> type() {
            return TYPE;
        }
    }

    /** A post as one player sees it. */
    public record FeedPost(Post post, int likes, boolean liked, int comments) {
        static final StreamCodec<ByteBuf, FeedPost> CODEC = StreamCodec.composite(
                Post.STREAM_CODEC, FeedPost::post,
                ByteBufCodecs.VAR_INT, FeedPost::likes,
                ByteBufCodecs.BOOL, FeedPost::liked,
                ByteBufCodecs.VAR_INT, FeedPost::comments,
                FeedPost::new);
    }

    /** The comments of a post, the oldest first. */
    public record Comments(UUID post, List<Comment> comments) implements CustomPacketPayload {
        public static final Type<Comments> TYPE = Packets.type("comments");
        static final StreamCodec<ByteBuf, Comments> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Comments::post,
                Comment.STREAM_CODEC.apply(ByteBufCodecs.list(SocialFeed.MAX_COMMENTS)), Comments::comments,
                Comments::new);

        @Override
        public Type<Comments> type() {
            return TYPE;
        }
    }

    /** The conversations, photos, apps and contacts of a phone. */
    public record Contents(String number, List<Conversation> conversations, List<UUID> photos,
            List<AppInfo> apps, Map<String, String> contacts) implements PhonePacket {
        public static final Type<Contents> TYPE = Packets.type("contents");
        static final StreamCodec<ByteBuf, Contents> CODEC = StreamCodec.composite(
                NUMBER, Contents::number,
                Conversation.STREAM_CODEC.apply(ByteBufCodecs.list()), Contents::conversations,
                UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list()), Contents::photos,
                AppInfo.STREAM_CODEC.apply(ByteBufCodecs.list()), Contents::apps,
                CONTACTS, Contents::contacts,
                Contents::new);

        @Override
        public Type<Contents> type() {
            return TYPE;
        }
    }

    /** The conversation of a phone or television with the AI, the oldest first, and what the AI does now. */
    public record AiChat(String number, List<AiChats.Entry> entries, Activity activity) implements PhonePacket {
        public enum Activity { NONE, ANSWERING, WRITING }

        public static final Type<AiChat> TYPE = Packets.type("ai_chat");
        static final StreamCodec<ByteBuf, AiChat> CODEC = StreamCodec.composite(
                NUMBER, AiChat::number,
                AiChats.Entry.STREAM_CODEC.apply(ByteBufCodecs.list(AiChats.MAX_ENTRIES)), AiChat::entries,
                ByteBufCodecs.idMapper(ByIdMap.continuous(Activity::ordinal, Activity.values(), ByIdMap.OutOfBoundsStrategy.ZERO), Activity::ordinal), AiChat::activity,
                AiChat::new);

        @Override
        public Type<AiChat> type() {
            return TYPE;
        }
    }

    /** The texts exchanged with another number, the oldest first. */
    public record Thread(String number, String peer, String name, List<String> members, List<PhoneMessage> messages) implements PhonePacket {
        public static final Type<Thread> TYPE = Packets.type("thread");
        static final StreamCodec<ByteBuf, Thread> CODEC = StreamCodec.composite(
                NUMBER, Thread::number,
                NUMBER, Thread::peer,
                NAME, Thread::name,
                NUMBERS, Thread::members,
                PhoneMessage.STREAM_CODEC.apply(ByteBufCodecs.list()), Thread::messages,
                Thread::new);

        @Override
        public Type<Thread> type() {
            return TYPE;
        }
    }

    /**
     * A text just arrived on a phone that this player carries. The peer is the other number or the group, and name is what
     * this phone calls it. Sender is what it calls whoever wrote the text.
     */
    public record Received(String number, String peer, String name, String sender, PhoneMessage message) implements PhonePacket {
        public static final Type<Received> TYPE = Packets.type("received");
        static final StreamCodec<ByteBuf, Received> CODEC = StreamCodec.composite(
                NUMBER, Received::number,
                NUMBER, Received::peer,
                NAME, Received::name,
                NAME, Received::sender,
                PhoneMessage.STREAM_CODEC, Received::message,
                Received::new);

        @Override
        public Type<Received> type() {
            return TYPE;
        }
    }

    /** Something could not be done. The key is a translation key. */
    public record Notice(String key) implements CustomPacketPayload {
        public static final Type<Notice> TYPE = Packets.type("notice");
        static final StreamCodec<ByteBuf, Notice> CODEC = StreamCodec.composite(
                NAME_KEY, Notice::key,
                Notice::new);

        @Override
        public Type<Notice> type() {
            return TYPE;
        }
    }

    /**
     * The photo library that a phone or television shows. The owner is empty when it shows none. Missing is how many photos
     * the device has that are not in the library.
     */
    public record Library(String number, String owner, boolean yours, boolean backup, int missing, List<PhotoLibrary.Entry> photos)
            implements PhonePacket {
        public static final Type<Library> TYPE = Packets.type("library");
        static final StreamCodec<ByteBuf, Library> CODEC = StreamCodec.composite(
                NUMBER, Library::number,
                ByteBufCodecs.stringUtf8(16), Library::owner,
                ByteBufCodecs.BOOL, Library::yours,
                ByteBufCodecs.BOOL, Library::backup,
                ByteBufCodecs.VAR_INT, Library::missing,
                PhotoLibrary.Entry.STREAM_CODEC.apply(ByteBufCodecs.list(PhotoLibrary.MAX_PHOTOS)), Library::photos,
                Library::new);

        @Override
        public Type<Library> type() {
            return TYPE;
        }
    }

    /** The notes that a phone or television shows, the last changed first. The owner is empty when it shows none. */
    public record Notes(String number, String owner, boolean yours, List<NoteBook.Note> notes) implements PhonePacket {
        public static final Type<Notes> TYPE = Packets.type("notes");
        static final StreamCodec<ByteBuf, Notes> CODEC = StreamCodec.composite(
                NUMBER, Notes::number,
                ByteBufCodecs.stringUtf8(16), Notes::owner,
                ByteBufCodecs.BOOL, Notes::yours,
                NoteBook.Note.STREAM_CODEC.apply(ByteBufCodecs.list(NoteBook.MAX_NOTES)), Notes::notes,
                Notes::new);

        @Override
        public Type<Notes> type() {
            return TYPE;
        }
    }

    /** A note that its player changed on another device. An empty text means that it was removed. */
    public record NoteChanged(String number, NoteBook.Note note) implements PhonePacket {
        public static final Type<NoteChanged> TYPE = Packets.type("note_changed");
        static final StreamCodec<ByteBuf, NoteChanged> CODEC = StreamCodec.composite(
                NUMBER, NoteChanged::number,
                NoteBook.Note.STREAM_CODEC, NoteChanged::note,
                NoteChanged::new);

        @Override
        public Type<NoteChanged> type() {
            return TYPE;
        }
    }

    /** A photo's pixels. */
    public record PhotoData(UUID photo, byte[] data) implements CustomPacketPayload {
        public static final Type<PhotoData> TYPE = Packets.type("photo_data");
        static final StreamCodec<ByteBuf, PhotoData> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, PhotoData::photo,
                PHOTO, PhotoData::data,
                PhotoData::new);

        @Override
        public Type<PhotoData> type() {
            return TYPE;
        }
    }

    /** The source text of an app. */
    public record AppSource(String hash, String source) implements CustomPacketPayload {
        public static final Type<AppSource> TYPE = Packets.type("app_source");
        static final StreamCodec<ByteBuf, AppSource> CODEC = StreamCodec.composite(
                HASH, AppSource::hash,
                SOURCE, AppSource::source,
                AppSource::new);

        @Override
        public Type<AppSource> type() {
            return TYPE;
        }
    }

    /** What an app stored on a phone. */
    public record AppSave(String number, String name, Map<String, String> values) implements PhonePacket {
        public static final Type<AppSave> TYPE = Packets.type("app_save");
        static final StreamCodec<ByteBuf, AppSave> CODEC = StreamCodec.composite(
                NUMBER, AppSave::number,
                APP_NAME, AppSave::name,
                SAVE, AppSave::values,
                AppSave::new);

        @Override
        public Type<AppSave> type() {
            return TYPE;
        }
    }

    /** A player who can be paid. */
    public record Payee(String name, boolean online) {
        static final StreamCodec<ByteBuf, Payee> CODEC = StreamCodec.composite(
                PLAYER_NAME, Payee::name,
                ByteBufCodecs.BOOL, Payee::online,
                Payee::new);
    }

    /** The bank account of the player who gets this. */
    public record BankAccount(int balance, List<BankLedger.Entry> entries, List<Payee> people) implements CustomPacketPayload {
        public static final Type<BankAccount> TYPE = Packets.type("bank_account");
        static final StreamCodec<ByteBuf, BankAccount> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, BankAccount::balance,
                BankLedger.Entry.STREAM_CODEC.apply(ByteBufCodecs.list(BankLedger.MAX_ENTRIES)), BankAccount::entries,
                Payee.CODEC.apply(ByteBufCodecs.list()), BankAccount::people,
                BankAccount::new);

        @Override
        public Type<BankAccount> type() {
            return TYPE;
        }
    }

    /** Someone sent the player diamonds. */
    public record Paid(String name, int amount, String note) implements CustomPacketPayload {
        public static final Type<Paid> TYPE = Packets.type("paid");
        static final StreamCodec<ByteBuf, Paid> CODEC = StreamCodec.composite(
                PLAYER_NAME, Paid::name,
                ByteBufCodecs.VAR_INT, Paid::amount,
                NOTE, Paid::note,
                Paid::new);

        @Override
        public Type<Paid> type() {
            return TYPE;
        }
    }

    /** Part of what is for sale. It comes in pieces, because items can have a lot written in them. */
    public record Offers(int revision, boolean first, boolean last, List<Offer> offers) implements CustomPacketPayload {
        public static final Type<Offers> TYPE = Packets.type("offers");
        static final StreamCodec<RegistryFriendlyByteBuf, Offers> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Offers::revision,
                ByteBufCodecs.BOOL, Offers::first,
                ByteBufCodecs.BOOL, Offers::last,
                Offer.STREAM_CODEC.apply(ByteBufCodecs.list()), Offers::offers,
                Offers::new);

        @Override
        public Type<Offers> type() {
            return TYPE;
        }
    }

    /** The apps in the store, and how often each was installed. */
    public record StoreContents(List<Listing> listings, Map<UUID, Integer> installs) implements CustomPacketPayload {
        public static final Type<StoreContents> TYPE = Packets.type("store_contents");
        static final StreamCodec<ByteBuf, StoreContents> CODEC = StreamCodec.composite(
                Listing.STREAM_CODEC.apply(ByteBufCodecs.list(AppStore.MAX_LISTINGS)), StoreContents::listings,
                INSTALLS, StoreContents::installs,
                StoreContents::new);

        @Override
        public Type<StoreContents> type() {
            return TYPE;
        }
    }

    // Televisions

    /** Switches a television on or off. */
    public record TvPower(BlockPos pos, boolean on) implements CustomPacketPayload {
        public static final Type<TvPower> TYPE = Packets.type("tv_power");
        static final StreamCodec<ByteBuf, TvPower> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, TvPower::pos,
                ByteBufCodecs.BOOL, TvPower::on,
                TvPower::new);

        @Override
        public Type<TvPower> type() {
            return TYPE;
        }
    }

    /** Tells a client to run a television, or to stop. Watched is true when others need the picture too. */
    public record TvRole(String number, BlockPos pos, boolean desktop, boolean run, boolean watched, boolean refresh) implements PhonePacket {
        public static final Type<TvRole> TYPE = Packets.type("tv_role");
        static final StreamCodec<ByteBuf, TvRole> CODEC = StreamCodec.composite(
                NUMBER, TvRole::number,
                BlockPos.STREAM_CODEC, TvRole::pos,
                ByteBufCodecs.BOOL, TvRole::desktop,
                ByteBufCodecs.BOOL, TvRole::run,
                ByteBufCodecs.BOOL, TvRole::watched,
                ByteBufCodecs.BOOL, TvRole::refresh,
                TvRole::new);

        @Override
        public Type<TvRole> type() {
            return TYPE;
        }
    }

    /** Something a player did to a television that another player runs. It goes to the server, and from there to the host. */
    public record TvInput(String number, TvEvent event) implements PhonePacket {
        public static final Type<TvInput> TYPE = Packets.type("tv_input");
        static final StreamCodec<ByteBuf, TvInput> CODEC = StreamCodec.composite(
                NUMBER, TvInput::number,
                TvEvent.CODEC, TvInput::event,
                TvInput::new);

        @Override
        public Type<TvInput> type() {
            return TYPE;
        }
    }

    /**
     * A click, a key and so on. Places are in units of the picture. What key, scanCode and modifiers mean depends on the kind.
     * SEND_ALL asks for the whole picture, for someone who has just come near.
     */
    public record TvEvent(Kind kind, float x, float y, int key, int scanCode, int modifiers) {
        public enum Kind { MOVE, PRESS, RELEASE, DRAG, SCROLL, KEY_DOWN, KEY_UP, TYPED, SEND_ALL }

        static final StreamCodec<ByteBuf, TvEvent> CODEC = StreamCodec.composite(
                ByteBufCodecs.idMapper(ByIdMap.continuous(Kind::ordinal, Kind.values(), ByIdMap.OutOfBoundsStrategy.ZERO), Kind::ordinal), TvEvent::kind,
                ByteBufCodecs.FLOAT, TvEvent::x,
                ByteBufCodecs.FLOAT, TvEvent::y,
                ByteBufCodecs.VAR_INT, TvEvent::key,
                ByteBufCodecs.VAR_INT, TvEvent::scanCode,
                ByteBufCodecs.VAR_INT, TvEvent::modifiers,
                TvEvent::new);
    }

    /** Parts of the picture of a television that changed, from its host to everyone else who sees it. */
    public record TvFrame(String number, BlockPos pos, int width, int height, byte[] tiles) implements PhonePacket {
        public static final Type<TvFrame> TYPE = Packets.type("tv_frame");
        static final StreamCodec<ByteBuf, TvFrame> CODEC = StreamCodec.composite(
                NUMBER, TvFrame::number,
                BlockPos.STREAM_CODEC, TvFrame::pos,
                ByteBufCodecs.VAR_INT, TvFrame::width,
                ByteBufCodecs.VAR_INT, TvFrame::height,
                TILES, TvFrame::tiles,
                TvFrame::new);

        @Override
        public Type<TvFrame> type() {
            return TYPE;
        }
    }

    /** A sound of a television, for everyone near it. */
    public record TvSound(String number, ResourceLocation sound, float pitch, float volume) implements PhonePacket {
        public static final Type<TvSound> TYPE = Packets.type("tv_sound");
        static final StreamCodec<ByteBuf, TvSound> CODEC = StreamCodec.composite(
                NUMBER, TvSound::number,
                ResourceLocation.STREAM_CODEC, TvSound::sound,
                ByteBufCodecs.FLOAT, TvSound::pitch,
                ByteBufCodecs.FLOAT, TvSound::volume,
                TvSound::new);

        @Override
        public Type<TvSound> type() {
            return TYPE;
        }
    }

    /**
     * A camera in the list of a player. Own means that it is theirs, and only then it says with whom it is shared.
     * The place is where it appears in the world. The code is empty unless it is theirs and shows on their own phone, because
     * others can read what is on a television. Linked means that they can take it off their list, and alerts that it tells
     * them when someone walks by.
     */
    public record CameraInfo(UUID id, String name, String ownerName, boolean own, String code, boolean linked, boolean everyone, Map<UUID, String> shared,
            ResourceLocation dimension, BlockPos place, CameraLook look, boolean alerts) {
        private static final StreamCodec<ByteBuf, Map<UUID, String>> SHARED = ByteBufCodecs.map(HashMap::new, UUIDUtil.STREAM_CODEC, PLAYER_NAME);
        static final StreamCodec<ByteBuf, CameraInfo> CODEC = StreamCodec.of((buffer, info) -> {
            UUIDUtil.STREAM_CODEC.encode(buffer, info.id);
            CAMERA_NAME.encode(buffer, info.name);
            PLAYER_NAME.encode(buffer, info.ownerName);
            buffer.writeBoolean(info.own);
            CAMERA_NAME.encode(buffer, info.code);
            buffer.writeBoolean(info.linked);
            buffer.writeBoolean(info.everyone);
            SHARED.encode(buffer, info.shared);
            ResourceLocation.STREAM_CODEC.encode(buffer, info.dimension);
            BlockPos.STREAM_CODEC.encode(buffer, info.place);
            CameraLook.STREAM_CODEC.encode(buffer, info.look);
            buffer.writeBoolean(info.alerts);
        }, buffer -> new CameraInfo(UUIDUtil.STREAM_CODEC.decode(buffer), CAMERA_NAME.decode(buffer), PLAYER_NAME.decode(buffer), buffer.readBoolean(),
                CAMERA_NAME.decode(buffer), buffer.readBoolean(), buffer.readBoolean(), SHARED.decode(buffer), ResourceLocation.STREAM_CODEC.decode(buffer), BlockPos.STREAM_CODEC.decode(buffer), CameraLook.STREAM_CODEC.decode(buffer),
                buffer.readBoolean()));
    }

    /** The cameras that a player may watch, and how many of their alerts are new. The user is empty on a television on which nobody has opened them. */
    public record CameraList(String number, String user, List<CameraInfo> cameras, int newAlerts) implements PhonePacket {
        public static final Type<CameraList> TYPE = Packets.type("camera_list");
        static final StreamCodec<ByteBuf, CameraList> CODEC = StreamCodec.composite(
                NUMBER, CameraList::number,
                PLAYER_NAME, CameraList::user,
                CameraInfo.CODEC.apply(ByteBufCodecs.list()), CameraList::cameras,
                ByteBufCodecs.VAR_INT, CameraList::newAlerts,
                CameraList::new);

        @Override
        public Type<CameraList> type() {
            return TYPE;
        }
    }

    /** The last times that cameras saw someone walk by, the newest first. */
    public record AlertList(String number, List<MotionAlerts.Alert> alerts) implements PhonePacket {
        public static final Type<AlertList> TYPE = Packets.type("alert_list");
        static final StreamCodec<ByteBuf, AlertList> CODEC = StreamCodec.composite(
                NUMBER, AlertList::number,
                MotionAlerts.Alert.STREAM_CODEC.apply(ByteBufCodecs.list(MotionAlerts.MAX_ALERTS)), AlertList::alerts,
                AlertList::new);

        @Override
        public Type<AlertList> type() {
            return TYPE;
        }
    }

    /** Has the phone with this number, which the player carries, tell about someone who walks by a camera. */
    public record MotionAlert(String number, MotionAlerts.Alert alert) implements CustomPacketPayload {
        public static final Type<MotionAlert> TYPE = Packets.type("motion_alert");
        static final StreamCodec<ByteBuf, MotionAlert> CODEC = StreamCodec.composite(
                NUMBER, MotionAlert::number,
                MotionAlerts.Alert.STREAM_CODEC, MotionAlert::alert,
                MotionAlert::new);

        @Override
        public Type<MotionAlert> type() {
            return TYPE;
        }
    }

    /** Asks the game for the photo of an alert. What to draw follows as a {@link CameraFeed} with the id of the alert. */
    public record TakeStill(UUID alert) implements CustomPacketPayload {
        public static final Type<TakeStill> TYPE = Packets.type("take_still");
        static final StreamCodec<ByteBuf, TakeStill> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, TakeStill::alert,
                TakeStill::new);

        @Override
        public Type<TakeStill> type() {
            return TYPE;
        }
    }

    /** The answer to that. It needs no phone, because alerts are also kept for who has none with them. */
    public record StillPhoto(UUID alert, byte[] photo) implements CustomPacketPayload {
        public static final Type<StillPhoto> TYPE = Packets.type("still_photo");
        static final StreamCodec<ByteBuf, StillPhoto> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, StillPhoto::alert,
                PHOTO, StillPhoto::photo,
                StillPhoto::new);

        @Override
        public Type<StillPhoto> type() {
            return TYPE;
        }
    }

    /** The code of a camera, for the clipboard of its owner. */
    public record CameraCode(String code) implements CustomPacketPayload {
        public static final Type<CameraCode> TYPE = Packets.type("camera_code");
        static final StreamCodec<ByteBuf, CameraCode> CODEC = StreamCodec.composite(
                CAMERA_NAME, CameraCode::code,
                CameraCode::new);

        @Override
        public Type<CameraCode> type() {
            return TYPE;
        }
    }

    /** Something about the surroundings of a camera that this player watches. {@link com.phonecraft.camera.CameraWatch} says what the data is. */
    public record CameraFeed(UUID camera, Kind kind, byte[] data) implements CustomPacketPayload {
        public enum Kind { START, SECTIONS, FORGET, MOTION, LOST, COMPLETE }

        public static final Type<CameraFeed> TYPE = Packets.type("camera_feed");
        static final StreamCodec<ByteBuf, CameraFeed> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, CameraFeed::camera,
                ByteBufCodecs.idMapper(ByIdMap.continuous(Kind::ordinal, Kind.values(), ByIdMap.OutOfBoundsStrategy.ZERO), Kind::ordinal), CameraFeed::kind,
                ByteBufCodecs.BYTE_ARRAY, CameraFeed::data,
                CameraFeed::new);

        @Override
        public Type<CameraFeed> type() {
            return TYPE;
        }
    }

    /** Calls a number. By other means the same as for the photo library. */
    public record PlaceCall(String number, boolean byOther, String peer, boolean video) implements PhonePacket {
        public static final Type<PlaceCall> TYPE = Packets.type("place_call");
        static final StreamCodec<ByteBuf, PlaceCall> CODEC = StreamCodec.composite(
                NUMBER, PlaceCall::number,
                ByteBufCodecs.BOOL, PlaceCall::byOther,
                NUMBER, PlaceCall::peer,
                ByteBufCodecs.BOOL, PlaceCall::video,
                PlaceCall::new);

        @Override
        public Type<PlaceCall> type() {
            return TYPE;
        }
    }

    /** Does something with the call that a number is in. The phone need not be in the hand, only with the player. */
    public record UseCall(String number, boolean byOther, Action action) implements PhonePacket {
        public enum Action { ANSWER, HANG_UP, MUTE, UNMUTE, CAMERA_OFF, CAMERA_FRONT, CAMERA_BACK }

        public static final Type<UseCall> TYPE = Packets.type("use_call");
        static final StreamCodec<ByteBuf, UseCall> CODEC = StreamCodec.composite(
                NUMBER, UseCall::number,
                ByteBufCodecs.BOOL, UseCall::byOther,
                ByteBufCodecs.idMapper(ByIdMap.continuous(Action::ordinal, Action.values(), ByIdMap.OutOfBoundsStrategy.ZERO), Action::ordinal), UseCall::action,
                UseCall::new);

        @Override
        public Type<UseCall> type() {
            return TYPE;
        }
    }

    /** Asks for the last calls, which are then no longer new, or clears them. */
    public record OpenCallLog(String number, boolean clear) implements PhonePacket {
        public static final Type<OpenCallLog> TYPE = Packets.type("open_call_log");
        static final StreamCodec<ByteBuf, OpenCallLog> CODEC = StreamCodec.composite(
                NUMBER, OpenCallLog::number,
                ByteBufCodecs.BOOL, OpenCallLog::clear,
                OpenCallLog::new);

        @Override
        public Type<OpenCallLog> type() {
            return TYPE;
        }
    }

    public record CallLogEntries(String number, List<CallLog.Entry> calls) implements PhonePacket {
        public static final Type<CallLogEntries> TYPE = Packets.type("call_log");
        static final StreamCodec<ByteBuf, CallLogEntries> CODEC = StreamCodec.composite(
                NUMBER, CallLogEntries::number,
                CallLog.Entry.STREAM_CODEC.apply(ByteBufCodecs.list(CallLog.MAX_ENTRIES)), CallLogEntries::calls,
                CallLogEntries::new);

        @Override
        public Type<CallLogEntries> type() {
            return TYPE;
        }
    }

    /** What a phone films in a call: nothing, its player, or what its player sees. */
    public enum Filming { OFF, FRONT, BACK }

    /** How one of the two takes part in a call. The player is empty until someone has answered. */
    public record CallSide(Optional<UUID> player, boolean muted, Filming filming, UUID picture) {
        static final StreamCodec<ByteBuf, CallSide> CODEC = StreamCodec.composite(
                OPTIONAL_ID, CallSide::player,
                ByteBufCodecs.BOOL, CallSide::muted,
                ByteBufCodecs.idMapper(ByIdMap.continuous(Filming::ordinal, Filming.values(), ByIdMap.OutOfBoundsStrategy.ZERO), Filming::ordinal), CallSide::filming,
                UUIDUtil.STREAM_CODEC, CallSide::picture,
                CallSide::new);
    }

    /** The call that a number is in, or how it ended. The seconds are for how long it has been going on. */
    public record CallState(String number, UUID call, Stage stage, String peer, String name, boolean video, int seconds, CallSide own, CallSide other)
            implements PhonePacket {
        /** After ACTIVE, these are ways for it to end. GONE means that the phone is no longer with this player. */
        public enum Stage {
            DIALING, INCOMING, ACTIVE, ENDED, DECLINED, NO_ANSWER, BUSY, UNAVAILABLE, LOST, GONE;

            public boolean isOver() {
                return ordinal() > ACTIVE.ordinal();
            }
        }

        public static final Type<CallState> TYPE = Packets.type("call_state");
        static final StreamCodec<ByteBuf, CallState> CODEC = StreamCodec.of((buffer, state) -> {
            NUMBER.encode(buffer, state.number);
            UUIDUtil.STREAM_CODEC.encode(buffer, state.call);
            buffer.writeByte(state.stage.ordinal());
            NUMBER.encode(buffer, state.peer);
            NAME.encode(buffer, state.name);
            buffer.writeBoolean(state.video);
            buffer.writeInt(state.seconds);
            CallSide.CODEC.encode(buffer, state.own);
            CallSide.CODEC.encode(buffer, state.other);
        }, buffer -> new CallState(NUMBER.decode(buffer), UUIDUtil.STREAM_CODEC.decode(buffer), Stage.values()[buffer.readByte()], NUMBER.decode(buffer),
                NAME.decode(buffer), buffer.readBoolean(), buffer.readInt(), CallSide.CODEC.decode(buffer), CallSide.CODEC.decode(buffer)));

        @Override
        public Type<CallState> type() {
            return TYPE;
        }
    }

    /** A moment of what the microphone of this player hears, for whoever they are in a call with. */
    public record Speak(byte[] voice) implements CustomPacketPayload {
        public static final Type<Speak> TYPE = Packets.type("speak");
        static final StreamCodec<ByteBuf, Speak> CODEC = StreamCodec.composite(
                ByteBufCodecs.byteArray(VoiceCodec.PACKET), Speak::voice,
                Speak::new);

        @Override
        public Type<Speak> type() {
            return TYPE;
        }
    }

    /** The same on its way to who hears it, and how loud that is. */
    public record Hear(UUID speaker, float volume, byte[] voice) implements CustomPacketPayload {
        public static final Type<Hear> TYPE = Packets.type("hear");
        static final StreamCodec<ByteBuf, Hear> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Hear::speaker,
                ByteBufCodecs.FLOAT, Hear::volume,
                ByteBufCodecs.byteArray(VoiceCodec.PACKET), Hear::voice,
                Hear::new);

        @Override
        public Type<Hear> type() {
            return TYPE;
        }
    }
}
