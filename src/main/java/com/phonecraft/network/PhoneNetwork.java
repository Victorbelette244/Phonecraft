package com.phonecraft.network;

import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.app.versus.Matches;
import com.phonecraft.client.call.Calls;
import com.phonecraft.client.call.Speaker;
import com.phonecraft.client.call.VoicePlayer;
import com.phonecraft.client.camera.Scenes;
import com.phonecraft.client.camera.StillCamera;
import com.phonecraft.client.game.Parties;
import com.phonecraft.client.music.MusicFetcher;
import com.phonecraft.client.music.MusicImporter;
import com.phonecraft.client.music.MusicPlayer;
import com.phonecraft.client.tv.TvClient;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.DirectionalPayloadHandler;
import net.neoforged.neoforge.network.registration.HandlerThread;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class PhoneNetwork {
    /** Raise this when packets change, so mismatched mod versions are refused at login instead of misbehaving. */
    private static final String VERSION = "27";

    private PhoneNetwork() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(VERSION);
        toServer(registrar, Packets.SaveSettings.TYPE, Packets.SaveSettings.CODEC, PhoneService::saveSettings);
        toServer(registrar, Packets.SetFlashlight.TYPE, Packets.SetFlashlight.CODEC, PhoneService::setFlashlight);
        toServer(registrar, Packets.OpenPhone.TYPE, Packets.OpenPhone.CODEC, PhoneService::openPhone);
        toServer(registrar, Packets.OpenThread.TYPE, Packets.OpenThread.CODEC, PhoneService::openThread);
        toServer(registrar, Packets.SendText.TYPE, Packets.SendText.CODEC, PhoneService::sendText);
        toServer(registrar, Packets.SendVoice.TYPE, Packets.SendVoice.CODEC, PhoneService::sendVoice);
        toServer(registrar, Packets.LoadVoice.TYPE, Packets.LoadVoice.CODEC, PhoneService::loadVoice);
        toServer(registrar, Packets.PassVoice.TYPE, Packets.PassVoice.CODEC, TvService::passVoice);
        registrar.playToClient(Packets.VoiceData.TYPE, Packets.VoiceData.CODEC, (packet, context) -> VoicePlayer.receive(packet));
        toServer(registrar, Packets.CreateGroup.TYPE, Packets.CreateGroup.CODEC, GroupService::createGroup);
        toServer(registrar, Packets.AddMembers.TYPE, Packets.AddMembers.CODEC, GroupService::addMembers);
        toServer(registrar, Packets.RemoveMember.TYPE, Packets.RemoveMember.CODEC, GroupService::removeMember);
        toServer(registrar, Packets.NameContact.TYPE, Packets.NameContact.CODEC, PhoneService::nameContact);
        toServer(registrar, Packets.TakePhoto.TYPE, Packets.TakePhoto.CODEC, PhoneService::takePhoto);
        toServer(registrar, Packets.KeepPhoto.TYPE, Packets.KeepPhoto.CODEC, PhoneService::keepPhoto);
        toServer(registrar, Packets.DeletePhoto.TYPE, Packets.DeletePhoto.CODEC, PhoneService::deletePhoto);
        toServer(registrar, Packets.LoadPhoto.TYPE, Packets.LoadPhoto.CODEC, PhoneService::loadPhoto);
        toServer(registrar, Packets.UseLibrary.TYPE, Packets.UseLibrary.CODEC, LibraryService::use);
        toServer(registrar, Packets.AddScreenshot.TYPE, Packets.AddScreenshot.CODEC, LibraryService::addScreenshot);
        toServer(registrar, Packets.OpenNotes.TYPE, Packets.OpenNotes.CODEC, NotesService::open);
        toServer(registrar, Packets.SaveNote.TYPE, Packets.SaveNote.CODEC, NotesService::save);
        toServer(registrar, MusicPackets.OpenMusic.TYPE, MusicPackets.OpenMusic.CODEC, MusicService::open);
        toServer(registrar, MusicPackets.RemoveSong.TYPE, MusicPackets.RemoveSong.CODEC, MusicService::remove);
        toServer(registrar, MusicPackets.UseMusic.TYPE, MusicPackets.UseMusic.CODEC, MusicService::use);
        // Songs belong to a player, and go on loading after the phone was put away.
        registrar.playToServer(MusicPackets.AddSong.TYPE, MusicPackets.AddSong.CODEC,
                (packet, context) -> MusicService.add((ServerPlayer) context.player(), packet));
        registrar.playToServer(MusicPackets.LoadSong.TYPE, MusicPackets.LoadSong.CODEC,
                (packet, context) -> MusicService.load((ServerPlayer) context.player(), packet));
        registrar.playBidirectional(MusicPackets.SongPart.TYPE, MusicPackets.SongPart.CODEC, new DirectionalPayloadHandler<>(
                (packet, context) -> MusicFetcher.receive(packet),
                (packet, context) -> MusicService.receive((ServerPlayer) context.player(), packet)));
        registrar.playToClient(MusicPackets.Songs.TYPE, MusicPackets.Songs.CODEC, (packet, context) -> MusicPlayer.receive(packet));
        registrar.playToClient(MusicPackets.WantSong.TYPE, MusicPackets.WantSong.CODEC, (packet, context) -> MusicImporter.receive(packet));
        registrar.playToClient(MusicPackets.TvMusic.TYPE, MusicPackets.TvMusic.CODEC, (packet, context) -> MusicPlayer.receive(packet));
        toServer(registrar, Packets.UseCameras.TYPE, Packets.UseCameras.CODEC, CameraService::use);
        toServer(registrar, Packets.StyleCamera.TYPE, Packets.StyleCamera.CODEC, CameraService::style);
        toServer(registrar, Packets.WatchCamera.TYPE, Packets.WatchCamera.CODEC, CameraService::watch);
        toServer(registrar, Packets.TurnCamera.TYPE, Packets.TurnCamera.CODEC, CameraService::turn);
        toServer(registrar, Packets.UseBank.TYPE, Packets.UseBank.CODEC, BankService::use);
        toServer(registrar, Packets.OpenMarket.TYPE, Packets.OpenMarket.CODEC, MarketService::open);
        toServer(registrar, Packets.SellItem.TYPE, Packets.SellItem.CODEC, MarketService::sell);
        toServer(registrar, Packets.BuyOffer.TYPE, Packets.BuyOffer.CODEC, MarketService::buy);
        toServer(registrar, Packets.TakeBackOffer.TYPE, Packets.TakeBackOffer.CODEC, MarketService::takeBack);
        toServer(registrar, Packets.InstallApp.TYPE, Packets.InstallApp.CODEC, AppService::installApp);
        toServer(registrar, Packets.RemoveApp.TYPE, Packets.RemoveApp.CODEC, AppService::removeApp);
        toServer(registrar, Packets.LoadApp.TYPE, Packets.LoadApp.CODEC, AppService::loadApp);
        toServer(registrar, Packets.LoadSave.TYPE, Packets.LoadSave.CODEC, AppService::loadSave);
        toServer(registrar, Packets.StoreSave.TYPE, Packets.StoreSave.CODEC, AppService::storeSave);
        toServer(registrar, Packets.OpenAiChat.TYPE, Packets.OpenAiChat.CODEC, AiChatService::open);
        toServer(registrar, Packets.AskAi.TYPE, Packets.AskAi.CODEC, AiChatService::ask);
        toServer(registrar, Packets.ClearAiChat.TYPE, Packets.ClearAiChat.CODEC, AiChatService::clear);
        toServer(registrar, Packets.OpenStore.TYPE, Packets.OpenStore.CODEC, StoreService::openStore);
        toServer(registrar, Packets.InstallListing.TYPE, Packets.InstallListing.CODEC, StoreService::installListing);
        toServer(registrar, Packets.Publish.TYPE, Packets.Publish.CODEC, StoreService::publish);
        toServer(registrar, Packets.Unpublish.TYPE, Packets.Unpublish.CODEC, StoreService::unpublish);
        toServer(registrar, Packets.OpenFeed.TYPE, Packets.OpenFeed.CODEC, SocialService::openFeed);
        toServer(registrar, Packets.OpenComments.TYPE, Packets.OpenComments.CODEC, SocialService::openComments);
        toServer(registrar, Packets.CreatePost.TYPE, Packets.CreatePost.CODEC, SocialService::createPost);
        toServer(registrar, Packets.LikePost.TYPE, Packets.LikePost.CODEC, SocialService::likePost);
        toServer(registrar, Packets.WriteComment.TYPE, Packets.WriteComment.CODEC, SocialService::writeComment);
        toServer(registrar, Packets.DeletePost.TYPE, Packets.DeletePost.CODEC, SocialService::deletePost);

        toServer(registrar, VersusPackets.OpenMatches.TYPE, VersusPackets.OpenMatches.CODEC, VersusService::open);
        toServer(registrar, VersusPackets.Challenge.TYPE, VersusPackets.Challenge.CODEC, VersusService::challenge);
        toServer(registrar, VersusPackets.UseMatch.TYPE, VersusPackets.UseMatch.CODEC, VersusService::use);
        registrar.playToClient(VersusPackets.Matches.TYPE, VersusPackets.Matches.CODEC, (packet, context) -> Matches.receive(packet));

        toServer(registrar, PartyPackets.OpenParties.TYPE, PartyPackets.OpenParties.CODEC, PartyService::open);
        toServer(registrar, PartyPackets.StartParty.TYPE, PartyPackets.StartParty.CODEC, PartyService::start);
        toServer(registrar, PartyPackets.JoinParty.TYPE, PartyPackets.JoinParty.CODEC, PartyService::join);
        toServer(registrar, PartyPackets.InvitePlayer.TYPE, PartyPackets.InvitePlayer.CODEC, PartyService::invite);
        registrar.playToServer(PartyPackets.LeaveParty.TYPE, PartyPackets.LeaveParty.CODEC,
                (packet, context) -> PartyService.leave((ServerPlayer) context.player(), packet));
        registrar.playToClient(PartyPackets.Parties.TYPE, PartyPackets.Parties.CODEC, (packet, context) -> Parties.receive(packet));
        registrar.playToClient(PartyPackets.PartyState.TYPE, PartyPackets.PartyState.CODEC, (packet, context) -> Parties.receive(packet));
        registrar.playToClient(PartyPackets.Heard.TYPE, PartyPackets.Heard.CODEC, (packet, context) -> Parties.receive(packet));
        registrar.playToClient(PartyPackets.Invitation.TYPE, PartyPackets.Invitation.CODEC, (packet, context) -> Parties.receive(packet));

        toServer(registrar, Packets.PlaceCall.TYPE, Packets.PlaceCall.CODEC, CallService::place);
        toServer(registrar, Packets.OpenCallLog.TYPE, Packets.OpenCallLog.CODEC, CallService::openLog);
        // The service checks that the player has the phone with them.
        registrar.playToServer(Packets.UseCall.TYPE, Packets.UseCall.CODEC,
                (packet, context) -> CallService.use((ServerPlayer) context.player(), packet));
        // Voices do not wait for the next tick.
        PayloadRegistrar atOnce = registrar.executesOn(HandlerThread.NETWORK);
        atOnce.playToServer(Packets.Speak.TYPE, Packets.Speak.CODEC, (packet, context) -> CallService.speak((ServerPlayer) context.player(), packet));
        atOnce.playToClient(Packets.Hear.TYPE, Packets.Hear.CODEC, (packet, context) -> Speaker.receive(packet));
        // Neither does what players of a 3D game tell each other.
        atOnce.playToServer(PartyPackets.Say.TYPE, PartyPackets.Say.CODEC, (packet, context) -> PartyService.say((ServerPlayer) context.player(), packet));
        registrar.playToClient(Packets.CallState.TYPE, Packets.CallState.CODEC, (packet, context) -> Calls.receive(packet));
        registrar.playToClient(Packets.CallLogEntries.TYPE, Packets.CallLogEntries.CODEC, (packet, context) -> Calls.receive(packet));

        // These are about the server, so they need no phone.
        registrar.playToServer(Packets.OpenAiStatus.TYPE, Packets.OpenAiStatus.CODEC,
                (packet, context) -> AiService.openStatus((ServerPlayer) context.player(), packet));
        registrar.playToServer(Packets.SetBuiltInAi.TYPE, Packets.SetBuiltInAi.CODEC,
                (packet, context) -> AiService.setBuiltIn((ServerPlayer) context.player(), packet));

        registrar.playToServer(Packets.LoadWallpaper.TYPE, Packets.LoadWallpaper.CODEC,
                (packet, context) -> PhoneService.loadWallpaper((ServerPlayer) context.player(), packet));

        // Anyone nearby can use a television. The service checks who may do what.
        registrar.playToServer(Packets.TvPower.TYPE, Packets.TvPower.CODEC,
                (packet, context) -> TvService.power((ServerPlayer) context.player(), packet));
        registrar.playToServer(Packets.TvSound.TYPE, Packets.TvSound.CODEC,
                (packet, context) -> TvService.sound((ServerPlayer) context.player(), packet));
        registrar.playBidirectional(Packets.TvInput.TYPE, Packets.TvInput.CODEC, new DirectionalPayloadHandler<>(
                (packet, context) -> TvClient.receive(packet),
                (packet, context) -> TvService.input((ServerPlayer) context.player(), packet)));
        registrar.playBidirectional(Packets.TvFrame.TYPE, Packets.TvFrame.CODEC, new DirectionalPayloadHandler<>(
                (packet, context) -> TvClient.receive(packet),
                (packet, context) -> TvService.frame((ServerPlayer) context.player(), packet)));
        registrar.playToClient(Packets.TvRole.TYPE, Packets.TvRole.CODEC, (packet, context) -> TvClient.receive(packet));

        registrar.playToClient(Packets.AiStatus.TYPE, Packets.AiStatus.CODEC, (packet, context) -> ClientPhone.receive(packet));
        registrar.playToClient(Packets.Contents.TYPE, Packets.Contents.CODEC, (packet, context) -> ClientPhone.receive(packet));
        registrar.playToClient(Packets.Thread.TYPE, Packets.Thread.CODEC, (packet, context) -> ClientPhone.receive(packet));
        registrar.playToClient(Packets.Received.TYPE, Packets.Received.CODEC, (packet, context) -> ClientPhone.receive(packet));
        registrar.playToClient(Packets.Notice.TYPE, Packets.Notice.CODEC, (packet, context) -> ClientPhone.receive(packet));
        registrar.playToClient(Packets.AppSource.TYPE, Packets.AppSource.CODEC, (packet, context) -> ClientPhone.receive(packet));
        registrar.playToClient(Packets.AppSave.TYPE, Packets.AppSave.CODEC, (packet, context) -> ClientPhone.receive(packet));
        registrar.playToClient(Packets.StoreContents.TYPE, Packets.StoreContents.CODEC, (packet, context) -> ClientPhone.receive(packet));
        registrar.playToClient(Packets.Feed.TYPE, Packets.Feed.CODEC, (packet, context) -> ClientPhone.receive(packet));
        registrar.playToClient(Packets.Comments.TYPE, Packets.Comments.CODEC, (packet, context) -> ClientPhone.receive(packet));
        registrar.playToClient(Packets.Library.TYPE, Packets.Library.CODEC, (packet, context) -> ClientPhone.receive(packet));
        registrar.playToClient(Packets.Notes.TYPE, Packets.Notes.CODEC, (packet, context) -> ClientPhone.receive(packet));
        registrar.playToClient(Packets.NoteChanged.TYPE, Packets.NoteChanged.CODEC, (packet, context) -> ClientPhone.receive(packet));
        registrar.playToClient(Packets.AiChat.TYPE, Packets.AiChat.CODEC, (packet, context) -> ClientPhone.receive(packet));
        registrar.playToClient(Packets.CameraList.TYPE, Packets.CameraList.CODEC, (packet, context) -> ClientPhone.receive(packet));
        registrar.playToClient(Packets.CameraCode.TYPE, Packets.CameraCode.CODEC, (packet, context) -> ClientPhone.receive(packet));
        registrar.playToClient(Packets.CameraFeed.TYPE, Packets.CameraFeed.CODEC, (packet, context) -> Scenes.receive(packet));
        registrar.playToClient(Packets.AlertList.TYPE, Packets.AlertList.CODEC, (packet, context) -> ClientPhone.receive(packet));
        registrar.playToClient(Packets.MotionAlert.TYPE, Packets.MotionAlert.CODEC, (packet, context) -> ClientPhone.receive(packet));
        registrar.playToClient(Packets.TakeStill.TYPE, Packets.TakeStill.CODEC, (packet, context) -> StillCamera.receive(packet));
        registrar.playToServer(Packets.StillPhoto.TYPE, Packets.StillPhoto.CODEC,
                (packet, context) -> AlertService.receive((ServerPlayer) context.player(), packet));
        registrar.playToClient(Packets.BankAccount.TYPE, Packets.BankAccount.CODEC, (packet, context) -> ClientPhone.receive(packet));
        registrar.playToClient(Packets.Offers.TYPE, Packets.Offers.CODEC, (packet, context) -> ClientPhone.receive(packet));
        registrar.playToClient(Packets.Paid.TYPE, Packets.Paid.CODEC, (packet, context) -> ClientPhone.receive(packet));
        registrar.playToClient(Packets.PhotoData.TYPE, Packets.PhotoData.CODEC, (packet, context) -> ClientPhone.receive(packet));
    }

    private interface Handler<T> {
        void handle(ServerPlayer player, T packet);
    }

    /** Drops packets about a phone that the player neither holds nor runs as a television, so nobody can use someone else's number. */
    private static <T extends Packets.PhonePacket> void toServer(PayloadRegistrar registrar,
            CustomPacketPayload.Type<T> type,
            StreamCodec<ByteBuf, T> codec, Handler<T> handler) {
        registrar.playToServer(type, codec, (packet, context) -> {
            if (context.player() instanceof ServerPlayer player
                    && (!PhoneService.heldPhone(player, packet.number()).isEmpty() || TvService.isHost(player, packet.number()))) {
                handler.handle(player, packet);
            }
        });
    }
}
