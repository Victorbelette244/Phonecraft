package com.phonecraft.client;

import com.mojang.logging.LogUtils;
import com.phonecraft.PhoneCraft;
import com.phonecraft.data.AppFiles;
import com.phonecraft.lua.AppExport;
import com.phonecraft.lua.AppManifest;
import com.phonecraft.lua.LuaApp;
import com.phonecraft.lua.LuaAppException;
import com.phonecraft.network.Packets;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.loading.FMLPaths;
import org.slf4j.Logger;

/** Installs .lua files from the player's computer, dropped on the phone or picked from the apps folder. */
public final class AppImporter {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final List<String> EXAMPLES = List.of("snake.lua", "calculator.lua", "waypoints.lua", "guide.md");

    private AppImporter() {}

    /** The apps folder. The first time, it is made with the example apps and the guide inside. */
    public static Path folder() {
        Path folder = FMLPaths.GAMEDIR.get().resolve("phonecraft").resolve("apps");
        if (!Files.isDirectory(folder)) {
            try {
                Files.createDirectories(folder);
                for (String name : EXAMPLES) {
                    try (InputStream in = Minecraft.getInstance().getResourceManager().open(PhoneCraft.id("lua/" + name))) {
                        Files.copy(in, folder.resolve(name));
                    }
                }
            } catch (IOException e) {
                LOGGER.error("Could not prepare the apps folder {}", folder, e);
            }
        }
        return folder;
    }

    public static List<Path> files() {
        try (Stream<Path> files = Files.list(folder())) {
            return files.filter(AppImporter::isApp).sorted().toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    private static boolean isApp(Path file) {
        return file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(AppExport.EXTENSION);
    }

    public static void install(Path file) {
        if (!isApp(file)) {
            ClientPhone.showNotice(Component.translatable("phonecraft.notice.not_lua"));
            return;
        }
        try {
            if (Files.size(file) > AppManifest.MAX_SOURCE) {
                ClientPhone.showNotice(Component.translatable("phonecraft.notice.app_too_big"));
                return;
            }
            // Text that is not valid UTF-8 is read anyway, with replacement characters.
            String source = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
            LuaApp.checkSyntax(source);
            byte[] packed = AppFiles.pack(source);
            if (packed.length > AppFiles.MAX_PACKED) {
                ClientPhone.showNotice(Component.translatable("phonecraft.notice.app_too_big"));
                return;
            }
            String name = file.getFileName().toString();
            String shortName = name.substring(0, Math.min(AppManifest.MAX_NAME, name.length() - AppExport.EXTENSION.length()));
            ClientPhone.send(number -> new Packets.InstallApp(number, shortName, packed));
        } catch (LuaAppException e) {
            ClientPhone.showNotice(Component.literal(e.getMessage()));
        } catch (IOException e) {
            LOGGER.error("Could not read {}", file, e);
            ClientPhone.showNotice(Component.translatable("phonecraft.notice.app_failed"));
        }
    }
}
