import chatautocorrect.Corrector;
import chatautocorrect.Level;
import chatautocorrect.Saved;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Run with: java CorrectorTest [folder of Minecraft translation files named xx_yy.json]. */
class CorrectorTest {
    static final List<String> PLAYERS = List.of("Notch_99", "Dream", "xX_DarkWolf99", "TechnoBlaide", "Jonnas");
    static final Corrector corrector = new Corrector();
    static int failures;

    public static void main(String[] args) throws Exception {
        fixes("i have teh elytra", "i have the elytra");
        fixes("can you trde me netherite", "can you trade me netherite");
        fixes("Teh creeper blew up", "The creeper blew up");
        fixes("becuase i said so", "because i said so");
        fixes("where is the vilager, bro?", "where is the villager, bro?");
        fixes("do you have any diamnds left", "do you have any diamonds left");
        fixes("i will be there tomorow!", "i will be there tomorrow!");

        for (String same : List.of(
            "gg ngl that was insane", "tp to Notch_99 pls", "i got a bto", "/msg alex helo",
            // Other languages, with and without their special letters.
            "jeg kommer nu", "hvad laver du lige nu", "kan du give mig noget mad", "vil du handle diamanter",
            "ich habe keine diamanten", "wo ist der server", "hola amigo tienes diamantes", "je veux une epee",
            "¿tienes comida?", "minuten problema importante",
            // English with one foreign or unrecognisable word in it.
            "she said problema to me yesterday", "we need more diamanten for this", "what does ganske mean in english",
            "i think that is zxqvrt honestly", "you should ask blorptang about that", "can you say guten morgen to them",
            "please give this to brkfst when you see them", "he went to the kjøkken again",
            // Names, shortened names and misspelled names.
            "did drm take my stuff again", "tell darkwolf that we are here", "please ask techno about this",
            "where did tecnho go with my stuff", "i think jonas took your sword", "you and Trde should come here",
            // Written that way on purpose.
            "that was sooooo good please", "pleasee can you help me", "nothin to see here right now", "i was goin there again",
            "what colour is your armour", "NOOO MY DIAMNDS ARE GONE", "check https://exmaple.com for more", "look at my_hosue right now",
            "im on my way there now", "you dont have to do that")) fixes(same, same);

        typing();
        levels();
        allowing();
        undoing();
        saving();
        reviewed();
        listsDoNotOverlap();
        randomTypos();
        if (args.length > 0) {
            List.of(Level.MEDIUM, Level.HIGH, Level.VERY_STRICT).parallelStream().forEach(level -> {
                try {
                    translations(Path.of(args[0]), level);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
        }

        System.out.println(failures == 0 ? "ALL PASSED" : failures + " FAILED");
        if (failures > 0) System.exit(1);
    }

    static void fixes(String typed, String expected) {
        check(typed, expected, corrector.correct(typed, typed.length(), true, PLAYERS).text());
        // Typing it out one space at a time and then sending must end in the same place.
        String text = "";
        for (String word : typed.split(" ")) {
            text += (text.isEmpty() ? "" : " ") + word;
            if (!text.equals(typed)) {
                var result = corrector.correct(text + " ", text.length() + 1, false, PLAYERS);
                check("cursor after typing: " + text, "" + result.text().length(), "" + result.cursor());
                text = result.text().substring(0, result.text().length() - 1);
            }
        }
        check("typed out: " + typed, expected, corrector.correct(text, text.length(), true, PLAYERS).text());
    }

    static void typing() {
        // An early typo waits until the message is clearly English, then gets fixed.
        var early = corrector.correct("trde ", 5, false, PLAYERS);
        check("too early to tell", "trde ", early.text());
        // The word being typed is left alone, and the cursor keeps its place in the middle of the text.
        String middle = "i want teh  because you have it";
        var result = corrector.correct(middle, 11, false, PLAYERS);
        check("middle", "i want the  because you have it", result.text());
        check("unfinished word", "we have teh", corrector.correct("we have teh", 11, false, PLAYERS).text());
        // Two fixes in one go report where they ended up.
        var two = corrector.correct("becuase you have diamnds here", 29, true, PLAYERS);
        for (var fix : two.fixes()) check("position of " + fix.to(), fix.to(), two.text().substring(fix.start(), fix.start() + fix.to().length()));
        check("two fixes", "2", "" + two.fixes().size());
    }

    static void levels() {
        String typed = "teh vilager dont want your diamnds";
        List<String> expected = List.of(typed, "the villager dont want your diamnds", "the villager dont want your diamonds",
            "the villager don't want your diamonds", "The villager don't want your diamonds");
        for (Level level : Level.values()) at(level, typed, expected.get(level.ordinal()));

        at(Level.HIGH, "im goin there with you pleasee", "I'm goin there with you pleasee");
        at(Level.VERY_STRICT, "im goin there with you pleasee", "I'm going there with you please");
        at(Level.VERY_STRICT, "can i have that", "Can I have that");
        // Protected even at the highest levels.
        for (Level level : List.of(Level.HIGH, Level.VERY_STRICT)) {
            for (String same : List.of("gg ngl", "/msg alex dont", "jeg kommer nu", "ich habe keine diamanten",
                "brkfst zxqvrt blorptang", "Dream Notch_99 drm")) at(level, same, same);
        }
        at(Level.VERY_STRICT, "techno is here with you", "techno is here with you");

        for (var pair : List.of("helo|hello", "i nede food|i need food", "can u hlep me|can u help me",
                "wher is teh vilage|where is the village", "somone stole my stuf|someone stole my stuff",
                "come to my bsae|come to my base", "giv me the swrod plz|give me the sword plz",
                "i cant fnid it|i can't find it", "im goign home|I'm going home")) {
            at(Level.HIGH, pair.split("\\|")[0], pair.split("\\|")[1]);
        }
        at(Level.HIGH, "move a bee nest", "move a bee nest");
        for (String command : List.of("/msg ", "/message ", "/w ")) {
            // The name after the command is never touched, even when it looks like a typo.
            at(Level.MEDIUM, command + "teh i have teh diamnds for you", command + "teh i have the diamonds for you");
            at(Level.VERY_STRICT, command + "Dream helo", command + "Dream hello");
            at(Level.HIGH, command + "helo", command + "helo");
        }
        at(Level.HIGH, "/me helo there", "/me helo there");
        at(Level.MEDIUM, "/r i have teh diamnds for you", "/r i have the diamonds for you");
        at(Level.HIGH, "/r helo", "/r hello");
        at(Level.HIGH, "/reload helo", "/reload helo");
        at(Level.HIGH, "/msgs alex helo", "/msgs alex helo");
        Corrector whisper = new Corrector();
        var spaced = whisper.correct("/w alex teh ", 12, false, PLAYERS);
        check("private message on space", "/w alex the |12|8", spaced.text() + "|" + spaced.cursor() + "|" + spaced.fixes().getFirst().start());

        Corrector strict = new Corrector();
        strict.setLevel(Level.VERY_STRICT);
        check("undone capital stays off", "can you help", strict.correct("can you help", 12, true, PLAYERS, true).text());
    }

    static void at(Level level, String typed, String expected) {
        Corrector own = new Corrector();
        own.setLevel(level);
        check(level + ": " + typed, expected, own.correct(typed, typed.length(), true, PLAYERS).text());
    }

    static void allowing() {
        Corrector own = new Corrector();
        own.allow("Teh");
        own.allow("trde");
        String text = "teh thing you want to trde with";
        check("allowed words", text, own.correct(text, text.length(), true, PLAYERS).text());
    }

    static void undoing() {
        var fixes = new ArrayList<>(List.of(new Corrector.Fix(0, "teh", "the"), new Corrector.Fix(4, "diamnds", "diamonds")));
        var last = Corrector.undo("the diamonds", 12, fixes);
        check("undo last", "the diamnds|11", last.text() + "|" + last.cursor());
        check("nothing left", "null", "" + Corrector.undo("teh", 3, new ArrayList<>(List.of(new Corrector.Fix(0, "teh", "the")))));

        // Typing before a fixed word moves it, even when the same word is typed in front of it.
        check("typed before", "4", followed("the cat", "the the cat", 4));
        check("typed at the start", "4", followed("the cat", "hey the cat", 4));
        // A stray letter next to it, taken back again, changes nothing.
        check("stray letter", "0", followed("the", "then", 4));
        check("taken back", "0", followed("then", "the", 3));
        // Deleting or editing the word itself drops the fix, although another "the" is there.
        check("deleted", "gone", followed("the dog near the house", " dog near the house", 0));
        check("edited", "gone", followed("the", "th", 2));

        Corrector strict = new Corrector();
        strict.setLevel(Level.VERY_STRICT);
        String unsure = "i think you have diamnds zxqvrt";
        check("no capitals with an unknown word", "i think you have diamonds zxqvrt", strict.correct(unsure, unsure.length(), true, PLAYERS).text());
    }

    static void reviewed() {
        String mash = "can you see the " + "qzxkvjwf".repeat(30);
        at(Level.VERY_STRICT, mash, mash);
        at(Level.HIGH, "what is the poin of this", "what is the point of this");
        Corrector own = new Corrector();
        String named = "give it to creper pls";
        check("part of a name", named, own.correct(named, named.length(), true, List.of("skycreper")).text());

        var fixes = new ArrayList<>(List.of(new Corrector.Fix(2, "teh", "the"), new Corrector.Fix(10, "diamnds", "diamonds")));
        Corrector.shiftAfter(fixes, 2, 3);
        check("later fixes move", "2 13", fixes.get(0).start() + " " + fixes.get(1).start());
    }

    /** Where a fix on the first "the" ends up after an edit. */
    static String followed(String before, String after, int cursor) {
        var fixes = new ArrayList<>(List.of(new Corrector.Fix(0, "teh", "the")));
        Corrector.follow(fixes, before, after, cursor);
        return fixes.isEmpty() ? "gone" : "" + fixes.getFirst().start();
    }

    static void saving() throws Exception {
        Path config = Files.createTempDirectory("autocorrect");
        check("default level", "MEDIUM", "" + Saved.level(config));
        Files.writeString(config.resolve("chat-autocorrect-disabled"), "x");
        check("old off setting", "OFF", "" + Saved.level(config));
        Saved.saveLevel(config, Level.HIGH);
        check("saved level", "HIGH false", Saved.level(config) + " " + Files.exists(config.resolve("chat-autocorrect-disabled")));
        check("new word file", "[]", "" + Saved.allowed(config));
        Files.writeString(config.resolve("chat-autocorrect-allowed.txt"), "smol");
        Saved.remember(config, "yeet");
        Saved.remember(config, "bussin");
        check("no glued words", "[smol, yeet, bussin]", "" + Saved.allowed(config));
        try (var files = Files.list(config)) {
            for (Path file : files.toList()) Files.delete(file);
        }
        Files.delete(config);
    }

    static void listsDoNotOverlap() throws Exception {
        TreeSet<String> clash = new TreeSet<>(list("foreign.txt"));
        TreeSet<String> english = new TreeSet<>(list("common.txt"));
        english.addAll(list("slang.txt"));
        clash.retainAll(english);
        check("foreign words that are also English", "[]", clash.toString());
    }

    static List<String> list(String name) throws Exception {
        List<String> out = new ArrayList<>();
        for (String line : Files.readAllLines(Path.of("src/main/resources/chatautocorrect", name))) {
            if (!line.startsWith("#")) out.addAll(Arrays.asList(line.trim().split("\\s+")));
        }
        return out;
    }

    /** Makes random slips in everyday words and counts how often the fix is right. */
    static void randomTypos() throws Exception {
        Random random = new Random(1);
        List<String> words = list("common.txt").stream().filter(w -> w.length() >= 5).toList();
        int right = 0, wrong = 0, left = 0;
        TreeSet<String> examples = new TreeSet<>();
        for (int i = 0; i < 20000; i++) {
            String word = words.get(random.nextInt(words.size()));
            int at = 1 + random.nextInt(word.length() - 1);
            String typo = switch (random.nextInt(3)) {
                case 0 -> word.substring(0, at) + word.substring(at + 1);
                case 1 -> at + 1 < word.length() ? word.substring(0, at) + word.charAt(at + 1) + word.charAt(at) + word.substring(at + 2) : word;
                default -> word.substring(0, at) + word.charAt(at) + word.substring(at);
            };
            if (typo.equals(word)) continue;
            String before = "do you think that ";
            String fixed = corrector.correct(before + typo, before.length() + typo.length(), true, List.of()).text().substring(before.length());
            if (fixed.equals(word)) right++;
            else if (fixed.equals(typo)) left++;
            else {
                wrong++;
                if (examples.size() < 12) examples.add(word + " -> " + typo + " -> " + fixed);
            }
        }
        System.out.printf("random typos: %d fixed right, %d left alone, %d fixed wrong %s%n", right, left, wrong, examples);
        check("wrong fixes under 1%", "true", "" + (wrong * 100 < right));
    }

    /** Every line of Minecraft's translations, as someone might type it in chat. Nothing should change. */
    static void translations(Path folder, Level level) throws Exception {
        Corrector own = new Corrector();
        own.setLevel(level);
        try (var files = Files.list(folder)) {
            for (Path file : files.sorted().toList()) {
                boolean english = file.getFileName().toString().startsWith("en_");
                Matcher value = Pattern.compile("\": \"(.*)\"").matcher(Files.readString(file));
                int lines = 0, changed = 0, capitals = 0;
                List<String> examples = new ArrayList<>();
                while (value.find()) {
                    String line = value.group(1);
                    if (line.contains("%") || line.contains("\\")) continue;
                    // Lower case and without accents is the hardest version to recognise.
                    String plain = Normalizer.normalize(line.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                        .replaceAll("\\p{M}", "").replace("ø", "o").replace("æ", "ae").replace("ß", "ss").replace("ł", "l").replace("ı", "i");
                    lines++;
                    var result = own.correct(plain, plain.length(), true, List.of());
                    // Capitals are counted apart: Very strict adds them, and some lines here really are English.
                    if (!result.fixes().isEmpty() && result.fixes().stream().allMatch(f -> f.from().equalsIgnoreCase(f.to()))) {
                        if (!english) capitals++;
                    } else if (!result.fixes().isEmpty()) {
                        changed++;
                        if (examples.size() < (english ? 40 : 6)) examples.add(result.fixes().stream().map(f -> f.from() + "->" + f.to()).toList() + " in: " + plain);
                    }
                }
                System.out.printf("%s %s: %d of %d lines changed, %d only capitalised %s%n", level, file.getFileName(), changed, lines, capitals, examples);
                check(level + " " + file.getFileName() + " under 0.5% capitalised", "true", "" + (capitals * 200 < lines));
                // High and Very strict guess far more on purpose; this only stops it getting much worse.
                if (!english && level != Level.MEDIUM) check(level + " " + file.getFileName() + " under 10% changed", "true", "" + (changed * 10 < lines));
                else if (english && level != Level.MEDIUM) check(level + " " + file.getFileName() + " under 0.3% changed", "true", "" + (changed * 333 < lines));
                else check(level + " " + file.getFileName() + (english ? " unchanged" : " under 0.1% changed"), "true", "" + (english ? changed == 0 : changed * 1000 < lines));
            }
        }
    }

    static void check(String what, String expected, String actual) {
        if (expected.equals(actual)) return;
        failures++;
        System.out.println("FAIL " + what + "\n  expected: " + expected + "\n  actual:   " + actual);
    }
}
