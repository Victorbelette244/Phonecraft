package com.phonecraft.ai;

/** A failure of the AI that the player should hear about. The message is a translation key. */
public final class AiException extends Exception {
    AiException(String key) {
        super(key);
    }
}
