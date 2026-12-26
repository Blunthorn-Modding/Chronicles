package io.github.chronicle.core.managed;

import java.util.*;
import java.util.function.LongSupplier;

/** Connection-owned, single-use reviews. Evidence must be an immutable value. */
public final class ManagedSetupReviews<T> {
    public static final long LIFETIME_NANOS = 30_000_000_000L;
    public record Review<T>(UUID target, String action, T evidence, long createdAt) { }
    private final Map<UUID, Review<T>> pending = new HashMap<>();
    private final LongSupplier clock;
    public ManagedSetupReviews(LongSupplier clock) { this.clock = Objects.requireNonNull(clock); }
    public void put(UUID actor, UUID target, String action, T evidence) {
        Objects.requireNonNull(actor); Objects.requireNonNull(target); Objects.requireNonNull(action); Objects.requireNonNull(evidence);
        long now = clock.getAsLong();
        pending.values().removeIf(review -> now - review.createdAt() > LIFETIME_NANOS);
        if (!pending.containsKey(actor) && pending.size() >= 1024) throw new IllegalStateException("Too many pending block setup reviews");
        pending.put(actor, new Review<>(target, action, evidence, now));
    }
    public Review<T> take(UUID actor) {
        var review = pending.remove(actor);
        if (review == null || clock.getAsLong() - review.createdAt() > LIFETIME_NANOS)
            throw new IllegalStateException("Review this exact block setup action again; the prior review is missing or expired.");
        return review;
    }
    public void discard(UUID actor) { pending.remove(actor); }
}
