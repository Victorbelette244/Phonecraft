package com.phonecraft.ai;

import java.io.IOException;

/**
 * The main class of the process that runs the built-in AI model. The model gets a process of its own, so that a crash or
 * a lack of memory there can not stop the game. This class is copied out of the mod and must not use anything from it.
 */
public final class ModelProcess {
    private ModelProcess() {}

    public static void main(String[] args) throws Exception {
        Thread watcher = new Thread(() -> {
            try {
                while (System.in.read() >= 0) { }
            } catch (IOException e) {
                // Treated like the end of the input.
            }
            Runtime.getRuntime().halt(0); // The game is gone, however it ended.
        });
        watcher.setDaemon(true);
        watcher.start();
        Class.forName("net.ladenthin.llama.server.NativeServer").getMethod("main", String[].class).invoke(null, (Object) args);
    }
}
