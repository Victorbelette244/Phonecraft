package com.phonecraft.ai;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Iterator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.slf4j.Logger;

/** Asks a free AI model that runs in Ollama, on the server's own computer or another one the owner chose. */
final class OllamaClient {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Room for the guide, an app and the answer. Ollama's own default is too small and cuts off the start of the guide. */
    private static final int CONTEXT_TOKENS = 16_384;
    private static final int MAX_ANSWER_TOKENS = 6_000;
    private static final int MAX_CHAT_TOKENS = 1_000;

    private OllamaClient() {}

    /** Whether Ollama runs there and has the model. */
    static boolean isReady(String url, String model) {
        try {
            HttpResponse<String> response = ClaudeClient.HTTP.send(HttpRequest.newBuilder(address(url, "/api/tags"))
                    .timeout(Duration.ofSeconds(5)).build(), HttpResponse.BodyHandlers.ofString());
            for (JsonElement element : JsonParser.parseString(response.body()).getAsJsonObject().getAsJsonArray("models")) {
                String name = element.getAsJsonObject().get("name").getAsString();
                if (name.equals(model) || name.equals(model + ":latest")) {
                    return true;
                }
            }
        } catch (IOException | RuntimeException e) {
            // Nothing that can be used runs there.
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return false;
    }

    private static URI address(String url, String path) {
        return URI.create(url.strip().replaceAll("/+$", "") + path);
    }

    /** Blocks until the whole answer has arrived, which can take many minutes on a slow computer. */
    static String ask(String url, String model, String system, List<AiMessage> conversation, boolean chat) throws AiException {
        try {
            HttpRequest request = HttpRequest.newBuilder(address(url, "/api/chat"))
                    // Nothing arrives while the model loads and reads the question.
                    .timeout(Duration.ofMinutes(15))
                    .header("content-type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body(model, system, conversation, chat).toString()))
                    .build();
            HttpResponse<Stream<String>> response = ClaudeClient.HTTP.send(request, HttpResponse.BodyHandlers.ofLines());
            try (Stream<String> lines = response.body()) {
                if (response.statusCode() != 200) {
                    LOGGER.warn("Ollama answered {}: {}", response.statusCode(), lines.limit(20).collect(Collectors.joining(" ")));
                    if (response.statusCode() == 404) {
                        LOGGER.warn("Download the model on the computer that runs Ollama with: ollama pull {}", model);
                        throw new AiException("phonecraft.ai.no_model");
                    }
                    throw new AiException("phonecraft.ai.failed");
                }
                return read(lines.iterator(), chat);
            }
        } catch (ConnectException e) {
            LOGGER.warn("Ollama is not running at {}", url);
            throw new AiException("phonecraft.ai.off");
        } catch (IOException | UncheckedIOException | IllegalArgumentException | JsonParseException | IllegalStateException e) {
            LOGGER.warn("Could not use Ollama at {}", url, e);
            throw new AiException("phonecraft.ai.failed");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AiException("phonecraft.ai.failed");
        }
    }

    private static JsonObject body(String model, String system, List<AiMessage> conversation, boolean chat) {
        JsonArray messages = new JsonArray();
        messages.add(message("system", system));
        conversation.forEach(turn -> messages.add(message(turn.role(), turn.content())));
        JsonObject options = new JsonObject();
        options.addProperty("num_ctx", CONTEXT_TOKENS);
        options.addProperty("num_predict", chat ? MAX_CHAT_TOKENS : MAX_ANSWER_TOKENS);
        options.addProperty("temperature", chat ? 0.7 : 0.3);
        JsonObject body = new JsonObject();
        body.addProperty("model", model);
        body.addProperty("stream", true);
        body.add("options", options);
        body.add("messages", messages);
        return body;
    }

    private static JsonObject message(String role, String content) {
        JsonObject message = new JsonObject();
        message.addProperty("role", role);
        message.addProperty("content", content);
        return message;
    }

    /** Collects the text from the lines of the answer, each a JSON object. */
    private static String read(Iterator<String> lines, boolean chat) throws AiException {
        StringBuilder text = new StringBuilder();
        while (lines.hasNext()) {
            String line = lines.next();
            if (line.isBlank()) {
                continue;
            }
            JsonObject event = JsonParser.parseString(line).getAsJsonObject();
            if (event.has("error")) {
                LOGGER.warn("Ollama stopped with an error: {}", event.get("error"));
                throw new AiException("phonecraft.ai.failed");
            }
            JsonObject message = event.getAsJsonObject("message");
            if (message != null && message.has("content")) {
                text.append(message.get("content").getAsString());
            }
            if (event.has("done") && event.get("done").getAsBoolean()) {
                if (!chat && event.has("done_reason") && event.get("done_reason").getAsString().equals("length")) {
                    throw new AiException("phonecraft.notice.app_too_big");
                }
                return text.toString();
            }
        }
        throw new AiException("phonecraft.ai.failed");
    }
}
