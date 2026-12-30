package chatautocorrect;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Decides which words to fix. No Minecraft code in here, so it can be tested on its own.
 * The rule throughout: when in doubt, leave the word alone.
 */
public final class Corrector {
    /** A fix. {@code start} is the position of {@code to} in the text after all fixes are applied. */
    public record Fix(int start, String from, String to) {}

    public record Result(String text, int cursor, List<Fix> fixes) {}

    private record Token(int start, int end, String word) {}

    private static final String[] KEY_ROWS = {"qwertyuiop", "asdfghjkl", "zxcvbnm"};
    private static final double[] ROW_OFFSET = {0, 0.25, 0.75};

    /** Added from High up. Spellings that are also other words (ill, were, well, its) are not here. */
    private static final Map<String, String> CONTRACTIONS = new HashMap<>();
    static {
        for (String full : ("don't can't won't I'm I've doesn't didn't isn't aren't wasn't weren't haven't hasn't hadn't "
                + "wouldn't couldn't shouldn't you're you've you'll they're they've they'll that's what's there's").split(" ")) {
            CONTRACTIONS.put(full.replace("'", "").toLowerCase(Locale.ROOT), full);
        }
    }

    /** Private message commands, up to where the message itself starts: command, then who it is for. A reply (/r) names nobody. */
    private static final Pattern PRIVATE_MESSAGE = Pattern.compile("^\\s*/(?:(?:message|msg|w)\\s+\\S+|r)\\s+");

    private Level level = Level.MEDIUM;
    /** The most a guessed slip may cost in the message being checked. */
    private double reach;
    /** Words in the message being checked that are clearly mistyped English. */
    private int fixable;
    /** Guesses already worked out, so each space press doesn't redo them. */
    private final Map<String, String> guesses = new HashMap<>();
    /** How often each word turns up in film subtitles. Used from High up. */
    private final Map<String, Integer> frequency = new HashMap<>();

    /** Real words (US and British) and Minecraft terms. Never changed. */
    private final Set<String> known = new HashSet<>();
    /** Everyday words: the only things a guess may turn into. */
    private final Set<String> common = new HashSet<>();
    /** English words that are also words in other languages, so they prove nothing. */
    private final Set<String> ambiguous = new HashSet<>();
    private final Set<String> slang = new HashSet<>();
    private final Set<String> foreign = new HashSet<>();
    private final Map<String, String> typos = new HashMap<>();
    private final Set<String> allowed = new HashSet<>();

    public Corrector() {
        known.addAll(load("words.txt"));
        slang.addAll(load("slang.txt"));
        foreign.addAll(load("foreign.txt"));
        ambiguous.addAll(load("ambiguous.txt"));
        for (String line : load("frequency.txt")) {
            String[] parts = line.trim().split(" ");
            if (parts.length == 2) frequency.put(parts[0], Integer.parseInt(parts[1]));
        }
        for (String word : load("common.txt")) {
            common.add(word);
            for (String form : inflections(word)) {
                if (known.contains(form)) common.add(form);
            }
        }
        known.addAll(common);
        for (String line : load("typos.txt")) {
            // "right: wrong wrong wrong"
            String[] sides = line.split(":", 2);
            for (String wrong : sides[1].trim().split("\\s+")) typos.put(wrong, sides[0].trim());
        }
    }

    public void setLevel(Level level) {
        this.level = level;
        guesses.clear();
    }

    public void allow(String word) {
        allowed.add(word.toLowerCase(Locale.ROOT));
    }

    /**
     * Checks every word that ends before {@code cursor}; a word the cursor still touches is unfinished
     * unless {@code sending}. The rest of the text only counts as evidence for which language it is.
     */
    public Result correct(String text, int cursor, boolean sending, Collection<String> playerNames) {
        return correct(text, cursor, sending, playerNames, false);
    }

    /** {@code keepCase} stops capitals being added, for when the player has just undone one. */
    public Result correct(String text, int cursor, boolean sending, Collection<String> playerNames, boolean keepCase) {
        Result unchanged = new Result(text, cursor, List.of());
        if (level == Level.OFF) return unchanged;
        if (text.stripLeading().startsWith("/")) {
            // Commands are left alone, apart from what you say in a private message.
            Matcher command = PRIVATE_MESSAGE.matcher(text);
            if (!command.find() || cursor <= command.end()) return unchanged;
            int skip = command.end();
            Result said = correct(text.substring(skip), cursor - skip, sending, playerNames, keepCase);
            // A message that itself starts with "/" comes back unchanged from the line above.
            if (said.fixes().isEmpty()) return unchanged;
            return new Result(text.substring(0, skip) + said.text(), said.cursor() + skip,
                said.fixes().stream().map(f -> new Fix(f.start() + skip, f.from(), f.to())).toList());
        }

        List<Token> tokens = tokenize(text);
        if (tokens == null) return unchanged;

        Set<String> names = new HashSet<>();
        for (String name : playerNames) addNameParts(name, names);

        int english = 0;
        int unknown = 0;
        // Costly slips are only guessed at when the rest of the message shows it is English.
        long everyday = tokens.stream().map(t -> t.word.toLowerCase(Locale.ROOT))
            .filter(w -> common.contains(w) && !ambiguous.contains(w)).count();
        reach = everyday < 2 ? 1.5 : level.atLeast(Level.VERY_STRICT) ? 3 : 2.5;
        fixable = 0;
        for (Token token : tokens) {
            String w = token.word.toLowerCase(Locale.ROOT);
            if (foreign.contains(w)) return unchanged;
            // Checked first, so that allowing an everyday word doesn't stop it counting as English.
            if (common.contains(w)) {
                if (!ambiguous.contains(w)) english++;
                continue;
            }
            if (typos.containsKey(w) || level.atLeast(Level.HIGH) && w.length() > 1 && !allowed.contains(w)
                && !slang.contains(w) && !isName(w, names) && likeliest(w) != null) fixable++;
            if (w.length() == 1 || allowed.contains(w) || slang.contains(w) || typos.containsKey(w) || CONTRACTIONS.containsKey(w)) continue;
            // From High up, a word that can be fixed doesn't count against the message being English.
            if (!known.contains(w) && !isName(w, names) && !(level.atLeast(Level.HIGH) && likeliest(w) != null)) {
                unknown++;
            }
        }

        StringBuilder out = new StringBuilder(text);
        List<Fix> fixes = new ArrayList<>();
        int shift = 0;
        for (int i = 0; i < tokens.size(); i++) {
            Token token = tokens.get(i);
            if (!sending && token.end >= cursor) continue;
            String fixed = fix(token, i == 0, english, unknown, names);
            if (level == Level.VERY_STRICT && !keepCase && english >= 2 && unknown == 0) {
                boolean startsMessage = i == 0 && text.substring(0, token.start).chars().allMatch(c -> " \"'(".indexOf(c) >= 0);
                String capitalized = capitalize(token.word, fixed, startsMessage, names);
                if (capitalized != null) fixed = capitalized;
            }
            if (fixed == null) continue;
            int start = token.start + shift;
            out.replace(start, start + token.word.length(), fixed);
            fixes.add(new Fix(start, token.word, fixed));
            int delta = fixed.length() - token.word.length();
            shift += delta;
        }
        if (fixes.isEmpty()) return unchanged;
        return new Result(out.toString(), Math.min(cursor + shift, out.length()), fixes);
    }

    public record Undone(String text, int cursor, Fix fix) {}

    /** Puts the newest fix that is still there back, taking it off {@code fixes}. Null if there is none. */
    public static Undone undo(String text, int cursor, List<Fix> fixes) {
        while (!fixes.isEmpty()) {
            Fix fix = fixes.removeLast();
            int start = fix.start();
            if (!isAt(text, fix.to(), start)) continue; // edited since, so there is nothing to put back

            int end = start + fix.to().length();
            int delta = fix.from().length() - fix.to().length();
            shiftAfter(fixes, start, delta);
            String restored = text.substring(0, start) + fix.from() + text.substring(end);
            int moved = cursor >= end ? cursor + delta : Math.min(cursor, start + fix.from().length());
            return new Undone(restored, moved, fix);
        }
        return null;
    }

    /** Moves the fixes that come after {@code position}, once the text there has grown or shrunk. */
    public static void shiftAfter(List<Fix> fixes, int position, int delta) {
        fixes.replaceAll(f -> f.start() > position ? new Fix(f.start() + delta, f.from(), f.to()) : f);
    }

    /**
     * Keeps the fixes pointing at their words when the line is edited from {@code before} to {@code after},
     * leaving the cursor at {@code cursor}. A fix whose own letters were edited is dropped.
     */
    public static void follow(List<Fix> fixes, String before, String after, int cursor) {
        int shortest = Math.min(before.length(), after.length());
        // An edit ends at the cursor, which tells apart a word typed just before the same word.
        int tail = 0;
        while (tail < Math.min(shortest, after.length() - cursor)
            && before.charAt(before.length() - 1 - tail) == after.charAt(after.length() - 1 - tail)) tail++;
        int head = 0;
        while (head < shortest - tail && before.charAt(head) == after.charAt(head)) head++;

        int changedFrom = head;
        int changedTo = before.length() - tail;
        int delta = after.length() - before.length();
        fixes.removeIf(f -> f.start() < changedTo && f.start() + f.to().length() > changedFrom);
        fixes.replaceAll(f -> f.start() >= changedTo ? new Fix(f.start() + delta, f.from(), f.to()) : f);
    }

    /** True if {@code word} stands on its own at {@code start}. */
    public static boolean isAt(String text, String word, int start) {
        int end = start + word.length();
        return start >= 0 && text.startsWith(word, start) && (start == 0 || !Character.isLetter(text.charAt(start - 1)))
            && (end == text.length() || !Character.isLetter(text.charAt(end)));
    }

    /** "i" becomes "I", and the message starts with a capital. Null if there is nothing to add. */
    private String capitalize(String word, String fixed, boolean startsMessage, Set<String> names) {
        String now = fixed != null ? fixed : word;
        if (!now.equals(now.toLowerCase(Locale.ROOT))) return null;
        if (now.equals("i")) return allowed.contains(now) ? null : "I";
        if (!startsMessage) return null;
        // Only real words: not slang, names or anything unrecognised.
        if (fixed == null && (!known.contains(now) || allowed.contains(now) || slang.contains(now) || isName(now, names))) return null;
        return Character.toUpperCase(now.charAt(0)) + now.substring(1);
    }

    private String fix(Token token, boolean first, int english, int unknown, Set<String> names) {
        String word = token.word;
        String w = word.toLowerCase(Locale.ROOT);
        boolean capital = Character.isUpperCase(word.charAt(0));
        // Capitals inside a sentence are names; capitals inside a word are names or shouting.
        if (capital && !first) return null;
        if (!word.substring(1).equals(w.substring(1))) return null;
        if (allowed.contains(w)) return null;

        String contraction = level.atLeast(Level.HIGH) ? CONTRACTIONS.get(w) : null;
        if (contraction != null) {
            if (english + fixable < 1 || unknown > english || names.contains(w)) return null;
            return capital ? Character.toUpperCase(contraction.charAt(0)) + contraction.substring(1) : contraction;
        }
        if (slang.contains(w)) return null;

        String target = typos.get(w);
        if (target != null) {
            if (unknown > english || names.stream().anyMatch(n -> n.startsWith(w) || w.length() >= 4 && n.contains(w))) return null;
        } else if (level.atLeast(Level.HIGH)) {
            if (w.length() < 3 || common.contains(w) || hasTripleLetter(w) || isName(w, names)) return null;
            if (unknown > english) return null;
            target = likeliest(w);
            // Weighing more words can turn Medium's one answer into a tie, so fall back to it.
            if (target == null) target = cautious(w, english, unknown);
            if (target == null) return null;
        } else {
            if (!level.atLeast(Level.MEDIUM) || hasTripleLetter(w) || isName(w, names)) return null;
            target = cautious(w, english, unknown);
            if (target == null) return null;
        }
        return capital ? Character.toUpperCase(target.charAt(0)) + target.substring(1) : target;
    }

    /** Medium's guess. It needs a message that is clearly English without counting this word. */
    private String cautious(String w, int english, int unknown) {
        if (w.length() < 4 || known.contains(w) || english < 2 || english < 2 * (unknown - 1)) return null;
        return guess(w);
    }

    /**
     * The word most likely meant, weighing how common it is against how likely the slip is, or null if
     * {@code w} is probably what was meant or two words are too close to call.
     */
    private String likeliest(String w) {
        // Longer than any word worth guessing, and the work grows fast enough to run out of memory.
        if (w.length() < 3 || w.length() > 20 || common.contains(w)) return null;
        String key = reach + " " + w;
        if (!guesses.containsKey(key)) {
            if (guesses.size() > 2000) guesses.clear();
            guesses.put(key, search(w));
        }
        return guesses.get(key);
    }

    private String search(String w) {
        boolean strict = level.atLeast(Level.VERY_STRICT);
        boolean casual = w.endsWith("in") && known.contains(w + "g")
            || w.charAt(w.length() - 1) == w.charAt(w.length() - 2) && known.contains(w.substring(0, w.length() - 1));
        if (casual && !strict) return null;
        // A rare word, like "helo" or "nede", is still a typo if a far commoner one is one small slip away.
        boolean real = known.contains(w);
        if (real && frequency.getOrDefault(w, 0) >= 1000) return null;
        Map<String, Double> costs = new HashMap<>();
        slips(w, 0, costs);
        if (!real && strict && reach > 2.5 && w.length() >= 6 && costs.keySet().stream().noneMatch(c -> weight(c) > 0)) {
            for (var once : List.copyOf(costs.entrySet())) {
                if (once.getValue() <= 1.5) slips(once.getKey(), once.getValue() + 1, costs);
            }
        }
        double limit = w.length() == 3 || real ? 1 : reach;
        String best = null;
        double top = -1e9, second = -1e9;
        for (var candidate : costs.entrySet()) {
            String c = candidate.getKey();
            int count = weight(c);
            // Two slips cost more than one, so they get that much extra room.
            double room = limit > 2.5 && costs.size() > 1000 ? limit + 1 : limit;
            if (count == 0 || c.equals(w) || candidate.getValue() > room) continue;
            if (real && count < 300L * Math.max(frequency.getOrDefault(w, 0), 20)) continue;
            double score = Math.log(count) - 1.5 * candidate.getValue();
            if (score > top) {
                second = top;
                top = score;
                best = c;
            } else if (score > second) {
                second = score;
            }
        }
        return top - second >= (strict ? 0.3 : 1.5) ? best : null;
    }

    /** How much a word counts as a guess; 0 rules it out. */
    private int weight(String word) {
        if (word.length() < 2 || !known.contains(word) && !common.contains(word)) return 0;
        int count = frequency.getOrDefault(word, 0);
        // Game words are common in chat and rare in films.
        if (common.contains(word)) return Math.max(count, 3000);
        return count >= 2000 ? count : 0;
    }

    /** Every string one slip from {@code w}, with what that slip costs. */
    private static void slips(String w, double base, Map<String, Double> out) {
        int n = w.length();
        for (int i = 0; i <= n; i++) {
            double first = base + (i == 0 ? 3 : 0);
            if (i + 1 < n) slip(out, w.substring(0, i) + w.charAt(i + 1) + w.charAt(i) + w.substring(i + 2), first + 1);
            if (i < n) {
                boolean doubled = i > 0 && w.charAt(i) == w.charAt(i - 1);
                slip(out, w.substring(0, i) + w.substring(i + 1), first + (doubled ? 0.5 : 2.5));
            }
            for (char c = 'a'; c <= 'z'; c++) {
                boolean doubling = i > 0 && w.charAt(i - 1) == c || i < n && w.charAt(i) == c;
                boolean vowel = "aeiou".indexOf(c) >= 0;
                slip(out, w.substring(0, i) + c + w.substring(i), first + (doubling ? 0.5 : vowel ? 1.5 : 2));
                if (i < n && easilyConfused(w.charAt(i), c)) {
                    boolean vowels = vowel && "aeiou".indexOf(w.charAt(i)) >= 0;
                    slip(out, w.substring(0, i) + c + w.substring(i + 1), first + (vowels ? 2 : 2.5));
                }
            }
        }
    }

    private static void slip(Map<String, Double> out, String word, double cost) {
        out.merge(word, cost, Math::min);
    }

    /** The one everyday word a single plausible slip away, or null if there is none or more than one. */
    private String guess(String w) {
        // "nothin" and "goin" are how people talk, not typos.
        if (w.endsWith("in") && known.contains(w + "g")) return null;
        int n = w.length();
        // "pleasee" is stretched on purpose, or too close to call.
        if (w.charAt(n - 1) == w.charAt(n - 2) && known.contains(w.substring(0, n - 1))) return null;
        Set<String> found = new HashSet<>();
        // The first letter is almost never the typo, and keeping it avoids most wild guesses.
        for (int i = 1; i < n; i++) {
            // Two letters swapped.
            if (i + 1 < n) {
                add(found, w.substring(0, i) + w.charAt(i + 1) + w.charAt(i) + w.substring(i + 2));
            }
            // One letter too many. Not at the end: "problema" is Spanish.
            if (i + 1 < n) add(found, w.substring(0, i) + w.substring(i + 1));
            for (char c = 'a'; c <= 'z'; c++) {
                // Wrong letter, but only one a finger or an ear would really mix up. A vowel at the end
                // is left alone, because that is how Spanish and Italian words differ from English ones.
                boolean endsInVowel = i + 1 == n && "aeiou".indexOf(w.charAt(i)) >= 0;
                if (!endsInVowel && easilyConfused(w.charAt(i), c)) add(found, w.substring(0, i) + c + w.substring(i + 1));
                // Missing letter.
                add(found, w.substring(0, i) + c + w.substring(i));
            }
        }
        for (char c = 'a'; c <= 'z'; c++) add(found, w + c);
        return found.size() == 1 ? found.iterator().next() : null;
    }

    private void add(Set<String> found, String candidate) {
        if (candidate.length() >= 5 && common.contains(candidate)) found.add(candidate);
    }

    private static boolean easilyConfused(char a, char b) {
        if (a == b) return false;
        if ("aeiou".indexOf(a) >= 0 && "aeiou".indexOf(b) >= 0) return true;
        int rowA = row(a);
        int rowB = row(b);
        double xA = KEY_ROWS[rowA].indexOf(a) + ROW_OFFSET[rowA];
        double xB = KEY_ROWS[rowB].indexOf(b) + ROW_OFFSET[rowB];
        return Math.abs(rowA - rowB) <= 1 && Math.abs(xA - xB) <= 1;
    }

    private static int row(char c) {
        for (int i = 0; i < KEY_ROWS.length; i++) if (KEY_ROWS[i].indexOf(c) >= 0) return i;
        throw new IllegalArgumentException("not a-z: " + c);
    }

    private static boolean hasTripleLetter(String w) {
        for (int i = 2; i < w.length(); i++) {
            if (w.charAt(i) == w.charAt(i - 1) && w.charAt(i) == w.charAt(i - 2)) return true;
        }
        return false;
    }

    /** "xX_DarkWolf99" also counts as "dark", "wolf" and "darkwolf". */
    private static void addNameParts(String name, Set<String> names) {
        String spaced = name.replaceAll("([a-z])([A-Z])", "$1 $2");
        for (String part : (name + " " + name.replaceAll("[^A-Za-z]+", " ") + " " + spaced.replaceAll("[^A-Za-z]+", " ")).split("\\s+")) {
            if (part.length() >= 3) names.add(part.toLowerCase(Locale.ROOT));
        }
    }

    /** True for a name, a piece of one, a shortening ("drm" for Dream) or a near miss. */
    private static boolean isName(String w, Set<String> names) {
        if (w.length() < 3) return false;
        for (String name : names) {
            if (name.contains(w)) return true;
            if (name.charAt(0) == w.charAt(0) && isSubsequence(w, name)) return true;
            if (name.length() >= 4 && withinOneEdit(w, name)) return true;
        }
        return false;
    }

    private static boolean isSubsequence(String small, String big) {
        int i = 0;
        for (int j = 0; j < big.length() && i < small.length(); j++) {
            if (small.charAt(i) == big.charAt(j)) i++;
        }
        return i == small.length();
    }

    private static boolean withinOneEdit(String a, String b) {
        if (Math.abs(a.length() - b.length()) > 1) return false;
        int start = 0;
        int min = Math.min(a.length(), b.length());
        while (start < min && a.charAt(start) == b.charAt(start)) start++;
        int end = 0;
        while (end < min - start && a.charAt(a.length() - 1 - end) == b.charAt(b.length() - 1 - end)) end++;
        int restA = a.length() - start - end;
        int restB = b.length() - start - end;
        if (restA <= 1 && restB <= 1) return true;
        return restA == 2 && restB == 2 && a.charAt(start) == b.charAt(start + 1) && a.charAt(start + 1) == b.charAt(start);
    }

    /**
     * Splits on spaces and keeps only plain a-z words, with sentence punctuation trimmed off. Links,
     * :emotes:, @mentions and anything with digits are not words. Null means the message has accented
     * or non-Latin letters, so it should be left alone entirely.
     */
    private static List<Token> tokenize(String text) {
        List<Token> tokens = new ArrayList<>();
        int i = 0;
        while (i < text.length()) {
            if (text.charAt(i) == ' ') {
                i++;
                continue;
            }
            int end = text.indexOf(' ', i);
            if (end < 0) end = text.length();
            int from = i;
            int to = end;
            while (from < to && "\"'(".indexOf(text.charAt(from)) >= 0) from++;
            while (to > from && ".,!?;\"')".indexOf(text.charAt(to - 1)) >= 0) to--;
            boolean plain = to > from;
            for (int k = i; k < end; k++) {
                char c = text.charAt(k);
                if (c > 127 && Character.isLetter(c)) return null;
                if (k >= from && k < to && !(c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z')) plain = false;
            }
            if (plain) tokens.add(new Token(from, to, text.substring(from, to)));
            i = end;
        }
        return tokens;
    }

    private static List<String> inflections(String w) {
        List<String> forms = new ArrayList<>(List.of(w + "s", w + "es", w + "ed", w + "d", w + "ing", w + "er", w + "r", w + "ly"));
        String stem = w.substring(0, w.length() - 1);
        char last = w.charAt(w.length() - 1);
        if (last == 'e') forms.add(stem + "ing");
        if (last == 'y') forms.addAll(List.of(stem + "ies", stem + "ied", stem + "ily"));
        forms.addAll(List.of(w + last + "ing", w + last + "ed", w + last + "er"));
        return forms;
    }

    private static List<String> load(String file) {
        try (InputStream in = Corrector.class.getResourceAsStream("/chatautocorrect/" + file)) {
            if (in == null) throw new IOException("missing from the jar: " + file);
            List<String> out = new ArrayList<>();
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                if (line.isBlank() || line.startsWith("#")) continue;
                if (line.contains(":") || file.equals("frequency.txt")) out.add(line.trim());
                else out.addAll(List.of(line.trim().split("\\s+")));
            }
            return out;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
