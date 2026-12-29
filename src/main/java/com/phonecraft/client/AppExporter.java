package com.phonecraft.client;

import com.mojang.logging.LogUtils;
import com.phonecraft.data.AppInfo;
import com.phonecraft.lua.AppExport;
import com.phonecraft.network.StoreService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import net.minecraft.Util;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;

/** Saves apps as .lua files in the apps folder of the player's computer, from where they can be imported again. */
public final class AppExporter {
    private static final Logger LOGGER = LogUtils.getLogger();

    private AppExporter() {}

    /** Saves the app, and opens the folder that it is in. */
    public static void export(AppInfo app) {
        if (StoreService.isPartOfMod(app.hash())) {
            ClientPhone.showNotice(Component.translatable("phonecraft.notice.part_of_mod"));
            return;
        }
        if (Device.current().isUsedByOther()) {
            ClientPhone.showNotice(Component.translatable("phonecraft.notice.export_on_own"));
            return;
        }
        String source = ClientPhone.source(app.hash());
        if (source == null) {
            ClientPhone.showNotice(Component.translatable("phonecraft.lua.loading"));
            return;
        }
        try {
            Path file = write(AppImporter.folder(), app.name(), AppExport.text(source, app.name(), app.author()));
            ClientPhone.showNotice(Component.translatable("phonecraft.notice.app_exported", file.getFileName().toString()));
            Util.getPlatform().openPath(file.getParent());
        } catch (IOException e) {
            LOGGER.error("Could not export {}", app.name(), e);
            ClientPhone.showNotice(Component.translatable("phonecraft.notice.export_failed"));
        }
    }

    /** Never replaces a file with another text, because the player may have changed it. */
    private static Path write(Path folder, String app, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        for (int number = 1; ; number++) {
            Path file = folder.resolve(AppExport.fileName(app, number));
            if (!Files.exists(file)) {
                return Files.write(file, bytes);
            }
            if (Files.isRegularFile(file) && Arrays.equals(Files.readAllBytes(file), bytes)) {
                return file;
            }
        }
    }
}
