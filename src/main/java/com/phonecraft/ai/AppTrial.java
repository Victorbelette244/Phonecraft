package com.phonecraft.ai;

import com.phonecraft.client.AppArea;
import com.phonecraft.lua.AppManifest;
import com.phonecraft.lua.DrawCommand;
import com.phonecraft.lua.LuaApp;
import com.phonecraft.lua.LuaAppException;
import java.util.List;
import java.util.Map;

/** Tries out an app that an AI wrote, to find mistakes before a player sees them. */
public final class AppTrial {
    private static final int TRIAL_TICKS = 40;
    private static final int SIDEWAYS_WIDTH = 192;
    private static final int SIDEWAYS_HEIGHT = 110;
    private static final List<String> TRIAL_KEYS = List.of("left", "right", "up", "down", "space", "enter", "backspace");

    private AppTrial() {}

    /**
     * Runs an app for a moment on a pretend phone, under the usual limits, and uses everything it shows.
     * Returns what is wrong with it, or an empty text.
     */
    public static String tryOut(String source) {
        String mistake = tryOut(source, AppArea.UPRIGHT_WIDTH, AppArea.UPRIGHT_HEIGHT);
        // An app that says it can be on its side has to keep that promise.
        return mistake.isEmpty() && AppManifest.parse(source, "").sideways() ? tryOut(source, SIDEWAYS_WIDTH, SIDEWAYS_HEIGHT) : mistake;
    }

    private static String tryOut(String source, int width, int height) {
        try {
            LuaApp app = new LuaApp(source, width, height, Map.of(), new TrialHost());
            if (app.picture().isEmpty()) {
                return "nothing is drawn. draw() must be a global function, not a local one";
            }
            for (int tick = 0; tick < TRIAL_TICKS; tick++) {
                app.tick();
                for (DrawCommand command : app.picture()) {
                    if (command instanceof DrawCommand.Button button) {
                        int x = button.x() + button.width() / 2;
                        int y = button.y() + button.height() / 2;
                        // Later, a list may well have grown past the bottom, for the player to scroll.
                        boolean hidden = y < 0 || y >= height;
                        if (x < 0 || x >= width || tick == 0 && hidden) {
                            return "the button \"" + button.label() + "\" is outside of the screen, which is " + width + " wide and " + height + " high";
                        }
                        app.tap(x, y);
                    }
                }
                app.tap(tick * 37 % width, tick * 53 % height);
                app.drag(1, -1);
                app.scroll(tick % 2 == 0 ? 1 : -1);
                app.typed("a");
                app.key(TRIAL_KEYS.get(tick % TRIAL_KEYS.size()));
            }
            return "";
        } catch (LuaAppException e) {
            return e.getMessage();
        }
    }

    private static final class TrialHost implements LuaApp.Host {
        @Override
        public int textWidth(String text) {
            return text.length() * 5;
        }

        @Override
        public String number() {
            return "555-0123";
        }

        @Override
        public long dayTime() {
            return 1000;
        }

        @Override
        public String playerName() {
            return "Steve";
        }

        @Override
        public double[] position() {
            return new double[] {0.5, 64, 0.5};
        }

        @Override
        public String dimension() {
            return "minecraft:overworld";
        }

        @Override
        public float health() {
            return 20;
        }

        @Override
        public float direction() {
            return 90;
        }

        @Override
        public int mouseX() {
            return 0;
        }

        @Override
        public int mouseY() {
            return 0;
        }

        @Override
        public void notice(String text) {}

        @Override
        public void note(String instrument, int note) {}
    }
}
