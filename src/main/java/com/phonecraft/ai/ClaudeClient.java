package com.phonecraft.ai;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Iterator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.slf4j.Logger;

/**
 * Asks Claude over plain HTTP. The official Java library would add Kotlin, OkHttp and Jackson to the mod,
 * which clash with other mods that ship them.
 */
final class ClaudeClient {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** The property is for tests, which answer in place of the real service. */
    private static final URI ENDPOINT =
            URI.create(System.getProperty("phonecraft.aiEndpoint", "https://api.anthropic.com/v1/messages"));
    private static final int MAX_TOKENS = 64_000;
    private static final int MAX_CHAT_TOKENS = 8_000;
    static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build();

    private ClaudeClient() {}

    /** Blocks until the whole answer has arrived, so it must not be called on the server's main thread. In a chat, it answers faster. */
    static String ask(String key, String model, String system, List<AiMessage> conversation, boolean chat) throws AiException {
        HttpRequest request = HttpRequest.newBuilder(ENDPOINT)
                .timeout(Duration.ofMinutes(5))
                .header("content-type", "application/json")
                .header("x-api-key", key.strip())
                .header("anthropic-version", "2026-10-21")
                .header("anthropic-beta", "server-side-fallback-2026-07-01")
                .POST(HttpRequest.BodyPublishers.ofString(body(model, system, conversation, chat).toString()))
                .build();
        try {
            HttpResponse<Stream<String>> response = HTTP.send(request, HttpResponse.BodyHandlers.ofLines());
            try (Stream<String> lines = response.body()) {
                if (response.statusCode() != 200) {
                    LOGGER.warn("The Claude API answered {}: {}", response.statusCode(),
                            lines.limit(20).collect(Collectors.joining(" ")));
                    throw new AiException(switch (response.statusCode()) {
                        case 401, 403 -> "phonecraft.ai.bad_key";
                        case 429, 529 -> "phonecraft.ai.overloaded";
                        default -> "phonecraft.ai.failed";
                    });
                }
                return read(lines.iterator(), chat);
            }
        } catch (IOException | UncheckedIOException | IllegalArgumentException | JsonParseException | IllegalStateException e) {
            // Only the kind of error is logged, because the message of a bad header repeats the key.
            LOGGER.warn("Could not reach the Claude API: {}", e.getClass().getSimpleName());
            throw new AiException("phonecraft.ai.failed");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AiException("phonecraft.ai.failed");
        }
    }

    private static JsonObject body(String model, String system, List<AiMessage> conversation, boolean chat) {
        JsonArray messages = new JsonArray();
        for (AiMessage turn : conversation) {
            JsonObject message = new JsonObject();
            message.addProperty("role", turn.role());
            message.addProperty("content", turn.content());
            messages.add(message);
        }
        JsonObject effort = new JsonObject();
        effort.addProperty("effort", chat ? "low" : "medium");
        JsonObject body = new JsonObject();
        body.addProperty("model", model);
        body.addProperty("max_tokens", chat ? MAX_CHAT_TOKENS : MAX_TOKENS);
        body.addProperty("stream", true);
        body.addProperty("fallbacks", "default");
        body.add("output_config", effort);
        body.addProperty("system", system);
        body.add("messages", messages);
        return body;
    }

    /** Collects the text from the stream of events. */
    private static String read(Iterator<String> lines, boolean chat) throws AiException {
        StringBuilder text = new StringBuilder();
        String stopReason = "";
        while (lines.hasNext()) {
            String line = lines.next();
            if (!line.startsWith("data:")) {
                continue;
            }
            JsonObject event = JsonParser.parseString(line.substring(5)).getAsJsonObject();
            switch (event.get("type").getAsString()) {
                case "content_block_delta" -> {
                    JsonObject delta = event.getAsJsonObject("delta");
                    if (delta.get("type").getAsString().equals("text_delta")) {
                        text.append(delta.get("text").getAsString());
                    }
                }
                case "message_delta" -> {
                    JsonObject delta = event.getAsJsonObject("delta");
                    if (delta.has("stop_reason") && !delta.get("stop_reason").isJsonNull()) {
                        stopReason = delta.get("stop_reason").getAsString();
                    }
                }
                case "error" -> {
                    LOGGER.warn("The Claude API stopped with an error: {}", event.get("error"));
                    throw new AiException("phonecraft.ai.overloaded");
                }
                default -> { }
            }
        }
        switch (stopReason) {
            case "end_turn" -> {
                return text.toString();
            }
            case "refusal" -> throw new AiException("phonecraft.ai.refused");
            case "max_tokens" -> {
                if (chat && !text.isEmpty()) {
                    return text.toString();
                }
                throw new AiException(chat ? "phonecraft.ai.failed" : "phonecraft.notice.app_too_big");
            }
            default -> throw new AiException("phonecraft.ai.failed");
        }
    }
}
