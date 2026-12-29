package com.phonecraft.network;

import com.mojang.logging.LogUtils;
import com.phonecraft.PhoneConfig;
import com.phonecraft.ai.AiException;
import com.phonecraft.ai.AiMessage;
import com.phonecraft.ai.AppAuthor;
import com.phonecraft.ai.ChatPartner;
import com.phonecraft.ai.GameFacts;
import com.phonecraft.data.AiChats;
import com.phonecraft.data.AiChats.Entry;
import com.phonecraft.data.AiChats.Kind;
import com.phonecraft.data.AppFiles;
import com.phonecraft.data.AppInfo;
import com.phonecraft.data.PhoneStorage;
import com.phonecraft.lua.AppManifest;
import com.phonecraft.network.Packets.AiChat.Activity;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringUtil;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.slf4j.Logger;

/**
 * The AI app on the server. Each phone, tablet and television has one conversation, in which the AI answers and writes
 * apps for that device. Everything here runs on the server's main thread, except for waiting for the AI.
 */
public final class AiChatService {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long DAY_MILLIS = 24 * 60 * 60 * 1000L;
    /** How many entries the AI gets to see. */
    private static final int MEMORY = 24;

    private static final ExecutorService WRITERS = threads("PhoneCraft app writer", 2);
    private static final ExecutorService CHATTERS = threads("PhoneCraft AI chat", 4);

    /** What the AI does for each number now. Numbers for which it does nothing are not in it. */
    private static final Map<String, Activity> ACTIVE = new HashMap<>();
    /** When each player asked for apps and sent messages in the last 24 hours. */
    private static final Map<UUID, Deque<Long>> WISHES = new HashMap<>();
    private static final Map<UUID, Deque<Long>> MESSAGES = new HashMap<>();

    private interface Work<T> {
        T run() throws AiException, IOException;
    }

    private AiChatService() {}

    private static ExecutorService threads(String name, int count) {
        return Executors.newFixedThreadPool(count, task -> {
            Thread thread = new Thread(task, name);
            thread.setDaemon(true);
            return thread;
        });
    }

    static void open(ServerPlayer player, Packets.OpenAiChat packet) {
        send(player, packet.number());
    }

    static void clear(ServerPlayer player, Packets.ClearAiChat packet) {
        if (!ACTIVE.containsKey(packet.number())) {
            AiChats.get(player.server).clear(packet.number());
        }
        send(player, packet.number());
    }

    private static void send(ServerPlayer player, String number) {
        PhoneService.send(player, new Packets.AiChat(number, AiChats.get(player.server).chat(number), ACTIVE.getOrDefault(number, Activity.NONE)));
    }

    static void ask(ServerPlayer player, Packets.AskAi packet) {
        String number = packet.number();
        String text = StringUtil.filterText(packet.text()).strip();
        if (text.isEmpty() || ACTIVE.containsKey(number)) {
            return;
        }
        if (packet.wantsApp()) {
            add(player.server, number, new Entry(Kind.WISH, text, packet.app()));
            write(player, number, packet.app(), text);
        } else {
            add(player.server, number, new Entry(Kind.MESSAGE, text, ""));
            chat(player, number, text);
        }
        send(player, number);
    }

    private static void add(MinecraftServer server, String number, Entry entry) {
        AiChats.get(server).add(number, entry);
    }

    private static void problem(MinecraftServer server, String number, String key) {
        add(server, number, new Entry(Kind.PROBLEM, key, ""));
    }

    private static boolean takeTurn(Map<UUID, Deque<Long>> all, UUID player, int limit) {
        long now = System.currentTimeMillis();
        Deque<Long> turns = all.computeIfAbsent(player, id -> new ArrayDeque<>());
        turns.removeIf(turn -> now - turn > DAY_MILLIS);
        if (turns.size() >= limit) {
            return false;
        }
        turns.add(now);
        return true;
    }

    // Chatting

    private static void chat(ServerPlayer player, String number, String text) {
        MinecraftServer server = player.server;
        if (!AppAuthor.isSetUp()) {
            problem(server, number, "phonecraft.ai.off");
            return;
        }
        if (!takeTurn(MESSAGES, player.getUUID(), PhoneConfig.AI_CHAT_LIMIT.get())) {
            problem(server, number, "phonecraft.ai.limit");
            return;
        }
        List<Entry> entries = AiChats.get(server).chat(number);
        List<AiMessage> conversation = conversation(entries);
        String lastApp = entries.size() > 1 ? entries.get(entries.size() - 2).app() : "";
        String facts = GameFacts.about(server, text);
        List<String> apps = PhoneStorage.get(server).apps(number).stream()
                .filter(app -> !StoreService.isPartOfMod(app.hash())).map(AppInfo::name).toList();
        start(player, number, Activity.ANSWERING, CHATTERS, () -> ChatPartner.answer(conversation, facts, apps, lastApp, downloading(player)), reply -> {
            if (reply.wish() == null) {
                add(server, number, reply.text().isEmpty() ? new Entry(Kind.PROBLEM, "phonecraft.ai.failed", "") : new Entry(Kind.ANSWER, reply.text(), ""));
            } else {
                write(player, number, reply.wish().app(), StringUtil.truncateStringIfNecessary(reply.wish().request(), AppFiles.MAX_REQUEST, false));
            }
        });
    }

    /** The end of the conversation as the AI gets to see it. It starts and ends with the player. */
    private static List<AiMessage> conversation(List<Entry> chat) {
        List<AiMessage> messages = new ArrayList<>();
        for (Entry entry : chat.subList(Math.max(0, chat.size() - MEMORY), chat.size())) {
            switch (entry.kind()) {
                case MESSAGE -> messages.add(AiMessage.user(entry.text()));
                case WISH -> messages.add(AiMessage.user((entry.app().isEmpty() ? "Make this app: " : "Change the app " + entry.app() + ": ") + entry.text()));
                case ANSWER -> messages.add(AiMessage.assistant(entry.text()));
                case APP -> messages.add(AiMessage.assistant("The app \"" + entry.app() + "\" is on your phone now."));
                case PROBLEM -> { }
            }
        }
        while (messages.getFirst().role().equals("assistant")) {
            messages.removeFirst();
        }
        return messages;
    }

    // Writing apps

    /** Writes a new app if the name is empty, or changes the one with that name. */
    private static void write(ServerPlayer player, String number, String name, String wish) {
        MinecraftServer server = player.server;
        AppInfo old = PhoneStorage.get(server).app(number, name).orElse(null);
        String existing = old == null ? "" : AppFiles.read(server, old.hash()).orElse("");
        if (!AppAuthor.isSetUp()) {
            problem(server, number, "phonecraft.ai.off");
        } else if (old != null && StoreService.isPartOfMod(old.hash())) {
            problem(server, number, "phonecraft.notice.part_of_mod");
        } else if (existing.isEmpty() && !name.isEmpty()) {
            problem(server, number, "phonecraft.ai.app_gone");
        } else if (!takeTurn(WISHES, player.getUUID(), PhoneConfig.AI_DAILY_LIMIT.get())) {
            problem(server, number, "phonecraft.ai.limit");
        } else {
            start(player, number, Activity.WRITING, WRITERS, () -> AppAuthor.write(name, existing, wish, downloading(player)),
                    source -> install(server, number, name, source));
        }
    }

    private static String withName(String source, String name) {
        return AppManifest.parse(source, "").name().equals(name) ? source
                : "-- name: " + name + "\n" + source.replaceFirst("(?mi)^--\\s*name:.*\\R", "");
    }

    /** A changed app keeps its name to replace the old one, and a new app must not replace any. */
    private static void install(MinecraftServer server, String number, String changed, String source) {
        String name = changed.isEmpty() ? freeName(server, number, AppManifest.parse(source, "AI app").name()) : changed;
        String result = AppService.install(server, number, withName(source, name), name);
        if (result.equals("phonecraft.notice.app_installed") || result.equals("phonecraft.notice.app_updated")) {
            add(server, number, new Entry(Kind.APP, "", name));
        } else {
            problem(server, number, result);
        }
    }

    private static String freeName(MinecraftServer server, String number, String name) {
        PhoneStorage storage = PhoneStorage.get(server);
        String free = name;
        for (int i = 2; storage.app(number, free).isPresent(); i++) {
            String suffix = " " + i;
            free = StringUtil.truncateStringIfNecessary(name, AppManifest.MAX_NAME - suffix.length(), false).strip() + suffix;
        }
        return free;
    }

    // Waiting for the AI

    /** Does the work on another thread, and then hands its result to onDone on the main thread. */
    private static <T> void start(ServerPlayer player, String number, Activity activity, ExecutorService threads, Work<T> work, Consumer<T> onDone) {
        MinecraftServer server = player.server;
        ACTIVE.put(number, activity);
        threads.execute(() -> {
            T result = null;
            String error = "phonecraft.ai.failed";
            try {
                result = work.run();
            } catch (AiException e) {
                error = e.getMessage();
            } catch (IOException | RuntimeException e) {
                LOGGER.error("The AI app failed", e);
            }
            T finalResult = result;
            String finalError = error;
            server.execute(() -> {
                ACTIVE.remove(number);
                if (finalResult == null) {
                    problem(server, number, finalError);
                } else {
                    onDone.accept(finalResult);
                }
                tell(server, player.getUUID(), number, activity == Activity.WRITING);
            });
        });
    }

    private static Runnable downloading(ServerPlayer player) {
        return () -> player.server.execute(() -> {
            ServerPlayer asking = player.server.getPlayerList().getPlayer(player.getUUID());
            if (asking != null) {
                PhoneService.notice(asking, "phonecraft.ai.downloading");
            }
        });
    }

    /** Shows how it went. The player who asked may be gone, and another one may run the television by now. */
    private static void tell(MinecraftServer server, UUID asked, String number, boolean wroteApp) {
        ServerPlayer host = TvService.hostOf(number);
        ServerPlayer player = host != null ? host : server.getPlayerList().getPlayer(asked);
        if (player == null) {
            return;
        }
        send(player, number);
        if (wroteApp) {
            PhoneService.sendContents(player, number);
            Entry last = AiChats.get(server).chat(number).getLast();
            PhoneService.notice(player, last.kind() == Kind.APP ? "phonecraft.ai.app_ready" : last.text());
        }
    }

    /** What the AI was still doing is lost with the world. */
    public static void onServerStopped(ServerStoppedEvent event) {
        ACTIVE.clear();
        AppAuthor.stop();
    }
}
