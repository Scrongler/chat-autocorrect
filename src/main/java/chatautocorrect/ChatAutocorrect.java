package chatautocorrect;

import chatautocorrect.Corrector.Fix;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.multiplayer.PlayerInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Connects the {@link Corrector} to the chat box. */
public final class ChatAutocorrect implements ClientModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger("chatautocorrect");
    private static final Path ALLOWED = FabricLoader.getInstance().getConfigDir().resolve("chat-autocorrect-allowed.txt");
    /** Exists only while autocorrect is switched off. */
    private static final Path DISABLED = FabricLoader.getInstance().getConfigDir().resolve("chat-autocorrect-disabled");
    private static final long HIGHLIGHT_MS = 1500;
    private static final int HIGHLIGHT_COLOR = 0xFF55FF55;
    private static final int MAX_LENGTH = 256;

    private static Corrector corrector;
    private static boolean enabled;
    private static EditBox chatBox;
    /** Fixes in the current message, oldest first, for undo and the highlight. */
    private static final List<Fix> fixes = new ArrayList<>();
    private static List<Fix> highlighted = List.of();
    private static long highlightUntil;

    @Override
    public void onInitializeClient() {
        corrector = new Corrector();
        enabled = Files.notExists(DISABLED);
        try {
            if (Files.notExists(ALLOWED)) {
                Files.createDirectories(ALLOWED.getParent());
                Files.writeString(ALLOWED, "# Words Chat Autocorrect must never change, one per line. Ctrl+Z in chat adds to this list.\n");
            }
            for (String line : Files.readAllLines(ALLOWED)) {
                if (!line.isBlank() && !line.startsWith("#")) corrector.allow(line.trim());
            }
        } catch (IOException e) {
            LOGGER.warn("Could not read {}", ALLOWED, e);
        }
    }

    static boolean isEnabled() {
        return enabled;
    }

    static void setEnabled(boolean on) {
        enabled = on;
        try {
            if (on) Files.deleteIfExists(DISABLED);
            else Files.writeString(DISABLED, "Chat Autocorrect is switched off. Delete this file or use the mod's settings to switch it on.\n");
        } catch (IOException e) {
            LOGGER.warn("Could not save the on/off setting to {}", DISABLED, e);
        }
    }

    public static void chatOpened(EditBox input) {
        chatBox = input;
        fixes.clear();
        highlighted = List.of();
    }

    public static void spaceTyped(EditBox box) {
        if (!enabled || box != chatBox) return;
        String before = box.getValue();
        Corrector.Result result = corrector.correct(before, box.getCursorPosition(), false, playerNames());
        if (result.fixes().isEmpty() || result.text().length() > MAX_LENGTH) return;

        for (Fix fix : result.fixes()) {
            shiftFixesAfter(fix.start(), fix.to().length() - fix.from().length());
            fixes.add(fix);
        }
        box.setValue(result.text());
        box.moveCursorTo(result.cursor(), false);
        highlighted = result.fixes();
        highlightUntil = System.currentTimeMillis() + HIGHLIGHT_MS;
    }

    public static String sending(String message) {
        if (!enabled) return message;
        String fixed = corrector.correct(message, message.length(), true, playerNames()).text();
        fixes.clear();
        return fixed.length() > MAX_LENGTH ? message : fixed;
    }

    /** Puts the last fixed word back and never touches that word again. */
    public static boolean undo() {
        while (chatBox != null && !fixes.isEmpty()) {
            Fix fix = fixes.removeLast();
            String text = chatBox.getValue();
            if (!isStillThere(fix, text)) continue; // edited since, so there is nothing to put back

            int end = fix.start() + fix.to().length();
            int delta = fix.from().length() - fix.to().length();
            int cursor = chatBox.getCursorPosition();
            chatBox.setValue(text.substring(0, fix.start()) + fix.from() + text.substring(end));
            chatBox.moveCursorTo(cursor >= end ? cursor + delta : Math.min(cursor, fix.start() + fix.from().length()), false);
            shiftFixesAfter(fix.start(), delta);
            highlighted = List.of();
            remember(fix.from().toLowerCase(Locale.ROOT));
            return true;
        }
        return false;
    }

    public static void drawHighlight(GuiGraphicsExtractor graphics) {
        if (chatBox == null || highlighted.isEmpty()) return;
        if (System.currentTimeMillis() > highlightUntil) {
            highlighted = List.of();
            return;
        }
        String text = chatBox.getValue();
        for (Fix fix : highlighted) {
            if (!isStillThere(fix, text)) continue;
            int left = chatBox.getScreenX(fix.start());
            int right = chatBox.getScreenX(fix.start() + fix.to().length());
            // A message longer than the box scrolls, and then these positions no longer line up.
            if (chatBox.getScreenX(text.length()) > chatBox.getX() + chatBox.getInnerWidth()) return;
            graphics.fill(left, chatBox.getY() + 9, right, chatBox.getY() + 10, HIGHLIGHT_COLOR);
        }
    }

    private static boolean isStillThere(Fix fix, String text) {
        int end = fix.start() + fix.to().length();
        return text.startsWith(fix.to(), fix.start()) && (end == text.length() || !Character.isLetter(text.charAt(end)));
    }

    private static void shiftFixesAfter(int position, int delta) {
        fixes.replaceAll(f -> f.start() > position ? new Fix(f.start() + delta, f.from(), f.to()) : f);
    }

    private static void remember(String word) {
        corrector.allow(word);
        try {
            Files.writeString(ALLOWED, word + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            LOGGER.warn("Could not save {} to {}", word, ALLOWED, e);
        }
    }

    private static List<String> playerNames() {
        List<String> names = new ArrayList<>();
        var player = Minecraft.getInstance().player;
        if (player == null) return names;
        for (PlayerInfo info : player.connection.getOnlinePlayers()) {
            names.add(info.getProfile().name());
            // Servers often show nicknames in the tab list.
            if (info.getTabListDisplayName() != null) names.add(info.getTabListDisplayName().getString());
        }
        return names;
    }
}
