package com.phonecraft.ai;

import com.phonecraft.PhoneConfig;
import com.phonecraft.PhoneConfig.BuiltIn;
import com.phonecraft.PhoneConfig.Provider;
import java.util.function.Consumer;

/** The choice of whether to have the built-in AI, which is a big download. */
public final class BuiltInAi {
    /** A percentage of -1 means that nothing is being downloaded. */
    public record Status(boolean on, boolean ready, int percent) {}

    private BuiltInAi() {}

    /** Whether someone still has to choose. Not when another AI is set up, or when this one can not run here. */
    public static boolean mustAsk() {
        Provider provider = PhoneConfig.AI_PROVIDER.get();
        boolean wanted = provider == Provider.BUILT_IN || provider == Provider.AUTO && PhoneConfig.AI_KEY.get().isBlank();
        return wanted && PhoneConfig.AI_BUILT_IN.get() == BuiltIn.ASK && ModelFiles.isSupported() && !ModelFiles.areReady();
    }

    public static Status status() {
        return new Status(isOn(), ModelFiles.areReady(), ModelFiles.percent());
    }

    /** Files from before there was a choice may be used. */
    static boolean isOn() {
        BuiltIn choice = PhoneConfig.AI_BUILT_IN.get();
        return choice == BuiltIn.ON || choice == BuiltIn.ASK && ModelFiles.areReady();
    }

    /** Keeps the choice, and starts or stops the download. Once that ends, onDone gets a text to show. */
    public static void set(boolean on, Consumer<String> onDone) {
        PhoneConfig.AI_BUILT_IN.set(on ? BuiltIn.ON : BuiltIn.OFF);
        PhoneConfig.SPEC.save();
        if (on) {
            downloadIfOn(onDone);
        } else {
            BuiltInModel.stop();
        }
    }

    /** Also goes on with a download that was interrupted. */
    public static void downloadIfOn(Consumer<String> onDone) {
        if (PhoneConfig.AI_BUILT_IN.get() == BuiltIn.ON && !ModelFiles.areReady() && ModelFiles.percent() < 0) {
            Thread thread = new Thread(() -> {
                String result = "phonecraft.ai.ready";
                try {
                    ModelFiles.download();
                } catch (AiException e) {
                    result = e.getMessage();
                } catch (InterruptedException e) {
                    return;
                }
                if (isOn()) {
                    onDone.accept(result);
                }
            }, "PhoneCraft AI download");
            thread.setDaemon(true);
            thread.start();
        }
    }
}
