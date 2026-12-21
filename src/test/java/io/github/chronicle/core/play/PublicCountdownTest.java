package io.github.chronicle.core.play;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class PublicCountdownTest {
    @TempDir Path temp;

    @Test void countdownUsesOnlySavedPlayClock() {
        var countdown = new PublicCountdown("Next meeting", 60, 1000);
        assertEquals(60, countdown.remaining(1000));
        assertEquals(60, countdown.remaining(1001));
        assertEquals(59, countdown.remaining(1020));
        assertEquals(1, countdown.remaining(2199));
        assertEquals(0, countdown.remaining(2200));
        assertEquals(0, countdown.remaining(Long.MAX_VALUE));
        assertThrows(IllegalStateException.class, () -> countdown.remaining(999));
        assertEquals("05:01", PublicCountdown.time(301));
    }

    @Test void saveReloadReplaceAndClear() throws Exception {
        Path file = temp.resolve("countdown.bin");
        var store = new PublicCountdownStore(file);
        assertNull(store.load());
        var initial = new PublicCountdown("Session", 3600, 100);
        store.save(initial);
        var reopened = new PublicCountdownStore(file);
        assertEquals(initial, reopened.load());
        var replacement = new PublicCountdown("Vote", 120, 200);
        reopened.save(replacement);
        assertThrows(java.io.IOException.class, () -> store.save(null));
        var current = new PublicCountdownStore(file);
        assertEquals(replacement, current.load());
        current.save(null);
        assertNull(new PublicCountdownStore(file).load());
    }

    @Test void boundedLabelsAndDurations() {
        assertEquals("Countdown", new PublicCountdown(" ", 1, 0).label());
        assertThrows(IllegalArgumentException.class, () -> new PublicCountdown("a\nb", 1, 0));
        assertThrows(IllegalArgumentException.class, () -> new PublicCountdown("a".repeat(65), 1, 0));
        assertThrows(IllegalArgumentException.class, () -> new PublicCountdown("Valid", 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new PublicCountdown("Valid", PublicCountdown.MAX_SECONDS + 1, 0));
    }
}
