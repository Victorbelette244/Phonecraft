package com.phonecraft;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * config/phonecraft-common.toml. Only the server's copy is used, or your own in single player. It must stay a common
 * config: the game sends server configs to every player, and this one holds a secret key.
 */
public final class PhoneConfig {
    public enum Provider { AUTO, BUILT_IN, OLLAMA, CLAUDE }

    /** Whether the built-in AI may be downloaded and used. */
    public enum BuiltIn { ASK, ON, OFF }

    public static final ModConfigSpec.EnumValue<Provider> AI_PROVIDER;
    public static final ModConfigSpec.EnumValue<BuiltIn> AI_BUILT_IN;
    public static final ModConfigSpec.ConfigValue<String> OLLAMA_MODEL;
    public static final ModConfigSpec.ConfigValue<String> OLLAMA_URL;
    public static final ModConfigSpec.ConfigValue<String> AI_KEY;
    public static final ModConfigSpec.ConfigValue<String> AI_MODEL;
    public static final ModConfigSpec.IntValue AI_DAILY_LIMIT;
    public static final ModConfigSpec.IntValue AI_CHAT_LIMIT;
    /** In megabytes. */
    public static final ModConfigSpec.IntValue MUSIC_MAX_SONG;
    public static final ModConfigSpec.IntValue MUSIC_MAX_LIBRARY;
    public static final ModConfigSpec SPEC;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.comment("The AI on the phone, which chats and writes apps.").push("ai");
        AI_PROVIDER = builder.comment("Which AI to use:",
                "BUILT_IN is a small free AI that needs no setup. It is for simple apps. The server downloads it once",
                "(1.2 GB), if you turn it on below. While it writes, it takes about 2.5 GB of memory beside the game's.",
                "OLLAMA is a bigger free AI on your own computer. Install Ollama from https://ollama.com on the server's",
                "computer, then run: ollama pull qwen2.5-coder:7b",
                "CLAUDE is the Claude API. It writes better apps, but needs a key, and the owner of the key pays for it.",
                "AUTO is CLAUDE if there is a key below, or else OLLAMA if it runs, or else BUILT_IN.").defineEnum("provider", Provider.AUTO);
        AI_BUILT_IN = builder.comment("Whether to download and use the BUILT_IN AI. With ASK, the first operator who joins gets to choose,",
                "or you in single player. It can also be changed on the phone, in Settings.").defineEnum("builtIn", BuiltIn.ASK);
        OLLAMA_MODEL = builder.comment("The Ollama model for OLLAMA. Bigger models write better apps, but need more memory.")
                .define("ollamaModel", "qwen2.5-coder:7b");
        OLLAMA_URL = builder.comment("Where Ollama runs. Change this only if it is on another computer.")
                .define("ollamaUrl", "http://127.0.0.1:11434");
        AI_KEY = builder.comment("Your Claude API key, from https://platform.claude.com. Only for CLAUDE.",
                "Keep it secret: anyone who has it can spend your credit. It is never sent to players.").define("apiKey", "");
        AI_MODEL = builder.comment("The Claude model to use.").define("model", "claude-opus-5-6");
        AI_DAILY_LIMIT = builder.comment("How many apps each player may ask for in 24 hours.").defineInRange("dailyLimitPerPlayer", 10, 0, 1000);
        AI_CHAT_LIMIT = builder.comment("How many chat messages each player may send to the AI in 24 hours.").defineInRange("dailyMessagesPerPlayer", 100, 0, 10000);
        builder.pop();
        builder.comment("The Music app. The songs that players add are kept in the world folder, in phonecraft/music.").push("music");
        MUSIC_MAX_SONG = builder.comment("How big a song that a player adds can be, in megabytes. With 0, nobody can add songs.")
                .defineInRange("maxSongMegabytes", 25, 0, 200);
        MUSIC_MAX_LIBRARY = builder.comment("How much all songs of one player can take, in megabytes.").defineInRange("maxMegabytesPerPlayer", 500, 0, 100000);
        SPEC = builder.pop().build();
    }

    private PhoneConfig() {}
}
