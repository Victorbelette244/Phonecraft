package com.phonecraft.ai;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;

/**
 * Looks up what a question is about, because small models know little of Minecraft and make things up. Recipes come from
 * the server, so those of other mods are right as well. Everything else is in facts.txt.
 */
public final class GameFacts {
    private static final int MAX_FACTS = 3;
    private static final int MAX_RECIPES = 2;
    private static final Pattern ABOUT_CRAFTING = Pattern.compile(
            " (craft|crafting|crafted|make|making|build|recipe|get|need|obtain|how|fabriquer|faire|recette|comment|obtenir) ");

    private record Fact(List<String> keywords, String text) {}

    private static List<Fact> facts;

    private GameFacts() {}

    /** Facts for a question, one on each line, or an empty text. Must be called on the server's main thread. */
    public static String about(MinecraftServer server, String question) {
        String words = words(question);
        Map<String, String> recipes = recipes(server, words);
        List<String> found = new ArrayList<>(recipes.values());
        // A small model mixes things up when it gets facts about brewing with a recipe for a brewing stand.
        found.addAll(notes(words, recipes.keySet()));
        return String.join("\n", found);
    }

    /** Lower case words without accents, with one space around each. */
    static String words(String text) {
        String plain = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
        return " " + plain.replaceAll("[^\\p{L}\\p{N}]+", " ").strip() + " ";
    }

    /** What facts.txt says about words in the question. The longest keywords count most: an iron golem is not about iron. */
    private static List<String> notes(String words, Collection<String> known) {
        Map<String, Fact> matches = new LinkedHashMap<>();
        for (Fact fact : facts()) {
            fact.keywords.stream().filter(keyword -> words.contains(" " + keyword + " "))
                    .max(Comparator.comparingInt(String::length)).ifPresent(keyword -> matches.put(keyword, fact));
        }
        List<String> names = new ArrayList<>(matches.keySet());
        names.addAll(known);
        return longestOnly(names).stream().filter(name -> matches.containsKey(name) && !known.contains(name))
                .limit(MAX_FACTS).map(keyword -> matches.get(keyword).text).toList();
    }

    /** The longest first, without those that are part of a longer one. */
    private static List<String> longestOnly(Collection<String> names) {
        List<String> longest = new ArrayList<>();
        names.stream().sorted(Comparator.comparingInt(String::length).reversed()).forEach(name -> {
            if (longest.stream().noneMatch(other -> (" " + other + " ").contains(" " + name + " "))) {
                longest.add(name);
            }
        });
        return longest;
    }

    /** By the name of what they make, as it is in the question. */
    private static Map<String, String> recipes(MinecraftServer server, String words) {
        if (!ABOUT_CRAFTING.matcher(words).find()) {
            return Map.of();
        }
        Map<String, Item> named = new LinkedHashMap<>();
        for (Item item : BuiltInRegistries.ITEM) {
            String name = words(item.getDescription().getString()).strip();
            if (item != Items.AIR && !name.isEmpty()) {
                for (String form : List.of(name, name + "s", name + "es")) {
                    if (words.contains(" " + form + " ")) {
                        named.putIfAbsent(form, item);
                    }
                }
            }
        }
        Map<String, String> recipes = new LinkedHashMap<>();
        for (String name : longestOnly(named.keySet())) {
            if (recipes.size() < MAX_RECIPES) {
                recipe(server, named.get(name)).ifPresent(recipe -> recipes.put(name, recipe));
            }
        }
        return recipes;
    }

    private static Optional<String> recipe(MinecraftServer server, Item item) {
        String path = BuiltInRegistries.ITEM.getKey(item).getPath();
        return server.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING).stream()
                // The main recipe has the item's own name.
                .filter(holder -> holder.id().getPath().endsWith(path) && !holder.value().isSpecial())
                .filter(holder -> isUseful(holder.value(), holder.value().getResultItem(server.registryAccess()), item))
                .min(Comparator.comparing(holder -> holder.id().toString()))
                .map(holder -> describe(holder.value(), holder.value().getResultItem(server.registryAccess())));
    }

    /** Nobody who asks for diamonds wants to hear that a block of them makes 9. */
    private static boolean isUseful(CraftingRecipe recipe, ItemStack result, Item wanted) {
        return result.is(wanted) && !(recipe.getIngredients().size() == 1 && result.getCount() == 9);
    }

    private static String describe(CraftingRecipe recipe, ItemStack result) {
        Map<String, Integer> parts = new LinkedHashMap<>();
        for (Ingredient ingredient : recipe.getIngredients()) {
            ItemStack[] choices = ingredient.getItems();
            if (choices.length > 0) {
                parts.merge(choices[0].getHoverName().getString() + (choices.length > 1 ? " (or similar)" : ""), 1, Integer::sum);
            }
        }
        List<String> amounts = parts.entrySet().stream().map(part -> part.getValue() + " " + part.getKey()).toList();
        return result.getHoverName().getString() + ", crafted from: " + String.join(", ", amounts) + ". Makes " + result.getCount() + ".";
    }

    private static synchronized List<Fact> facts() {
        if (facts == null) {
            try (InputStream in = GameFacts.class.getResourceAsStream("/assets/phonecraft/lua/facts.txt")) {
                facts = new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().map(line -> line.split(" \\| ", 2))
                        .map(parts -> new Fact(List.of(parts[0].split(", ")), parts[1])).toList();
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }
        return facts;
    }
}
