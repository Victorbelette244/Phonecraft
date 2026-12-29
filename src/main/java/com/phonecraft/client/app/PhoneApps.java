package com.phonecraft.client.app;

import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/** The apps on the home screen, in order. */
public final class PhoneApps {
    private static final Map<ResourceLocation, PhoneApp> APPS = new LinkedHashMap<>();

    private PhoneApps() {}

    public static synchronized void register(PhoneApp app) {
        if (APPS.putIfAbsent(app.id(), app) != null) {
            throw new IllegalArgumentException("Phone app registered twice: " + app.id());
        }
    }

    public static synchronized List<PhoneApp> all() {
        return new ArrayList<>(APPS.values());
    }
}
