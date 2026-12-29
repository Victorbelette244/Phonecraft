package com.phonecraft.lua;

/** A mistake in an app, or an app stopped by its limits. The message is meant for the person who uses the app. */
public final class LuaAppException extends Exception {
    LuaAppException(String message) {
        super(message, null, false, false);
    }
}
