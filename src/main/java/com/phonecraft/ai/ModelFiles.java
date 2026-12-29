package com.phonecraft.ai;

import com.mojang.logging.LogUtils;
import com.phonecraft.PhoneConfig;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import net.neoforged.fml.loading.FMLPaths;
import org.slf4j.Logger;

/**
 * The files of the built-in AI: the model, and the program that runs it on each system. They are far too big for the mod,
 * so they are downloaded once, and only used if they are exactly the files that were tested.
 */
final class ModelFiles {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String MAVEN = "https://repo1.maven.org/maven2/";
    /** Google's copy of the same files, for when the first refuses. */
    private static final String MAVEN_MIRROR = "https://maven-central.storage-download.googleapis.com/maven2/";
    private static final String LLAMA = MAVEN + "net/ladenthin/llama/6.0.0/llama-6.0.0";
    private static final int TRIES = 4;
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(20)).build();

    /** Of the model, which is nearly all there is to download. */
    private static final long MODEL_BYTES = 1_117_320_768L;
    private static volatile int percent = -1;

    private record Download(String url, String sha256) {
        Path path() {
            return folder().resolve(url.substring(url.lastIndexOf('/') + 1));
        }
    }

    private static final Download MODEL = new Download("https://huggingface.co/Qwen/Qwen2.5-Coder-1.5B-Instruct-GGUF/resolve/"
            + "f86cb2c1fa58255f8052cc32aeede1b7482d4361/qwen2.5-coder-1.5b-instruct-q4_k_m.gguf",
            "cc324af070c2ecbfd324a30884d2f951a7ff756aba85cb811a6ec436933bb046");
    private static final List<Download> PROGRAM = List.of(
            new Download(LLAMA + ".jar", "18bc9285798f22142141925d29270f687caa98debea4194af329e8d14e9c6393"),
            new Download(MAVEN + "org/slf4j/slf4j-api/2.0.9/slf4j-api-2.0.9.jar",
                    "0818930dc8d7debb403204611691da58e49d42c50b6ffcfdce02dadb7c3c2b6c"),
            new Download(MAVEN + "com/fasterxml/jackson/core/jackson-core/2.17.2/jackson-core-2.17.2.jar",
                    "721a189241dab0525d9e858e5cb604d3ecc0ede081e2de77d6f34fa5779a5b46"),
            new Download(MAVEN + "com/fasterxml/jackson/core/jackson-annotations/2.17.2/jackson-annotations-2.17.2.jar",
                    "873a606e23507969f9bbbea939d5e19274a88775ea5a169ba7e2d795aa5156e1"),
            new Download(MAVEN + "com/fasterxml/jackson/core/jackson-databind/2.17.2/jackson-databind-2.17.2.jar",
                    "c04993f33c0f845342653784f14f38373d005280e6359db5f808701cfae73c0c"));

    private ModelFiles() {}

    static Path folder() {
        return FMLPaths.GAMEDIR.get().resolve("phonecraft").resolve("ai");
    }

    static Path model() {
        return MODEL.path();
    }

    /** The jars of the program, for a class path. */
    static List<Path> program() throws AiException {
        return downloads().stream().map(Download::path).filter(path -> !path.equals(model())).toList();
    }

    static boolean isSupported() {
        return !systemName().contains("unknown") && !systemName().equals("macos-x86-64");
    }

    static boolean areReady() {
        try {
            return isSupported() && downloads().stream().allMatch(download -> Files.exists(download.path()));
        } catch (AiException e) {
            return false;
        }
    }

    /** How much of the model has arrived, or -1 when nothing is being downloaded. */
    static int percent() {
        return percent;
    }

    private static List<Download> downloads() throws AiException {
        List<Download> all = new ArrayList<>(PROGRAM);
        all.add(natives());
        all.add(MODEL);
        return all;
    }

    private static String systemName() {
        String system = System.getProperty("os.name").toLowerCase(Locale.ROOT);
        String processor = switch (System.getProperty("os.arch").toLowerCase(Locale.ROOT)) {
            case "amd64", "x86_64" -> "x86-64";
            case "aarch64", "arm64" -> "aarch64";
            default -> "unknown";
        };
        return (system.contains("mac") ? "macos" : system.contains("win") ? "windows" : system.contains("linux") ? "linux" : "unknown")
                + "-" + processor;
    }

    /** The part of the program that differs between systems. */
    private static Download natives() throws AiException {
        String name = systemName();
        return switch (name) {
            case "windows-x86-64" -> new Download(LLAMA + "-cpu-windows-x86-64.jar",
                    "3dffe33b2a59bdc1ea69aa40d7fd30dcaa7443fb3e6f085a8c8010ff652e346f");
            case "windows-aarch64" -> new Download(LLAMA + "-cpu-windows-aarch64.jar",
                    "92777f16d8529f628b9c981c75134c1688bc45070b98e61e63fd7985e45ad7d9");
            case "linux-x86-64" -> new Download(LLAMA + "-cpu-linux-x86-64.jar",
                    "ce405bbdec745004197deeb4b97f11fa8c9a17157eda20f4fecb4822ca3a5694");
            case "linux-aarch64" -> new Download(LLAMA + "-cpu-linux-aarch64.jar",
                    "c25b2dc1d1b28b3ff4821ad4da229ab59b41e22eb8d6bcbed6b59536afa195a9");
            case "macos-aarch64" -> new Download(LLAMA + "-metal-macos-aarch64.jar",
                    "455702da08ff108052350f9fa8e1e12c5d83ad03260acbb496640826df313686");
            default -> {
                LOGGER.warn("The built-in AI does not run on this computer ({}). Use Ollama or Claude instead.", name);
                throw new AiException("phonecraft.ai.off");
            }
        };
    }

    /** Downloads what is missing, or waits for a download that is going on. This can take many minutes. */
    static synchronized void download() throws AiException, InterruptedException {
        try {
            for (Download download : downloads()) {
                if (!Files.exists(download.path())) {
                    percent = Math.max(percent, 0);
                    download(download);
                }
            }
        } finally {
            percent = -1;
        }
    }

    private static void download(Download download) throws AiException, InterruptedException {
        Path part = download.path().resolveSibling(download.path().getFileName() + ".part");
        for (int attempt = 1; ; attempt++) {
            String url = attempt % 2 == 0 ? download.url().replace(MAVEN, MAVEN_MIRROR) : download.url();
            LOGGER.info("Downloading {} for the built-in AI", url);
            try {
                Files.createDirectories(folder());
                String sha256 = fetch(download, url, part);
                if (!sha256.equals(download.sha256())) {
                    Files.delete(part);
                    throw new IOException("the file is not the expected one, its sha256 is " + sha256);
                }
                Files.move(part, download.path(), StandardCopyOption.REPLACE_EXISTING);
                return;
            } catch (IOException e) {
                LOGGER.warn("Could not download {}: {}", url, e.toString());
                if (attempt == TRIES) {
                    throw new AiException("phonecraft.ai.download_failed");
                }
                Thread.sleep(attempt * 3000L);
            }
        }
    }

    /** Saves a file, going on where an earlier try ended, and returns its sha256. */
    private static String fetch(Download download, String url, Path target) throws IOException, InterruptedException, AiException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        long done = Files.exists(target) ? Files.size(target) : 0;
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofMinutes(1));
        if (done > 0) {
            request.header("Range", "bytes=" + done + "-");
        }
        HttpResponse<InputStream> response = HTTP.send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
        try (InputStream in = response.body()) {
            if (response.statusCode() == 416) { // It was complete after all, or it is of no use.
                add(digest, target);
                return HexFormat.of().formatHex(digest.digest());
            }
            if (response.statusCode() != 200 && response.statusCode() != 206) {
                throw new IOException("status " + response.statusCode());
            }
            if (response.statusCode() == 206) {
                add(digest, target);
            } else {
                done = 0;
            }
            try (OutputStream out = done > 0 ? Files.newOutputStream(target, StandardOpenOption.APPEND) : Files.newOutputStream(target)) {
                byte[] buffer = new byte[1 << 16];
                for (int length = in.read(buffer); length >= 0; length = in.read(buffer)) {
                    if (PhoneConfig.AI_BUILT_IN.get() == PhoneConfig.BuiltIn.OFF) {
                        throw new AiException("phonecraft.ai.built_in_off");
                    }
                    out.write(buffer, 0, length);
                    digest.update(buffer, 0, length);
                    done += length;
                    if (download == MODEL) {
                        percent = (int) (done * 100 / MODEL_BYTES);
                    }
                }
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static void add(MessageDigest digest, Path file) throws IOException {
        try (InputStream in = new DigestInputStream(Files.newInputStream(file), digest)) {
            in.transferTo(OutputStream.nullOutputStream());
        }
    }
}
