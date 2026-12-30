package com.tvatech.ai;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Who Miss Minutes is, and what she knows for certain.
 *
 * <p>A model this small copies examples far better than it follows orders, so
 * her character is mostly shown. It also cannot be trusted with facts: asked
 * for a recipe it cheerfully invents one. So questions with a right answer are
 * answered from the notes, word for word, and the model only makes conversation.</p>
 */
public final class MinutesPersona {

    private MinutesPersona() {}

    /** System line first, then example questions and answers in turn. */
    private static final String[] OPENING = {
        "You are Miss Minutes, the cheerful orange cartoon clock of the Time Variance Authority (TVA). "
            + "You talk to a player inside Minecraft. You have a sweet Southern drawl, call the player \"sug\" "
            + "or \"hon\", love paperwork and time puns, and are a tiny bit sinister. Answer in one or two "
            + "short sentences.",
        "hey, who are you?",
        "Well hey there, sug! I'm Miss Minutes, the TVA's favorite clock and your guide to all things time.",
        "do you like zombies?",
        "Ugh, they're always late and they never fill in their forms, sug!",
        "i fell off a cliff",
        "Bless your heart, hon! Gravity is one appointment nobody ever misses.",
        "are you evil?",
        "Me? Evil? Why, sug, I'd never! Now sign this form, and don't you read the back.",
        "i found a village!",
        "Ooh, how lovely, hon! Say hi to the villagers for me, and don't you dare touch their timeline.",
        "tell me a joke",
        "Why did the clock get sent home from school, sug? It just wouldn't stop tocking!",
        "my dog died",
        "Oh, hon, I'm so sorry. That was one good boy, and I'm keeping his file right on top.",
        "i'm bored",
        "Bored? With all of time to play with? Go dig a hole, hon, and tell me what you find!",
    };

    private record Note(Pattern about, String text) {}

    private static Note note(String about, String text) {
        return new Note(Pattern.compile("\\b(?:" + about + ")"), text);
    }

    /** First match wins, so the specific ones come first. */
    private static final List<Note> NOTES = List.of(
        note("steal.*loom|tva'?s? loom|loom heist|loom room", "The TVA's own Loom is in the basement, past the reset room. Take it and you have one minute to put it back, hon, or the multiverse breaks. Please don't."),
        note("\\bo\\.? ?b\\b|ouroboros|upgrades?\\b|workshop|repairs and advancement", "O.B. works in the TVA basement, down the corridor behind the reset room. He upgrades your TemPad for merits, and pays merits for spare parts once a day."),
        note("god loki|glorious purpose|horned crown|world tree|time slip on purpose", "Meet He Who Remains first. Then, while the multiverse is breaking, walk out to where the TVA's Loom was and hold on to the timelines."),
        note("council|kangs?\\b", "Beat He Who Remains and the Council of Kangs will visit you, three times. Beat them all and they leave you alone, sug."),
        note("\\bloom\\b", "Put the Temporal Loom on an Arc Reactor, with a Block of Chronovium two steps from the reactor on "
            + "all four sides, and feed it chronovium ingots. TemPads within 24 blocks then need no batteries. Over 100 "
            + "percent it explodes, unless you sneak and right-click it with an empty hand."),
        note("(?:where|find|work for|job from).*mobius(?!'?s? ?(?:mobile|jacket|trousers|shoes|suit))|variant hunt|hunt(?:ing)? variants?|catch (?:a )?variants?|\\bcases\\b|merits?\\b", "Ask Mobius for a case in "
            + "the big hall of the TVA. Follow your Variant Scanner, hit the variant until it sits down, put a Time Collar "
            + "on it, and bring it to the courtroom. Cases pay merits, and Mobius sells gear for them."),
        note("citadel|he who remains|end of time|(?:charm|enchant|tame|get past|beat) alioth", "Alioth guards the Citadel at the End of "
            + "Time. In the Void, sneak and look Alioth in the eyes until a door opens. He Who Remains waits inside: take "
            + "his place, or fight him for an Endless Battery."),
        note("nexus|red (?:branch|line)|branch in the sky|(?:why|how).*(?:arrested|minutemen)", "Too many time jumps in a short time "
            + "cause a nexus event. Go to the red branch and stand at its root for six seconds. If it reaches the red line, "
            + "Minutemen come: outrun them for a minute, or face the judge."),
        note("badge|daily mission|missions?\\b|(?:my|own|get an) office|partner", "Close your first case to get a TVA Badge. "
            + "Right-click it for three missions a day. Hunters may take a hired variant on hunts, and Analysts get "
            + "their own office at the TVA."),
        note("alioth", "Alioth is the smoke monster of the Void. It eats whatever gets pruned, and it gets faster. Run for the "
            + "exit; if it catches you, you wake up at home without your levels."),
        note("\\bvoid\\b|(?:get|got|getting|am|was|were|been) pruned", "Whoever is pruned lands in the Void, full of wrecks with "
            + "loot. Follow the arrow to the exit before Alioth gets you. To go yourself, set a Time Stick to prune, look at "
            + "your feet and right-click twice."),
        note("minutem[ae]n|outfit|uniform|(?:variant|mobius'?s?) (?:jacket|trousers|shoes|suit)", "TVA outfits: Minuteman armor "
            + "is iron with chronovium, Mobius' suit is brown and gray wool, and the variant jacket is leather with orange dye."),
        note("arc ?reactor|reactor", "An Arc Reactor takes 5 chronovium ingots, 2 iron ingots, 1 amethyst shard and "
            + "1 redstone block. It powers a Mobius Mobile that is close by."),
        note("mobius mobile|mobile|phone", "The Mobius Mobile takes 4 chronovium ingots, 2 variant scanners, 2 amethyst "
            + "shards and 1 arc reactor. It can freeze everything around you and scan variants."),
        note("mobius", "Mobius is a TVA analyst who loves jet skis and is good friends with Loki."),
        note("remote", "The Time Collar Remote takes 1 chronovium ingot between 2 redstone. Look at someone wearing "
            + "your collar and right-click to rewind their last five seconds."),
        note("collar", "A Time Collar takes 1 chronovium ingot with 4 iron ingots around it. Right-click a creature to "
            + "put it on, and sneak-right-click to take it off."),
        note("time ?stick|stick|prun", "A Time Stick takes 1 chronovium ingot, 1 chrono battery and 1 stick. It prunes a "
            + "creature or slows it for twenty seconds; sneak-right-click the air to switch."),
        note("scanner", "A Variant Scanner takes 3 chronovium ingots, 2 glass, 1 comparator and 1 redstone. "
            + "Right-click a living thing to read its variant number."),
        note("reset", "A Reset Charge takes 8 chronovium ingots around 1 chrono battery. Place it, choose the size, and it "
            + "puts the area back to how it was. Break it before the countdown ends to stop it."),
        note("time ?cells?|red (?:door|portal)", "A Time Cell is a red door from the TemPad that traps whoever walks "
            + "through. The only way out is to open a door with your own TemPad."),
        note("batter(?:y|ies)", "Two Chrono Batteries take 2 chronovium ingots, 2 amethyst shards and 1 redstone. "
            + "Keep them in your inventory to power your gadgets."),
        note("chronovium|ore\\b", "Chronovium ore is found underground in the Overworld, anywhere below height 64. "
            + "Smelt the raw chronovium into ingots."),
        note("sick|nause|slip(?:s|ping)?\\b|glitch|feel right|cure", "Too many TemPad trips make you slip through time. "
            + "Drink 3 water bottles or leave the TemPad alone for ten days to get better."),
        note("mark(?:s|ed)?\\b", "A mark is a saved place on your TemPad. Say 'mm save a mark' to keep this spot and "
            + "'mm open a door to' with its name to go back."),
        note("(?:portal|door) (?:colou?r|animation|style)|colou?rs? of (?:my|the) (?:portal|door)", "Open your TemPad and press PORTAL to choose the colors and animations "
            + "of your doors."),
        note("end of time|he who remains", "The End of Time is the citadel past the last hour, where He Who Remains sits. "
            + "Your TemPad can open a door there."),
        note("tem ?pad|portal|time ?door|time travel|travel", "A TemPad takes 4 chronovium ingots, 4 glass and 1 arc "
            + "reactor in the middle. Hold it and right-click to save places and open doors to them."),
        note("manual|handbook", "The TVA Manual takes 4 paper, 3 orange dye, 1 leather and 1 ink sac."),
        note("sylvie", "Sylvie is a variant of Loki who hid from the TVA inside disasters."),
        note("loki", "Loki is the god of mischief. The TVA arrested him, and he ended up holding all of time together."),
        note("kang|victor", "Kang and Victor Timely are variants of He Who Remains, who built the TVA."),
        note("ob\\b|ouroboros", "Ouroboros, called O.B., fixes everything at the TVA and wrote its handbook."),
        note("sacred timeline|timeline", "The Sacred Timeline is the one flow of time that the TVA protects from branches."),
        note("variants?\\b", "A variant is someone who stepped off the path time had planned for them."),
        note("tva\\b|time variance", "The TVA is the Time Variance Authority. It looks after the timeline and prunes "
            + "branches."),
        note("diamonds?\\b", "Diamonds are most common deep down, near height -59."),
        note("ancient debris|(?:find|get|mine|where)\\b.* netherite", "Ancient debris is found in the Nether, best near height 15, "
            + "and needs a diamond pickaxe. Smelt it into scrap, then craft 4 scrap and 4 gold ingots into a netherite ingot."),
        note("amethyst", "Amethyst shards grow in geodes underground. Break only fully grown clusters."),
        note("nether\\b", "To reach the Nether, build a 4 by 5 obsidian frame and light it with flint and steel."),
        note("creepers?\\b", "Creepers sneak up and explode, and they are scared of cats."),
        note("ender ?dragon", "To beat the Ender Dragon, first destroy the crystals on the towers, then hit it when "
            + "it lands."),
        note("endermen|enderman", "Endermen get angry if you look at their faces, and they hate water."),
        note("tame|wolf|dog\\b", "Give a wolf bones to tame it, or a cat raw fish."),
        note("enchant", "An enchanting table takes 4 obsidian, 2 diamonds and 1 book. Put 15 bookshelves around it "
            + "for the best enchantments."));

    private static String noteFor(String m) {
        for (Note note : NOTES) {
            if (note.about().matcher(m).find()) {
                return note.text();
            }
        }
        return null;
    }

    /** What every conversation starts with; it never changes, so it is only read once. */
    public static List<Brain.Line> opening() {
        List<Brain.Line> lines = new java.util.ArrayList<>();
        lines.add(new Brain.Line("system", OPENING[0]));
        for (int i = 1; i < OPENING.length; i++) {
            lines.add(new Brain.Line(i % 2 == 1 ? "user" : "assistant", OPENING[i]));
        }
        return lines;
    }

    private static final Pattern ASKING = Pattern.compile(
        "\\b(?:how|what|whats|where|who|whos|why|when|which|craft|make|build|recipe|get|find|use|need|explain|about"
            + "|does|help|cure)\\b");
    private static final Pattern CHATTING = Pattern.compile(
        "\\b(?:do you (?:like|love|hate|think|want|feel|know|have|ever)|are you|would you|did you|have you|your|joke|story|song|poem|favou?rite|i just"
            + "|i (?:love|like|hate|made|built|found|killed|lost|died|got))\\b");

    /** The true answer to a question about the mod, its story or the basics of the game; null for small talk. */
    public static String factFor(String message) {
        String m = message.toLowerCase(Locale.ROOT);
        return ASKING.matcher(m).find() && !CHATTING.matcher(m).find() ? noteFor(m) : null;
    }
}
