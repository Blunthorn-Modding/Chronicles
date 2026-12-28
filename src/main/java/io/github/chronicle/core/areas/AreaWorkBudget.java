package io.github.chronicle.core.areas;

import java.util.Objects;
import java.util.function.LongSupplier;

/** A server-thread slice: inexpensive comparisons and actual mutations have separate bounds. */
public final class AreaWorkBudget {
    private final LongSupplier clock;
    private final long started, nanos;
    private final int positions, mutations;
    private int visited, written;

    public static AreaWorkBudget begin() {
        return new AreaWorkBudget(System::nanoTime, 6_000_000, 32768, 4096);
    }
    public AreaWorkBudget(LongSupplier clock, long nanos, int positions, int mutations) {
        this.clock = Objects.requireNonNull(clock);
        if (nanos <= 0 || positions <= 0 || mutations <= 0) throw new IllegalArgumentException("Positive area work limits required");
        this.nanos = nanos; this.positions = positions; this.mutations = mutations;
        started = clock.getAsLong();
    }
    public boolean next() {
        if (visited >= positions || written >= mutations || visited > 0 && clock.getAsLong() - started >= nanos) return false;
        visited++;
        return true;
    }
    public void wrote() { written++; }
}
