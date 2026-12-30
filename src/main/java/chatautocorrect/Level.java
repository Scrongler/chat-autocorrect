package chatautocorrect;

/** How much gets corrected. Each level does everything the one before it does. */
public enum Level {
    OFF("Off", "Nothing is changed."),
    LIGHT("Light", "Only common typos, like teh and becuase."),
    MEDIUM("Medium", "Also guesses small typos when the message is clearly English."),
    HIGH("High", "Guesses much more, even in short messages, and adds apostrophes."),
    VERY_STRICT("Very strict", "Also adds capitals, and fixes casual spellings like goin and pleasee.");

    public final String label;
    public final String description;

    Level(String label, String description) {
        this.label = label;
        this.description = description;
    }

    boolean atLeast(Level other) {
        return compareTo(other) >= 0;
    }
}
