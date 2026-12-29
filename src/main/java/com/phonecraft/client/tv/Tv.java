package com.phonecraft.client.tv;

import com.phonecraft.client.DeviceUi;
import com.phonecraft.client.PhoneUi;
import com.phonecraft.client.laptop.LaptopUi;
import com.phonecraft.network.Packets;
import com.phonecraft.network.Packets.TvEvent;
import com.phonecraft.tv.ScreenBlock;
import com.phonecraft.tv.ScreenBlockEntity;
import com.phonecraft.tv.TvSize;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/** A television near the player that is on, run by this game or by someone else's. */
final class Tv {
    private static final int MILLIS_BETWEEN_PICTURES = 45;
    private static final int MILLIS_BETWEEN_SENDING = 150;
    /** How long the mouse of someone else stays where it was. */
    private static final int MOUSE_MILLIS = 5000;
    /** Its blocks can arrive a little after the television starts to run. */
    private static final int MISSING_TICKS = 40;
    private static final int TICKS_BETWEEN_ASKING = 20;

    private final String number;
    private BlockPos pos;
    /** The interface if this game runs it, or null. */
    private DeviceUi ui;
    private TvDevice device;
    private TvPicture picture;
    private boolean watched;
    private boolean usedByOther;
    private int missingTicks;
    private int waitingTicks;
    private long lastPicture;
    private long lastSent;
    private int mouseX = PhoneUi.NOWHERE;
    private int mouseY = PhoneUi.NOWHERE;
    private long mouseUntil;
    /** Whether it was someone else who moved the mouse last. */
    private boolean mouseByOther;

    Tv(String number, BlockPos pos) {
        this.number = number;
        this.pos = pos;
    }

    String number() {
        return number;
    }

    BlockPos pos() {
        return pos;
    }

    TvPicture picture() {
        return picture;
    }

    /** What its apps run on, or null if they run in someone else's game. */
    TvDevice device() {
        return device;
    }

    boolean isUsedByOther() {
        return usedByOther;
    }

    boolean isWatched() {
        return watched;
    }

    /** Its bottom left block, or null if that is not here or no longer on. */
    ScreenBlockEntity block() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level != null && minecraft.level.getBlockEntity(pos) instanceof ScreenBlockEntity block
                && block.isOrigin() && block.isOn() && block.number().equals(number) ? block : null;
    }

    void receive(Packets.TvRole packet) {
        pos = packet.pos();
        watched = packet.watched();
        if (packet.run() && ui == null) {
            closePicture();
            device = new TvDevice(this);
            ui = newUi(packet.desktop());
        } else if (!packet.run()) {
            stop();
        }
        if (packet.refresh() && picture instanceof LivePicture live) {
            live.sendAll();
        }
    }

    void receive(Packets.TvFrame packet) {
        if (ui != null || packet.width() < 1 || packet.width() > TvSize.MAX_DESKTOP_WIDTH || packet.height() < 1 || packet.height() > TvSize.MAX_HEIGHT) {
            return;
        }
        pos = packet.pos();
        if (!(picture instanceof SentPicture) || picture.width != packet.width() || picture.height != packet.height()) {
            closePicture();
            picture = new SentPicture(number, packet.width(), packet.height());
        }
        ((SentPicture) picture).receive(packet);
    }

    /** It gets its real size when it is first drawn. */
    private DeviceUi newUi(boolean desktop) {
        return desktop ? new LaptopUi(device, TvSize.LAPTOP.width(), TvSize.LAPTOP.height(), this::switchOff)
                : new PhoneUi(device, TvSize.of(1, 1).width(), TvSize.of(1, 1).height(), this::switchOff);
    }

    /** Changes to the other interface when that was chosen in the settings. */
    private void follow(ScreenBlockEntity block) {
        if (block.hasDesktop() != ui instanceof LaptopUi) {
            ui.closeApp();
            ui = newUi(block.hasDesktop());
        }
    }

    private void switchOff() {
        PacketDistributor.sendToServer(new Packets.TvPower(pos, false));
    }

    private void stop() {
        if (ui != null) {
            ui.closeApp();
            ui = null;
            device = null;
        }
    }

    void close() {
        stop();
        closePicture();
    }

    private void closePicture() {
        if (picture != null) {
            picture.close();
            picture = null;
        }
    }

    /** Returns false when the television is gone. */
    boolean tick() {
        missingTicks = block() == null ? missingTicks + 1 : 0;
        if (missingTicks > MISSING_TICKS) {
            return false;
        }
        if (ui != null) {
            if (missingTicks == 0) {
                ui.tick();
            }
        } else if (++waitingTicks % TICKS_BETWEEN_ASKING == 0 && !(picture instanceof SentPicture sent && sent.isComplete())) {
            use(new TvEvent(TvEvent.Kind.SEND_ALL, 0, 0, 0, 0, 0));
        }
        return true;
    }

    /** Draws a new picture and sends it, if it is time for that. */
    void draw(float partialTick) {
        ScreenBlockEntity block = block();
        long now = System.currentTimeMillis();
        if (ui == null || block == null || now - lastPicture < MILLIS_BETWEEN_PICTURES) {
            return;
        }
        lastPicture = now;
        follow(block);
        TvSize size = block.size();
        ui.resize(size.width(), size.height());
        if (picture == null || picture.width != size.width() || picture.height != size.height()) {
            closePicture();
            picture = new LivePicture(number, size.width(), size.height());
        }
        aim(partialTick, now);
        LivePicture live = (LivePicture) picture;
        if (ui instanceof LaptopUi laptop) {
            laptop.point(mouseX, mouseY, !mouseByOther); // Someone else sees their own mouse, which would run ahead of this one.
        }
        live.draw(ui, mouseX, mouseY, partialTick);
        if (watched && now - lastSent >= MILLIS_BETWEEN_SENDING) {
            lastSent = now;
            live.send(pos);
        }
    }

    /** Looking at the television works like a mouse on it. */
    private void aim(float partialTick, long now) {
        TvPointer.Target target = TvPointer.target(partialTick);
        if (target != null && target.screen().origin().equals(pos)) {
            mouseX = (int) target.place().x;
            mouseY = (int) target.place().y;
        } else if (now > mouseUntil) {
            mouseX = PhoneUi.NOWHERE;
            mouseY = PhoneUi.NOWHERE;
        }
    }

    /** Which point of the picture is at a place in the world. */
    static Vec2 place(ScreenBlockEntity part, Vec3 location) {
        BlockState state = part.getBlockState();
        Direction right = ScreenBlock.right(state);
        Vec3 middle = part.origin().getCenter().add(right.getStepX() * (part.columns() - 1) / 2.0,
                (part.rows() - 1) / 2.0, right.getStepZ() * (part.columns() - 1) / 2.0);
        Vec3 offset = location.subtract(middle);
        TvSize size = part.size();
        double scale = part.scale() * 16;
        return new Vec2((float) (size.width() / 2.0 + (offset.x * right.getStepX() + offset.z * right.getStepZ()) * scale),
                (float) (size.height() / 2.0 - offset.y * scale));
    }

    /** Draws it on the player's own screen, up close. Returns false while there is nothing to show. */
    boolean drawUpClose(GuiGraphics graphics, int mouseX, int mouseY, float partialTick, PhoneUi.Clip clip) {
        if (ui != null) {
            ui.render(graphics, mouseX, mouseY, partialTick, clip);
        } else if (picture != null) {
            TvRenderer.drawFlat(graphics, picture);
        }
        return ui != null || picture != null;
    }

    /** For a laptop up close, just before it is drawn: where exactly the mouse is. */
    void point(double x, double y) {
        if (ui instanceof LaptopUi laptop) {
            laptop.point(x, y, true);
        }
    }

    /** Whether the picture comes from someone else's game, so that the mouse has to be drawn over it here. */
    boolean isRemote() {
        return ui == null;
    }

    int width() {
        return ui != null ? ui.width() : picture != null ? picture.width : 0;
    }

    int height() {
        return ui != null ? ui.height() : picture != null ? picture.height : 0;
    }

    void installApps(List<Path> files) {
        if (ui != null) {
            ui.installApps(files);
        }
    }

    /** Whether an app that runs in this game wants the mouse. */
    boolean wantsMouse() {
        return ui != null && ui.wantsMouse();
    }

    void mouseCaught(boolean caught) {
        if (ui != null) {
            ui.mouseCaught(caught);
        }
    }

    /** Does something here, or has the game that runs the television do it. */
    void use(TvEvent event) {
        if (ui == null) {
            PacketDistributor.sendToServer(new Packets.TvInput(number, event));
        } else {
            handle(event, false);
        }
    }

    /** By other means that the event comes from someone else's game. */
    void handle(TvEvent event, boolean byOther) {
        if (ui == null) {
            return;
        }
        if (event.kind() == TvEvent.Kind.PRESS || event.kind() == TvEvent.Kind.KEY_DOWN) {
            usedByOther = byOther;
        }
        switch (event.kind()) {
            case MOVE -> {
                mouseByOther = byOther;
                mouseX = (int) event.x();
                mouseY = (int) event.y();
                mouseUntil = System.currentTimeMillis() + MOUSE_MILLIS;
            }
            case PRESS -> ui.mouseClicked(event.x(), event.y(), event.key());
            case RELEASE -> ui.mouseReleased(event.x(), event.y(), event.key());
            case DRAG -> ui.mouseDragged(event.x(), event.y());
            case SCROLL -> ui.mouseScrolled(event.x(), event.y(), event.key());
            case KEY_DOWN -> ui.keyPressed(event.key(), event.scanCode(), event.modifiers());
            case KEY_UP -> ui.keyReleased(event.key(), event.scanCode(), event.modifiers());
            case SEND_ALL -> {
                if (picture instanceof LivePicture live) {
                    live.sendAll();
                }
            }
            case TYPED -> ui.charTyped((char) event.key(), event.modifiers());
        }
    }
}
