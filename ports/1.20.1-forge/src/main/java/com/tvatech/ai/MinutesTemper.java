package com.tvatech.ai;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Tells whether something said to Miss Minutes was rude, or an apology. */
public final class MinutesTemper {

    private MinutesTemper() {}

    /** Words she takes personally. Their place in the list is saved, so only add at the end. */
    public static final List<String> INSULTS = List.of("stupid", "dumb", "idiot", "useless", "ugly", "annoying",
            "trash", "garbage", "moron", "loser", "worst", "lame", "boring", "creepy", "terrible", "suck",
            "shut up", "hate you", "go away", "broken", "bad", "bot", "fat", "old", "mean words");

    /** What a swear is filed as: she keeps count, not quotes. */
    private static final int MEAN_WORDS = INSULTS.size() - 1;

    private static final Pattern RUDE_ALWAYS = Pattern.compile("\\b(shut up|hate (?:you|u)\\b|(?:you|u) suck"
            + "|screw (?:you|u)|stfu|go to hell|(?:f+u+c+k+|f\\*+c?k?) ?(?:you|u|off)|bitch|asshole)");
    private static final Pattern INSULT = Pattern.compile("\\b(stupid|dumb|idiot|useless|ugly|annoying|trash"
            + "|garbage|moron|loser|worst|lame|boring|creepy|terrible|sucks?|broken|bad|fat|old)\\b");
    /** Only an insult when it is the whole point: "bad clock" is, "is a bad omen dangerous" is not. */
    private static final Pattern MILD = Pattern.compile("broken|bad|old|worst|boring|terrible");
    private static final Pattern AT_HER = Pattern.compile(
            "\\b(?:you|u|ur|your|youre|you're|miss minutes|minutes|clock)\\b");
    private static final Pattern NOT = Pattern.compile("\\b(?:not|never|aren't|arent|isn't|isnt|don't|dont|no)\\b");
    private static final Pattern MINE = Pattern.compile("\\b(?:i am|i'm|im|i feel|my|am i)\\b");
    private static final Pattern QUESTION = Pattern.compile("^(?:how|what|whats|where|who|why|when|which|can|could|do|does|is there)\\b");
    private static final Pattern SORRY = Pattern.compile(
            "\\b(?:sorry|apologi[sz]e|apologies|forgive me|my bad|didn'?t mean (?:it|that))\\b");

    /** Which insult this is, as an index into {@link #INSULTS}, or -1 for anything polite enough. */
    public static int insult(String message) {
        String m = message.toLowerCase(Locale.ROOT).replace('\u2019', '\'').strip();
        Matcher always = RUDE_ALWAYS.matcher(m);
        if (always.find() && !NOT.matcher(m.substring(0, always.start())).find()) {
            String said = always.group(1);
            return said.startsWith("shut") ? INSULTS.indexOf("shut up")
                    : said.startsWith("hate") ? INSULTS.indexOf("hate you")
                    : said.endsWith("suck") ? INSULTS.indexOf("suck") : MEAN_WORDS;
        }
        if (m.matches("(?:just )?go away\\W*")) {
            return INSULTS.indexOf("go away");
        }
        Matcher word = INSULT.matcher(m);
        if (!word.find() || NOT.matcher(m).find() || MINE.matcher(m).find()) {
            return -1;
        }
        int words = m.split("\\s+").length;
        boolean atHer = AT_HER.matcher(m).find();
        boolean mild = MILD.matcher(word.group(1)).matches();
        if (words > (mild ? 6 : 12) || QUESTION.matcher(m).find() && !m.startsWith("why are you")) {
            return -1;
        }
        // "you find me a bad place" talks to her, not about her.
        if (atHer ? !Pattern.compile("\\b(?:you|u|ur|your|youre|you're|minutes|clock)\\b(?:\\W+\\w+){0,4}?\\W+"
                + word.group(1) + "\\b|\\b" + word.group(1) + "\\W+(?:\\w+\\W+){0,2}?(?:clock|minutes|bot|ai)\\b")
                .matcher(m).find() : words > 2 || mild) {
            return -1;
        }
        String said = word.group(1).startsWith("suck") ? "suck" : word.group(1);
        return INSULTS.indexOf(said);
    }

    public static boolean isSorry(String message) {
        String m = message.toLowerCase(Locale.ROOT).replace('\u2019', '\'');
        return SORRY.matcher(m).find() && !Pattern.compile("\\b(?:not|never|no) (?:\\w+ )?sorry\\b").matcher(m).find();
    }
}
