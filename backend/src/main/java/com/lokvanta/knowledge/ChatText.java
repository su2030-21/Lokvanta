package com.lokvanta.knowledge;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Language detection and keyword matching. Pure functions so they are easy to test and need no database. */
public final class ChatText {
    private ChatText() {}

    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{M}\\p{N}]+");
    private static final Set<String> STOPWORDS = Set.of(
        "a", "an", "the", "is", "are", "to", "of", "in", "on", "for", "and", "or", "my", "me", "i", "how", "do", "can", "what",
        "where", "when", "please", "it", "this", "that", "with", "be", "will", "does", "did", "you", "your", "we");

    // Romanised Kannada (Kanglish) words people type, mapped to the English and Kannada keywords used in the knowledge base.
    private static final Map<String, String> TRANSLITERATION = Map.ofEntries(
        Map.entry("kasa", "garbage waste ಕಸ"),
        Map.entry("raste", "road ರಸ್ತೆ"),
        Map.entry("rasthe", "road ರಸ್ತೆ"),
        Map.entry("gundi", "pothole ಗುಂಡಿ"),
        Map.entry("dipa", "streetlight light ದೀಪ"),
        Map.entry("deepa", "streetlight light ದೀಪ"),
        Map.entry("neeru", "water ನೀರು"),
        Map.entry("khata", "khata ಖಾತಾ"),
        Map.entry("doooru", "complaint ದೂರು"),
        Map.entry("dooru", "complaint ದೂರು"),
        Map.entry("duru", "complaint ದೂರು"),
        Map.entry("sthiti", "status ಸ್ಥಿತಿ"),
        Map.entry("track", "track ಟ್ರ್ಯಾಕ್"),
        Map.entry("password", "password ಪಾಸ್‌ವರ್ಡ್"),
        Map.entry("complaint", "complaint ದೂರು"),
        Map.entry("status", "status ಸ್ಥಿತಿ")
    );

    /** "kn" when at least 30% of the letters are Kannada (so mixed Kannada-English text still counts), otherwise "en". */
    public static String detectLanguage(String text) {
        int letters = 0, kannada = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (!Character.isLetter(cp) && Character.getType(cp) != Character.NON_SPACING_MARK && Character.getType(cp) != Character.COMBINING_SPACING_MARK) continue;
            letters++;
            if (cp >= 0x0C80 && cp <= 0x0CFF) kannada++;
        }
        return letters > 0 && kannada * 10 >= letters * 3 ? "kn" : "en";
    }

    /** Lower-cased keywords without stop words, plus the English/Kannada equivalents of romanised Kannada words. */
    public static List<String> keywords(String text) {
        var out = new LinkedHashSet<String>();
        var m = WORD.matcher(text.toLowerCase(Locale.ROOT));
        while (m.find()) {
            String w = m.group();
            if (STOPWORDS.contains(w)) continue;
            if (w.length() >= 2) out.add(w);
            String extra = TRANSLITERATION.get(w);
            if (extra != null) {
                for (String e : extra.split(" ")) out.add(e);
            }
        }
        var list = new ArrayList<>(out);
        return list.size() > 20 ? list.subList(0, 20) : list;
    }

    /**
     * Share of the question's keywords found in the item text (0 to 1). A keyword matches a word when one starts with the
     * other, which handles Kannada suffixes (ಕಸ matches ಕಸವನ್ನು) and English plurals without a stemmer.
     */
    public static double score(List<String> keywords, String itemText) {
        if (keywords.isEmpty()) return 0;
        List<String> words = new ArrayList<>();
        var m = WORD.matcher(itemText.toLowerCase(Locale.ROOT));
        while (m.find()) words.add(m.group());
        int hit = 0;
        for (String k : keywords) {
            for (String w : words) {
                if ((k.length() >= 3 || k.codePointAt(0) >= 0x0C80 || w.equals(k)) && (w.startsWith(k) || (w.length() >= 3 && k.startsWith(w)))) {
                    hit++;
                    break;
                }
            }
        }
        return (double) hit / keywords.size();
    }

    private static final Pattern REFERENCE = Pattern.compile("LKV-[A-Z0-9-]{6,40}", Pattern.CASE_INSENSITIVE);

    /** A complaint reference ID mentioned in the message, upper-cased, or null. */
    public static String findReference(String text) {
        var m = REFERENCE.matcher(text);
        return m.find() ? m.group().toUpperCase(Locale.ROOT) : null;
    }

    private static final Pattern STATUS_INTENT = Pattern.compile("status|track|where is|update on|progress|ಸ್ಥಿತಿ|ಟ್ರ್ಯಾಕ್|ಏನಾಯ್ತು|sthiti", Pattern.CASE_INSENSITIVE);

    private static final Pattern MY_COMPLAINT = Pattern.compile("my (complaint|grievance|ticket)|ನನ್ನ ದೂರ|nanna (doo?ru|complaint)", Pattern.CASE_INSENSITIVE);

    /** A reference ID, or "status of my complaint" wording. "How do I track a complaint?" is a knowledge question, not this. */
    public static boolean asksForStatus(String text) {
        return findReference(text) != null || (STATUS_INTENT.matcher(text).find() && MY_COMPLAINT.matcher(text).find());
    }
}
