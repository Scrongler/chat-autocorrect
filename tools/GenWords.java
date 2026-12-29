import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

/**
 * Writes words.txt: every form of every word in the Hunspell dictionaries, plus Minecraft's own terms.
 * Usage: GenWords out.txt minecraft-client.jar dictionary-without-extension...
 */
class GenWords {
    record Rule(boolean prefix, boolean cross, String strip, String add, Pattern condition) {}

    static final TreeSet<String> words = new TreeSet<>();

    public static void main(String[] args) throws Exception {
        for (int i = 2; i < args.length; i++) dictionary(args[i]);
        try (ZipFile jar = new ZipFile(args[1])) {
            String json = new String(jar.getInputStream(jar.getEntry("assets/minecraft/lang/en_us.json")).readAllBytes(), "UTF-8");
            Matcher value = Pattern.compile("\": \"(.*)\"").matcher(json);
            while (value.find()) {
                for (String word : value.group(1).split("[^A-Za-z']+")) add(word);
            }
        }
        Files.write(Path.of(args[0]), words);
        System.out.println(words.size() + " words");
    }

    static void dictionary(String base) throws Exception {
        Map<Character, List<Rule>> rules = new HashMap<>();
        Map<Character, Boolean> cross = new HashMap<>();
        for (String line : Files.readAllLines(Path.of(base + ".aff"))) {
            String[] p = line.trim().split("\\s+");
            if (!p[0].equals("SFX") && !p[0].equals("PFX")) continue;
            char flag = p[1].charAt(0);
            if (p.length == 4 && p[3].matches("\\d+")) {
                cross.put(flag, p[2].equals("Y"));
                continue;
            }
            boolean prefix = p[0].equals("PFX");
            String condition = p.length > 4 ? p[4] : ".";
            rules.computeIfAbsent(flag, f -> new ArrayList<>()).add(new Rule(prefix, cross.get(flag),
                p[2].equals("0") ? "" : p[2], p[3].equals("0") ? "" : p[3].split("/")[0],
                Pattern.compile(prefix ? "^" + condition + ".*" : ".*" + condition + "$")));
        }
        List<String> lines = Files.readAllLines(Path.of(base + ".dic"));
        for (String line : lines.subList(1, lines.size())) {
            String[] p = line.split("\\s")[0].split("/");
            String word = p[0];
            String flags = p.length > 1 ? p[1] : "";
            add(word);
            List<String> suffixed = new ArrayList<>();
            for (char flag : flags.toCharArray()) {
                for (Rule rule : rules.getOrDefault(flag, List.of())) {
                    if (rule.prefix) continue;
                    String form = apply(rule, word);
                    if (form == null) continue;
                    add(form);
                    if (rule.cross) suffixed.add(form);
                }
            }
            suffixed.add(word);
            for (char flag : flags.toCharArray()) {
                for (Rule rule : rules.getOrDefault(flag, List.of())) {
                    if (!rule.prefix) continue;
                    for (String form : suffixed) add(apply(rule, form));
                }
            }
        }
    }

    static String apply(Rule rule, String word) {
        if (!rule.condition.matcher(word).matches()) return null;
        if (rule.prefix) return word.startsWith(rule.strip) ? rule.add + word.substring(rule.strip.length()) : null;
        return word.endsWith(rule.strip) ? word.substring(0, word.length() - rule.strip.length()) + rule.add : null;
    }

    static void add(String word) {
        if (word != null && word.matches("[A-Za-z]{2,}")) words.add(word.toLowerCase(Locale.ROOT));
    }
}
