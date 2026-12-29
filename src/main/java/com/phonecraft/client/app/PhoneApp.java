package com.phonecraft.client.app;

import com.phonecraft.client.PhoneUi;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * An installed app: its home screen entry and what happens when it is tapped. The icon is a 16 by 16 texture shown at
 * double size. The badge is a number shown on the icon when it is above zero.
 */
public record PhoneApp(ResourceLocation id, Component title, ResourceLocation icon, Consumer<PhoneUi> launch,
        IntSupplier badge, boolean needsHand) {}
