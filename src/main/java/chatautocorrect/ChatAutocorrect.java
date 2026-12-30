package chatautocorrect;

import chatautocorrect.Corrector.Fix;
import java.io.IOException;
import java.nio.file.Path;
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
    private static final Path CONFIG = FabricLoader.getInstance().getConfigDir();
    private static final long HIGHLIGHT_MS = 1500;
    private static final int HIGHLIGHT_COLOR = 0xFF55FF55;
    private static final int MAX_LENGTH = 256;

    private static Corrector corrector;
    private static Level level = Level.MEDIUM;
    /** Set when an added capital is undone, until the next message. */
    private static boolean keepCase;
    private static EditBox chatBox;
    /** The chat screen the fixes belong to. */
    private static Object chatScreen;
    /** Fixes in the current message, oldest first, for undo and the highlight. */
    private static final List<Fix> fixes = new ArrayList<>();
    private static List<Fix> highlighted = List.of();
    private static long highlightUntil;

    @Override
    public void onInitializeClient() {
        corrector = new Corrector();
        loadLevel();
        try {
            Saved.allowed(CONFIG).forEach(corrector::allow);
        } catch (IOException e) {
            LOGGER.warn("Could not read the allowed words in {}", CONFIG, e);
        }
    }

    static Level level() {
        return level;
    }

    static void setLevel(Level value) {
        level = value;
        corrector.setLevel(value);
        try {
            Saved.saveLevel(CONFIG, value);
        } catch (IOException e) {
            LOGGER.warn("Could not save the level in {}", CONFIG, e);
        }
    }

    private static void loadLevel() {
        try {
            level = Saved.level(CONFIG);
        } catch (IOException | IllegalArgumentException e) {
            LOGGER.warn("Could not read the level in {}, using {}", CONFIG, level, e);
        }
        corrector.setLevel(level);
    }

    public static void chatOpened(Object screen, EditBox input) {
        chatBox = input;
        // Resizing the window sets the same screen up again, with the same text.
        if (screen == chatScreen) return;
        chatScreen = screen;
        forget();
    }

    /** The line was sent or swapped for another one, so the old fixes don't apply to it. */
    public static void forget() {
        fixes.clear();
        highlighted = List.of();
        keepCase = false;
    }

    public static void spaceTyped(EditBox box) {
        if (box != chatBox) return;
        String before = box.getValue();
        Corrector.Result result = corrector.correct(before, box.getCursorPosition(), false, playerNames(), keepCase);
        if (result.fixes().isEmpty() || result.text().length() > MAX_LENGTH) return;

        for (Fix fix : result.fixes()) {
            Corrector.shiftAfter(fixes, fix.start(), fix.to().length() - fix.from().length());
            fixes.add(fix);
        }
        box.setValue(result.text());
        box.moveCursorTo(result.cursor(), false);
        highlighted = result.fixes();
        highlightUntil = System.currentTimeMillis() + HIGHLIGHT_MS;
    }

    public static String sending(String message) {
        String fixed = corrector.correct(message, message.length(), true, playerNames(), keepCase).text();
        fixes.clear();
        keepCase = false;
        return fixed.length() > MAX_LENGTH ? message : fixed;
    }

    /** Puts the last fixed word back and never touches that word again. */
    public static boolean undo() {
        if (chatBox == null) return false;
        Corrector.Undone undone = Corrector.undo(chatBox.getValue(), chatBox.getCursorPosition(), fixes);
        if (undone == null) return false;
        chatBox.setValue(undone.text());
        chatBox.moveCursorTo(undone.cursor(), false);
        highlighted = List.of();
        Fix fix = undone.fix();
        // Undoing a capital shouldn't stop the word itself being checked in later messages.
        if (fix.from().equalsIgnoreCase(fix.to())) keepCase = true;
        else remember(fix.from().toLowerCase(Locale.ROOT));
        return true;
    }

    public static void drawHighlight(GuiGraphicsExtractor graphics) {
        if (chatBox == null) return;
        // Runs every frame, so it notices a word as soon as it is deleted or typed over.
        Corrector.forgetGone(fixes, chatBox.getValue());
        if (highlighted.isEmpty()) return;
        if (System.currentTimeMillis() > highlightUntil) {
            highlighted = List.of();
            return;
        }
        String text = chatBox.getValue();
        for (Fix fix : highlighted) {
            if (!Corrector.isAt(text, fix.to(), fix.start())) continue;
            int left = chatBox.getScreenX(fix.start());
            int right = chatBox.getScreenX(fix.start() + fix.to().length());
            // A message longer than the box scrolls, and then these positions no longer line up.
            if (chatBox.getScreenX(text.length()) > chatBox.getX() + chatBox.getInnerWidth()) return;
            graphics.fill(left, chatBox.getY() + 9, right, chatBox.getY() + 10, HIGHLIGHT_COLOR);
        }
    }

    private static void remember(String word) {
        corrector.allow(word);
        try {
            Saved.remember(CONFIG, word);
        } catch (IOException e) {
            LOGGER.warn("Could not save {} in {}", word, CONFIG, e);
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
