package io.github.chronicle.core.play;

/** A public, informational timer on the saved occupied-play clock. */
public record PublicCountdown(String label, int seconds, long startedAt) {
    public static final int MAX_SECONDS = 999 * 60 + 59;
    public static final int MAX_LABEL = 64;

    public PublicCountdown {
        if (label == null || label.length() > MAX_LABEL || label.codePoints().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Invalid countdown label.");
        label = label.strip();
        if (label.isEmpty()) label = "Countdown";
        if (seconds < 1 || seconds > MAX_SECONDS || startedAt < 0)
            throw new IllegalArgumentException("Enter a duration between 1 second and 999 minutes 59 seconds.");
    }

    public int remaining(long clock) {
        if (clock < startedAt) throw new IllegalStateException("Countdown is ahead of the saved play clock.");
        long ticks = Math.max(0, seconds * 20L - (clock - startedAt));
        return (int) ((ticks + 19) / 20);
    }

    public static String time(int remaining) {
        return String.format(java.util.Locale.ROOT, "%02d:%02d", remaining / 60, remaining % 60);
    }
}
