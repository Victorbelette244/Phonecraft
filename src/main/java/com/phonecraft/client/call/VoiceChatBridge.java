package com.phonecraft.client.call;

import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * What calls and the mod Simple Voice Chat need to know of each other. Calls have their own sound, so all of this may be missing:
 * {@link VoiceChatPlugin} fills it in if that mod is there.
 */
final class VoiceChatBridge {
    /** Looks up a setting of that mod. */
    static volatile UnaryOperator<String> settings = name -> "";

    private VoiceChatBridge() {}

    /** The microphone that the player chose for voice chat, or an empty text. */
    static String microphone() {
        return settings.apply("microphone");
    }

    static String speaker() {
        return settings.apply("speaker");
    }

    /** Whether voice chat should leave out a player nearby, because the same voice comes out of the phone. */
    static boolean isHeardOnPhone(UUID speaker) {
        return Speaker.hears(speaker);
    }
}
