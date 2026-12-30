package chatautocorrect;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

/** What the mod keeps in the config folder. No Minecraft code in here, so it can be tested on its own. */
public final class Saved {
    private static final String LEVEL = "chat-autocorrect-level";
    /** How version 1.1 saved "off". */
    private static final String DISABLED = "chat-autocorrect-disabled";
    private static final String ALLOWED = "chat-autocorrect-allowed.txt";

    public static Level level(Path config) throws IOException {
        if (Files.exists(config.resolve(LEVEL))) return Level.valueOf(Files.readString(config.resolve(LEVEL)).trim());
        return Files.exists(config.resolve(DISABLED)) ? Level.OFF : Level.MEDIUM;
    }

    public static void saveLevel(Path config, Level level) throws IOException {
        Files.writeString(config.resolve(LEVEL), level.name() + "\n");
        Files.deleteIfExists(config.resolve(DISABLED));
    }

    /** The words never to change. Writes the file with its explanation the first time. */
    public static List<String> allowed(Path config) throws IOException {
        Path file = config.resolve(ALLOWED);
        if (Files.notExists(file)) {
            Files.createDirectories(config);
            Files.writeString(file, "# Words Chat Autocorrect must never change, one per line. Ctrl+Z in chat adds to this list.\n");
        }
        return Files.readAllLines(file).stream().map(String::trim).filter(l -> !l.isEmpty() && !l.startsWith("#")).toList();
    }

    public static void remember(Path config, String word) throws IOException {
        Path file = config.resolve(ALLOWED);
        // A hand-edited file may not end with a line break, which would glue two words together.
        String old = Files.exists(file) ? Files.readString(file) : "";
        String gap = old.isEmpty() || old.endsWith("\n") ? "" : "\n";
        Files.writeString(file, gap + word + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }
}
