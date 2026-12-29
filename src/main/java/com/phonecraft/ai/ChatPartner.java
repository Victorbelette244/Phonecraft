package com.phonecraft.ai;

import com.phonecraft.PhoneConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Chats with the AI from the config, the same one that writes apps. */
public final class ChatPartner {
    /** The longest answer that is kept. */
    public static final int MAX_ANSWER = 1500;
    private static final int BUILT_IN_HISTORY = 8;

    /** What the AI says, or the app it should write: a new one if the name is empty, or else a change to that one. */
    public record Reply(String text, AppWish wish) {}

    public record AppWish(String app, String request) {}

    private static final String RULES = """
            You are the AI on the phone of a player in Minecraft 1.21.1. You chat about anything: the game, ideas, jokes,
            everyday questions. Answer in the language of the player, in plain text without Markdown. The screen is
            small, so use one to four short sentences unless the player wants more. If you are not sure, say so. A message
            can start with facts from the game's server, which are right. The player does not see them.

            You can also make apps and games for this phone. When the player asks for one, do not describe it or write
            code, but answer with only this line, in which you describe the whole app, with all that the player said about it:
            NEW APP: <description, at most 400 characters>
            When the player wants something changed in an app on this phone, answer with only this line:
            CHANGE APP <name>: <what to change>
            Another part of the phone then does the work. When the player only asks what you can do, just talk.
            """;
    private static final Pattern NEW_APP = Pattern.compile("^\\W*NEW APP:\\s*(.+)", Pattern.DOTALL);
    private static final Pattern CHANGE_APP = Pattern.compile("^\\W*CHANGE APP\\s+(.+?):\\s+(.+)", Pattern.DOTALL);

    private static final String BUILT_IN_RULES = "You are the friendly AI on the phone of a Minecraft player. You are not a player. "
            + "You chat about anything and answer in one to three short sentences of plain text, in the language of the player. "
            + "The server gives you facts with some questions. They are always right, so answer with them and add nothing to them. "
            + "If you do not know something, say so.";
    /** Examples do more for a small model than rules. */
    private static final List<AiMessage> BUILT_IN_EXAMPLES = List.of(
            AiMessage.user("hi"),
            AiMessage.assistant("Hey! What are you up to today?"),
            AiMessage.user(withFacts("Torch, crafted from: 1 Coal (or similar), 1 Stick. Makes 4.", "how can i make torches")),
            AiMessage.assistant("Craft 1 coal and 1 stick together, and you get 4 torches."),
            AiMessage.user("qui es-tu ?"),
            AiMessage.assistant("Je suis l'IA de ton téléphone. On peut discuter de tout, et je peux aussi te créer des applis."),
            AiMessage.user(withFacts("Pigs follow and breed with carrots, potatoes and beetroots.", "how do i get more pigs")),
            AiMessage.assistant("Feed two pigs a carrot, potato or beetroot each, and they will have a baby."),
            AiMessage.user("i am bored"),
            AiMessage.assistant("How about a build challenge: a tiny house in a 5x5 area, using only three kinds of blocks?"));

    /** The built-in model does not notice by itself that it should make an app. */
    private static final Pattern WANTS_APP = Pattern.compile("\\b(make|create|build|write|code|program|generate|design|want|need|give"
            + "|fais|faire|cree|creer|ecris|code|programme|veux|voudrais|donne)\\b.*\\b(app|apps|game|minigame|application|appli|jeu)\\b");
    private static final Pattern ONLY_ASKS = Pattern.compile("^ (how|what|which|why|when|where|who|do|does|did|is|are|should"
            + "|comment|quel|quelle|quels|quelles|pourquoi|quand|ou|qui|est) ");

    /** Right after it made an app, these words are about that app. */
    private static final Pattern WANTS_CHANGE = Pattern.compile("\\b(make|change|add|fix|remove|put|use|should|doesn t|does not|work|too|more|less"
            + "|bigger|smaller|faster|slower|ajoute|ajouter|changer|corrige|enleve|mets|marche|trop|plus|moins)\\b");

    private ChatPartner() {}

    private static String withFacts(String facts, String text) {
        return facts.isEmpty() ? text : "Facts:\n" + facts + "\n\n" + text;
    }

    /**
     * Answers the last message of a conversation, which is from the player. The facts are about that message, and the apps
     * are the names of those on the phone. The last app is the one that was finished just before that message, or empty.
     * Blocks until the answer is there.
     */
    public static Reply answer(List<AiMessage> conversation, String facts, List<String> apps, String lastApp, Runnable onDownload) throws AiException {
        List<AiMessage> messages = new ArrayList<>(conversation);
        String question = messages.removeLast().content();
        messages.add(AiMessage.user(withFacts(facts, question)));
        String rules = apps.isEmpty() ? RULES : RULES + "The apps on this phone: " + String.join(", ", apps) + "\n";
        return switch (AppAuthor.chosenProvider()) {
            case CLAUDE -> understand(ClaudeClient.ask(PhoneConfig.AI_KEY.get(), PhoneConfig.AI_MODEL.get(), rules, messages, true), apps);
            case OLLAMA -> understand(OllamaClient.ask(PhoneConfig.OLLAMA_URL.get(), PhoneConfig.OLLAMA_MODEL.get(), rules, messages, true), apps);
            default -> wantsApp(question) ? new Reply("", new AppWish("", question))
                    : wantsChange(lastApp, question) ? new Reply("", new AppWish(lastApp, question)) : askBuiltIn(messages, onDownload);
        };
    }

    private static Reply askBuiltIn(List<AiMessage> conversation, Runnable onDownload) throws AiException {
        AppAuthor.checkBuiltIn(onDownload);
        List<AiMessage> messages = new ArrayList<>();
        messages.add(new AiMessage("system", BUILT_IN_RULES));
        messages.addAll(BUILT_IN_EXAMPLES);
        messages.addAll(conversation.subList(Math.max(0, conversation.size() - BUILT_IN_HISTORY), conversation.size()));
        return new Reply(clean(BuiltInModel.chat(messages)), null);
    }

    /** Whether the player asks for an app. Questions about apps do not count, but "can you make me a game" does. */
    public static boolean wantsApp(String text) {
        String words = GameFacts.words(text);
        return WANTS_APP.matcher(words).find() && !ONLY_ASKS.matcher(words).find();
    }

    /** Whether the player wants something else about the app that was just made. */
    public static boolean wantsChange(String lastApp, String text) {
        String words = GameFacts.words(text);
        return !lastApp.isEmpty() && WANTS_CHANGE.matcher(words).find() && !ONLY_ASKS.matcher(words).find();
    }

    /** Finds out whether an answer asks for an app. One about an app that is not there becomes a new app. */
    public static Reply understand(String answer, List<String> apps) {
        String text = clean(answer);
        Matcher change = CHANGE_APP.matcher(text);
        if (change.find()) {
            String name = change.group(1).strip();
            return new Reply("", new AppWish(apps.stream().filter(name::equalsIgnoreCase).findFirst().orElse(""), change.group(2).strip()));
        }
        Matcher fresh = NEW_APP.matcher(text);
        return fresh.find() ? new Reply("", new AppWish("", fresh.group(1).strip())) : new Reply(text, null);
    }

    /** Without the thoughts that some models write first, and without the Markdown that the phone does not show. */
    private static String clean(String answer) {
        String text = answer.replaceAll("(?s)<think>.*?</think>", "").replaceAll("\\*\\*|```\\w*|`", "").replaceAll("\\n{3,}", "\n\n").strip();
        return text.length() <= MAX_ANSWER ? text : text.substring(0, MAX_ANSWER - 1) + "…";
    }
}
