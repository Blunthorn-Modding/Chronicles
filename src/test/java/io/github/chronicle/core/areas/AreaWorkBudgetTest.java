package io.github.chronicle.core.areas;

import org.junit.jupiter.api.Test;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.jupiter.api.Assertions.*;

class AreaWorkBudgetTest {
    @Test void unchangedSixteenThousandCellScanIsNotArtificiallySpreadOverSixtyThreeTicks() {
        var clock = new AtomicLong();
        var budget = new AreaWorkBudget(clock::get, 4_000_000, 32768, 4096);
        int visited = 0;
        while (visited < 16000 && budget.next()) visited++;
        assertEquals(16000, visited);
    }
    @Test void realWritesHaveTheirOwnHardLimit() {
        var budget = new AreaWorkBudget(() -> 0L, 4_000_000, 32768, 4096);
        int visited = 0;
        while (budget.next()) { visited++; budget.wrote(); }
        assertEquals(4096, visited);
    }
    @Test void elapsedTimeYieldsEvenWhenManyReadSlotsRemain() {
        var clock = new AtomicLong();
        var budget = new AreaWorkBudget(clock::get, 4_000_000, 32768, 4096);
        assertTrue(budget.next());
        clock.set(4_000_000);
        assertFalse(budget.next());
    }
    @Test void firstCellStillMakesProgressAfterSetupUsedTheTimeAllowance() {
        var clock = new AtomicLong();
        var budget = new AreaWorkBudget(clock::get, 4_000_000, 32768, 4096);
        clock.set(10_000_000);
        assertTrue(budget.next());
        assertFalse(budget.next());
    }
    @Test void positionLimitAlsoBoundsAnUnchangingClock() {
        var budget = new AreaWorkBudget(() -> 0L, 4_000_000, 17, 4);
        int positions = 0;
        while (budget.next()) positions++;
        assertEquals(17, positions);
    }
}
