package com.tvatech.system;

import com.tvatech.ai.MinutesPersona;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "How do I craft ...?", answered from the recipes the server really has.
 *
 * <p>No language model small enough for a player's computer can be trusted with
 * a recipe, and none of them knows the player's other mods. The game does.</p>
 */
final class MinutesRecipes {

    private MinutesRecipes() {}

    private record Named(Item item, String key, String name) {}

    /** What is being asked for: the thing, and how sure we are that a recipe was meant. */
    private record Question(String subject, boolean crafting, boolean getting) {}

    private static final String MAKING = "(?:craft|make|build|create|smelt|smith|forge)";

    private static final Pattern RECIPE_FOR = Pattern.compile(
            "\\brecipes? (?:for|of|to " + MAKING + ") (.+)");
    private static final Pattern RECIPE_LAST = Pattern.compile("^(.+?) (?:crafting )?recipe$");
    private static final Pattern CRAFT = Pattern.compile("\\b(?:craft|crafting|smelt) (.+)");
    private static final Pattern HOW_MAKE = Pattern.compile(
            "\\b(?:how|what|which)\\b.*?\\b(?:make|build|create|smith|forge) (.+)");
    private static final Pattern HOW_GET = Pattern.compile("\\bhow\\b.*?\\b(?:get|obtain) (.+)");
    private static final Pattern NEED_FOR = Pattern.compile("\\bwhat (?:do|would) (?:i|you|u|we) need for (.+)");
    private static final Pattern MADE = Pattern.compile("\\b(?:how|what) (?:is|are) (.+?) (?:made|crafted)\\b");
    private static final Pattern TAKES = Pattern.compile("\\bwhat (?:does|do) (.+?) (?:take|cost)\\b");

    private static final Pattern LEAD = Pattern.compile("^(?:(?:what is|whats|give|tell|show|me|us|myself|the|a|an"
            + "|some|any|my|one|more|\\d+) )+");
    /** Where the name of the thing ends and the rest of the sentence begins. */
    private static final Pattern TAIL = Pattern.compile(" (?:in|with|without|out|from|for|on|at|and|to|using|please"
            + "|pls|plz|now|again|rn|too|then|thanks|sug|hon|miss|if|when|because|so)(?: .*)?$");
    private static final Set<String> VAGUE = Set.of("it", "that", "this", "one", "them", "these", "those", "something",
            "anything", "things", "stuff", "items", "everything", "more", "you", "me", "table", "recipe", "recipes");

    /** The recipe that was asked for; null when the message was about something else. */
    static String answer(ServerLevel level, String message) {
        Question asked = question(message);
        if (asked == null) {
            return null;
        }
        List<Named> items = items();
        Item item = pick(level, named(items, asked.subject()));
        boolean ingot = item == null;
        if (ingot) {
            item = pick(level, named(items, asked.subject() + " ingot"));
        }
        if (item == null) {
            Set<Item> craftable = RecipeLook.craftable(level);
            List<Named> kinds = kinds(items, craftable, asked.subject());
            if (kinds.size() > 1) {
                return "Which one, hon? I have " + list(kinds.stream().map(Named::name).distinct().limit(8).toList(),
                        "or") + " on file.";
            }
            item = kinds.isEmpty() ? misspelled(items, craftable, asked.subject()) : kinds.get(0).item();
        }

        String note = MinutesPersona.factFor(message);
        RecipeLook.Found recipe = item == null ? null : best(item, RecipeLook.of(level, item));
        if (recipe != null) {
            // "How do I get diamonds?" is about finding them, not about unpacking a block.
            boolean roundabout = asked.getting() && note != null && (ingot || effort(recipe) > 0);
            return roundabout ? null : describe(item, recipe);
        }
        if (!asked.crafting() || note != null && note.contains(" take")) {
            return null;
        }
        return "There's no crafting, furnace or smithing recipe for "
                + (item == null ? "\"" + asked.subject() + "\"" : name(item)) + " in my files, sug.";
    }

    private static Question question(String message) {
        String m = plain(message);
        boolean crafting = true;
        String subject = first(m, RECIPE_FOR, RECIPE_LAST, CRAFT);
        if (subject == null) {
            crafting = false;
            subject = first(m, HOW_MAKE, NEED_FOR, MADE, TAKES);
        }
        boolean getting = subject == null;
        if (getting) {
            subject = first(m, HOW_GET);
        }
        if (subject == null) {
            return null;
        }
        subject = TAIL.matcher(LEAD.matcher(subject).replaceFirst("")).replaceFirst("").strip();
        return subject.length() < 2 || subject.length() > 60 || VAGUE.contains(subject) ? null
                : new Question(subject, crafting, getting);
    }

    private static String first(String m, Pattern... patterns) {
        for (Pattern pattern : patterns) {
            Matcher matcher = pattern.matcher(m);
            if (matcher.find()) {
                return matcher.group(1);
            }
        }
        return null;
    }

    private static String plain(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("['\u2019`]", "").replaceAll("[^\\p{L}\\p{N}]+", " ").strip();
    }

    // ------------------------------------------------------------------
    // Which item
    // ------------------------------------------------------------------

    /** Every item under its id and, where different, under the name players see. */
    private static List<Named> items() {
        List<Named> out = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            String id = plain(BuiltInRegistries.ITEM.getKey(item).getPath());
            String name = name(item);
            String shown = plain(name);
            out.add(new Named(item, id, name));
            if (!shown.equals(id) && !shown.isEmpty()) {
                out.add(new Named(item, shown, name));
            }
        }
        return out;
    }

    private static List<Item> named(List<Named> items, String subject) {
        String wanted = subject.replace(" ", "");
        List<Item> out = new ArrayList<>();
        for (Named named : items) {
            String key = named.key().replace(" ", "");
            if (wanted.equals(key) || wanted.equals(key + "s") || wanted.equals(key + "es")
                    || key.endsWith("y") && wanted.equals(key.substring(0, key.length() - 1) + "ies")) {
                out.add(named.item());
            }
        }
        return out;
    }

    /** Mods share names: the one that can be made wins, then the game's own, then ours. */
    private static Item pick(ServerLevel level, List<Item> items) {
        return items.stream().distinct().min(Comparator
                .comparing((Item item) -> RecipeLook.of(level, item).isEmpty())
                .thenComparingInt(MinutesRecipes::stranger)).orElse(null);
    }

    private static int stranger(Item item) {
        String mod = BuiltInRegistries.ITEM.getKey(item).getNamespace();
        return mod.equals("minecraft") ? 0 : mod.equals(com.tvatech.TVATech.MODID) ? 1 : 2;
    }

    /** "A bed" or "a sword" names a whole family: the plainest one, or all of them to choose from. */
    private static List<Named> kinds(List<Named> items, Set<Item> craftable, String subject) {
        List<Named> out = new ArrayList<>();
        for (Named named : items) {
            if ((named.key() + " ").endsWith(" " + subject + " ") && craftable.contains(named.item())
                    && out.stream().noneMatch(n -> n.item() == named.item())) {
                out.add(named);
            }
        }
        int nearest = out.stream().mapToInt(n -> stranger(n.item())).min().orElse(0);
        out.removeIf(n -> stranger(n.item()) > nearest);
        for (Named named : out) {
            if (named.key().equals("oak " + subject) || named.key().equals("white " + subject)) {
                return List.of(named);
            }
        }
        return out;
    }

    private static Item misspelled(List<Named> items, Set<Item> craftable, String subject) {
        int allowed = subject.length() >= 9 ? 2 : subject.length() >= 5 ? 1 : 0;
        Named best = null;
        int bestSlips = allowed + 1;
        for (Named named : items) {
            if (Math.abs(named.key().length() - subject.length()) > allowed || !craftable.contains(named.item())) {
                continue;
            }
            int slips = slips(named.key(), subject);
            if (slips < bestSlips || slips == bestSlips && best != null
                    && stranger(named.item()) < stranger(best.item())) {
                best = named;
                bestSlips = slips;
            }
        }
        return best == null ? null : best.item();
    }

    /** Typing mistakes between two words; two swapped letters count as one. */
    private static int slips(String a, String b) {
        int[][] d = new int[a.length() + 1][b.length() + 1];
        for (int i = 0; i <= a.length(); i++) {
            for (int j = 0; j <= b.length(); j++) {
                if (i == 0 || j == 0) {
                    d[i][j] = i + j;
                    continue;
                }
                boolean same = a.charAt(i - 1) == b.charAt(j - 1);
                d[i][j] = Math.min(d[i - 1][j - 1] + (same ? 0 : 1), 1 + Math.min(d[i - 1][j], d[i][j - 1]));
                if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) {
                    d[i][j] = Math.min(d[i][j], d[i - 2][j - 2] + 1);
                }
            }
        }
        return d[a.length()][b.length()];
    }

    // ------------------------------------------------------------------
    // Which recipe
    // ------------------------------------------------------------------

    private static RecipeLook.Found best(Item item, List<RecipeLook.Found> recipes) {
        var id = BuiltInRegistries.ITEM.getKey(item);
        return recipes.stream().min(Comparator.comparingInt(MinutesRecipes::effort)
                .thenComparing(r -> !r.name().equals(id.getPath()))
                .thenComparing(r -> !r.mod().equals(id.getNamespace()))
                .thenComparing(r -> !r.slots().get(0).isEmpty()
                        && !BuiltInRegistries.ITEM.getKey(r.slots().get(0).get(0).getItem()).getPath().startsWith("raw_"))
                .thenComparing(RecipeLook.Found::name)).orElse(null);
    }

    /** 0 is how the thing is meant to be made; the rest are ways to change its shape. */
    private static int effort(RecipeLook.Found recipe) {
        long used = recipe.slots().stream().filter(s -> !s.isEmpty()).count();
        boolean oneKind = recipe.slots().stream().filter(s -> !s.isEmpty())
                .map(s -> s.get(0).getItem()).distinct().count() == 1;
        boolean nugget = BuiltInRegistries.ITEM.getKey(recipe.result().getItem()).getPath().endsWith("nugget");
        return switch (recipe.place()) {
            case FURNACE -> 1;
            case STONECUTTER -> 2;
            case TABLE -> oneKind && used == 9 ? 3 : used == 1 && recipe.result().getCount() == 9 && !nugget ? 4 : 0;
            case SMITHING -> 0;
        };
    }

    // ------------------------------------------------------------------
    // Saying it
    // ------------------------------------------------------------------

    private static String describe(Item item, RecipeLook.Found recipe) {
        Map<String, Integer> needed = new LinkedHashMap<>();
        for (List<ItemStack> slot : recipe.slots()) {
            if (!slot.isEmpty()) {
                needed.merge(name(slot), 1, Integer::sum);
            }
        }
        Map<String, Character> letters = new LinkedHashMap<>();
        for (String name : needed.keySet()) {
            letters.put(name, letter(name, letters));
        }
        boolean shaped = recipe.width() > 0 && recipe.slots().size() > 1;
        List<String> parts = new ArrayList<>();
        needed.forEach((name, count) -> parts.add(count + "x " + name + (shaped ? " [" + letters.get(name) + "]" : "")));

        int makes = recipe.result().getCount();
        StringBuilder out = new StringBuilder(makes > 1 ? makes + "x " : "").append(name(item)).append(", sug: ")
                .append(list(parts, "and")).append(switch (recipe.place()) {
                    case TABLE -> " on a crafting table.";
                    case FURNACE -> " in a furnace.";
                    case SMITHING -> " on a smithing table.";
                    case STONECUTTER -> " in a stonecutter.";
                });
        if (shaped) {
            out.append(" Rows from the top:");
            for (int i = 0; i < recipe.slots().size(); i++) {
                if (i % recipe.width() == 0) {
                    out.append(i == 0 ? " " : " / ");
                }
                List<ItemStack> slot = recipe.slots().get(i);
                out.append(slot.isEmpty() ? '-' : letters.get(name(slot)));
            }
        }
        return out.toString();
    }

    private static char letter(String name, Map<String, Character> taken) {
        String choices = name.startsWith("any ") ? name.substring(4) : name;
        for (char c : (choices.toUpperCase(Locale.ROOT) + "123456789").toCharArray()) {
            if (Character.isLetterOrDigit(c) && !taken.containsValue(c)) {
                return c;
            }
        }
        return '?';
    }

    private static String list(List<String> parts, String last) {
        return parts.size() < 2 ? String.join("", parts)
                : String.join(", ", parts.subList(0, parts.size() - 1)) + " " + last + " " + parts.get(parts.size() - 1);
    }

    /** Oak, birch and spruce planks together are simply "any Planks". */
    private static String name(List<ItemStack> choices) {
        Set<String> names = new TreeSet<>();
        for (ItemStack stack : choices) {
            names.add(name(stack.getItem()));
        }
        String first = name(choices.get(0).getItem());
        if (names.size() == 1) {
            return first;
        }
        String[] words = first.split(" ");
        for (int from = 1; from < words.length; from++) {
            String ending = String.join(" ", List.of(words).subList(from, words.length));
            if (names.stream().allMatch(n -> n.equals(ending) || n.endsWith(" " + ending))) {
                return "any " + ending;
            }
        }
        return first + " (or similar)";
    }

    private static String name(Item item) {
        var id = BuiltInRegistries.ITEM.getKey(item);
        String shown = new ItemStack(item).getHoverName().getString();
        // Servers do not always know the names of modded items, and every template is just "Smithing Template".
        if (!shown.equals(item.getDescriptionId()) && !id.getPath().endsWith("_smithing_template")) {
            return shown;
        }
        StringBuilder out = new StringBuilder();
        for (String word : id.getPath().split("[_/]+")) {
            if (!word.isEmpty()) {
                out.append(out.isEmpty() ? "" : " ").append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            }
        }
        return out.toString();
    }
}
