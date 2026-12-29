package com.phonecraft.ai;

import com.mojang.logging.LogUtils;
import com.phonecraft.PhoneConfig;
import com.phonecraft.PhoneConfig.Provider;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;

/** Writes apps with the AI from the config: Claude, a model in Ollama, or the small one that needs no setup. */
public final class AppAuthor {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int CLAUDE_FIXES = 2;
    /** Smaller models need more tries, and those are free. */
    private static final int LOCAL_FIXES = 4;
    /** The built-in model repeats its mistakes when shown them. It starts over instead, with more variation each time. */
    private static final double[] BUILT_IN_TRIES = {0.2, 0.5, 0.7, 0.9, 1.0};
    private static final int BUILT_IN_MAX_SOURCE = 6000;
    private static final List<String> BUILT_IN_EXAMPLES = List.of("timer", "dodge", "friends", "fortune", "coins", "guess");
    private static final String REQUEST = "-- request: ";
    private static final Pattern CODE_BLOCK = Pattern.compile("```(?:lua)?\\s*\\n(.*?)```", Pattern.DOTALL);
    private static final String RULES = """
            You write small apps for a phone inside Minecraft. Players describe an app in a sentence or two, in any
            language, and you answer with the complete Lua file and nothing else: no explanation and no code fences.
            Start the file with the name, author and icon comments, and draw a fitting icon. Set the author to AI.
            Make the app work well on the small screen, usable by mouse alone, with clear pixel art style visuals, and
            write its texts in the language of the request. Use only the functions in this guide, which is all there is.
            The apps in the guide only show how things work, so do not copy their icon or colors. In a game, the player
            must be able to steer and to lose or win, and a click starts it again. Declare every variable before the
            functions that use it, and check that everything the player asked for really happens.

            """;

    private AppAuthor() {}

    /** Whether the config names an AI that can be used. Claude needs a key. */
    public static boolean isSetUp() {
        return PhoneConfig.AI_PROVIDER.get() != Provider.CLAUDE || !PhoneConfig.AI_KEY.get().isBlank();
    }

    /**
     * Writes an app, or changes the existing one if it is not empty, and returns its source text. Blocks for minutes.
     * Calls onDownload first if the built-in model has to be downloaded.
     */
    public static String write(String name, String existing, String wish, Runnable onDownload) throws AiException, IOException {
        return switch (chosenProvider()) {
            case CLAUDE -> {
                String key = PhoneConfig.AI_KEY.get();
                String model = PhoneConfig.AI_MODEL.get();
                yield writeWithGuide((system, text) -> ClaudeClient.ask(key, model, system, List.of(AiMessage.user(text)), false), CLAUDE_FIXES, name, existing, wish);
            }
            case OLLAMA -> {
                String url = PhoneConfig.OLLAMA_URL.get();
                String model = PhoneConfig.OLLAMA_MODEL.get();
                yield writeWithGuide((system, text) -> OllamaClient.ask(url, model, system, List.of(AiMessage.user(text)), false), LOCAL_FIXES, name, existing, wish);
            }
            default -> writeWithExamples(existing, wish, onDownload);
        };
    }

    static Provider chosenProvider() {
        Provider provider = PhoneConfig.AI_PROVIDER.get();
        if (provider != Provider.AUTO) {
            return provider;
        }
        return !PhoneConfig.AI_KEY.get().isBlank() ? Provider.CLAUDE
                : OllamaClient.isReady(PhoneConfig.OLLAMA_URL.get(), PhoneConfig.OLLAMA_MODEL.get()) ? Provider.OLLAMA
                : Provider.BUILT_IN;
    }

    private interface Model {
        String ask(String system, String question) throws AiException;
    }

    private static String writeWithGuide(Model model, int fixes, String name, String existing, String wish) throws AiException, IOException {
        String system = RULES + resource("guide.md");
        String question = existing.isEmpty() ? "Write this app: " + wish
                : "Change this app: " + wish + "\nKeep its name, \"" + name + "\".\n\n" + existing;
        String source = code(model.ask(system, question));
        for (int fix = 0; fix < fixes; fix++) {
            String mistake = AppTrial.tryOut(source);
            if (mistake.isEmpty()) {
                return source;
            }
            LOGGER.info("The AI's app has a mistake, asking for a fix: {}", mistake);
            source = code(model.ask(system,
                    "This app stops with an error. Fix it and give the complete file again.\nError: " + mistake + "\n\n" + source));
        }
        if (!AppTrial.tryOut(source).isEmpty()) {
            throw new AiException("phonecraft.ai.broken");
        }
        return source;
    }

    /** For the built-in model. It is too small to follow a long guide, but good at adapting an example. */
    private static String writeWithExamples(String existing, String wish, Runnable onDownload) throws AiException, IOException {
        checkBuiltIn(onDownload);
        if (existing.length() > BUILT_IN_MAX_SOURCE) {
            throw new AiException("phonecraft.notice.app_too_big");
        }
        List<AiMessage> messages = new ArrayList<>();
        messages.add(new AiMessage("system", resource("light/guide.md")));
        for (String example : BUILT_IN_EXAMPLES) {
            String text = resource("light/" + example + ".lua");
            int firstLine = text.indexOf('\n');
            messages.add(new AiMessage("user", "Write this app: " + text.substring(REQUEST.length(), firstLine).strip()));
            messages.add(new AiMessage("assistant", text.substring(firstLine + 1)));
        }
        messages.add(new AiMessage("user", existing.isEmpty() ? "Write this app: " + wish
                : "Change this app: " + wish + "\nAnswer with the whole changed file.\n\n" + existing));
        for (double temperature : BUILT_IN_TRIES) {
            String source = code(BuiltInModel.ask(messages, temperature));
            String mistake = AppTrial.tryOut(source);
            if (mistake.isEmpty()) {
                return source;
            }
            LOGGER.info("The built-in AI's app has a mistake, starting over: {}", mistake);
        }
        throw new AiException("phonecraft.ai.broken");
    }

    /** Calls onDownload if the built-in model has to be downloaded first. */
    static void checkBuiltIn(Runnable onDownload) throws AiException {
        if (!BuiltInAi.isOn()) {
            throw new AiException("phonecraft.ai.built_in_off");
        }
        if (!ModelFiles.areReady()) {
            onDownload.run();
        }
    }

    private static String code(String answer) {
        Matcher block = CODE_BLOCK.matcher(answer);
        return (block.find() ? block.group(1) : answer).strip() + "\n";
    }

    private static String resource(String name) throws IOException {
        try (InputStream in = AppAuthor.class.getResourceAsStream("/assets/phonecraft/lua/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** Frees the memory of the built-in model. */
    public static void stop() {
        BuiltInModel.stop();
    }
}
