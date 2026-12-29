package com.phonecraft.ai;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.slf4j.Logger;

/**
 * The small AI model that needs no setup. It runs in a process of its own on this computer, which starts with the first
 * question and stops when nobody asked anything for a while, because it takes about 2.5 GB of memory.
 */
final class BuiltInModel {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int CONTEXT_TOKENS = 12_288;
    private static final int MAX_ANSWER_TOKENS = 1_800;
    private static final int MAX_CHAT_TOKENS = 160;
    private static final double CHAT_TEMPERATURE = 0.3;
    private static final long IDLE_MILLIS = 10 * 60 * 1000L;
    private static final int START_SECONDS = 120;

    static {
        Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "PhoneCraft AI timer");
            thread.setDaemon(true);
            return thread;
        }).scheduleWithFixedDelay(BuiltInModel::stopIfIdle, 1, 1, TimeUnit.MINUTES);
    }

    private static Process process;
    private static int port;
    private static long lastUsed;

    private BuiltInModel() {}

    /** Asks for an app. */
    static String ask(List<AiMessage> messages, double temperature) throws AiException {
        return ask(body(messages, temperature, MAX_ANSWER_TOKENS));
    }

    /** Asks for a short answer in a chat. */
    static String chat(List<AiMessage> messages) throws AiException {
        JsonObject body = body(messages, CHAT_TEMPERATURE, MAX_CHAT_TOKENS);
        body.addProperty("repeat_penalty", 1.1); // It can get stuck in a loop otherwise.
        return ask(body);
    }

    /** Blocks until the whole answer has arrived. Only one question is answered at a time. */
    private static synchronized String ask(JsonObject body) throws AiException {
        try {
            ModelFiles.download();
            if (process == null || !process.isAlive()) {
                start();
            }
            HttpResponse<String> response = ClaudeClient.HTTP.send(request("/v1/chat/completions", Duration.ofMinutes(15))
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString())).build(),
                    HttpResponse.BodyHandlers.ofString());
            lastUsed = System.currentTimeMillis();
            if (response.statusCode() != 200) {
                LOGGER.warn("The built-in AI answered {}: {}", response.statusCode(), response.body());
                throw new AiException("phonecraft.ai.failed");
            }
            JsonObject choice = JsonParser.parseString(response.body()).getAsJsonObject().getAsJsonArray("choices").get(0).getAsJsonObject();
            // An answer that was cut off is still returned. It does not run, and the next try may be shorter.
            return choice.getAsJsonObject("message").get("content").getAsString();
        } catch (IOException | JsonParseException | IllegalStateException e) {
            LOGGER.warn("The built-in AI failed, see {}", ModelFiles.folder().resolve("log.txt"), e);
            stop();
            throw new AiException("phonecraft.ai.failed");
        } catch (InterruptedException e) {
            stop();
            Thread.currentThread().interrupt();
            throw new AiException("phonecraft.ai.failed");
        }
    }

    private static HttpRequest.Builder request(String path, Duration timeout) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(timeout);
    }

    private static JsonObject body(List<AiMessage> messages, double temperature, int maxTokens) {
        JsonArray array = new JsonArray();
        for (AiMessage message : messages) {
            JsonObject object = new JsonObject();
            object.addProperty("role", message.role());
            object.addProperty("content", message.content());
            array.add(object);
        }
        JsonObject body = new JsonObject();
        body.add("messages", array);
        body.addProperty("temperature", temperature);
        body.addProperty("max_tokens", maxTokens);
        return body;
    }

    private static void start() throws AiException, IOException, InterruptedException {
        Path folder = ModelFiles.folder();
        Path classes = folder.resolve("classes");
        String mainClass = ModelProcess.class.getName().replace('.', '/') + ".class";
        try (InputStream in = BuiltInModel.class.getResourceAsStream("/" + mainClass)) {
            Files.createDirectories(classes.resolve(mainClass).getParent());
            Files.copy(in, classes.resolve(mainClass), StandardCopyOption.REPLACE_EXISTING);
        }
        String classPath = classes + File.pathSeparator
                + ModelFiles.program().stream().map(Path::toString).collect(Collectors.joining(File.pathSeparator));
        Path unpacked = Files.createDirectories(folder.resolve("unpacked"));
        try (ServerSocket free = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            port = free.getLocalPort();
        }
        // Half of the processor stays free for the game.
        int threads = Math.max(1, Runtime.getRuntime().availableProcessors() / 2);
        process = new ProcessBuilder(java().toString(), "-Xmx128m", "-Dnet.ladenthin.llama.tmpdir=" + unpacked,
                "-cp", classPath, ModelProcess.class.getName(), "-m", ModelFiles.model().toString(),
                "--host", "127.0.0.1", "--port", String.valueOf(port), "-c", String.valueOf(CONTEXT_TOKENS), "-np", "1", "--cache-ram", "0",
                "-t", String.valueOf(threads), "-tb", String.valueOf(threads))
                .redirectErrorStream(true).redirectOutput(folder.resolve("log.txt").toFile()).start();
        LOGGER.info("Starting the built-in AI with {} threads", threads);
        for (int second = 0; second < START_SECONDS && process.isAlive(); second++) {
            Thread.sleep(1000);
            try {
                if (ClaudeClient.HTTP.send(request("/health", Duration.ofSeconds(5)).build(),
                        HttpResponse.BodyHandlers.discarding()).statusCode() == 200) {
                    return;
                }
            } catch (IOException e) {
                // It does not listen yet.
            }
        }
        throw new IOException("the program did not start");
    }

    /** The Java that runs the game. On Windows, javaw opens no window. */
    private static Path java() {
        Path bin = Path.of(System.getProperty("java.home"), "bin");
        for (String name : List.of("javaw.exe", "java.exe")) {
            if (Files.exists(bin.resolve(name))) {
                return bin.resolve(name);
            }
        }
        return bin.resolve("java");
    }

    private static synchronized void stopIfIdle() {
        if (process != null && System.currentTimeMillis() - lastUsed > IDLE_MILLIS) {
            stop();
        }
    }

    /** Not synchronized, so that a server that stops does not wait for an answer. */
    static void stop() {
        Process running = process;
        if (running != null) {
            running.destroy();
            process = null;
        }
    }
}
