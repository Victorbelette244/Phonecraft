package com.phonecraft.client;

import com.phonecraft.client.PhoneUi.Clip;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;

/** What a display shows: the interface of a phone, or the desktop of a laptop. All places are in units from its top left. */
public interface DeviceUi {
    int width();

    int height();

    void resize(int width, int height);

    void tick();

    void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick, Clip clip);

    boolean mouseClicked(double x, double y, int button);

    void mouseReleased(double x, double y, int button);

    boolean mouseDragged(double moveX, double moveY);

    void mouseScrolled(double x, double y, double amount);

    boolean keyPressed(int key, int scanCode, int modifiers);

    void keyReleased(int key, int scanCode, int modifiers);

    boolean charTyped(char character, int modifiers);

    /** Whether the mouse should stay in place now, for a game that is played with its moves. */
    boolean wantsMouse();

    void mouseCaught(boolean caught);

    /** Installs apps, or adds music, from files of the player. */
    void installApps(List<Path> files);

    /** Closes whatever is open. */
    void closeApp();
}
