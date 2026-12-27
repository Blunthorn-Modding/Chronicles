package io.github.chronicle.core.managed;

import org.junit.jupiter.api.Test;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.jupiter.api.Assertions.*;

class ManagedSetupReviewsTest {
    @Test void reviewsAreActorBoundSingleUseAndExpire() {
        var time = new AtomicLong();
        var reviews = new ManagedSetupReviews<String>(time::get);
        UUID actor = UUID.randomUUID(), stranger = UUID.randomUUID(), target = UUID.randomUUID();
        reviews.put(actor, target, "test:bind", "original");
        assertThrows(IllegalStateException.class, () -> reviews.take(stranger));
        assertEquals("original", reviews.take(actor).evidence());
        assertThrows(IllegalStateException.class, () -> reviews.take(actor));
        reviews.put(actor, target, "test:bind", "second");
        time.set(ManagedSetupReviews.LIFETIME_NANOS + 1);
        assertThrows(IllegalStateException.class, () -> reviews.take(actor));
        assertThrows(IllegalStateException.class, () -> reviews.take(actor));
    }
    @Test void newerReviewReplacesOldOneAndCancellationDoesNotTouchAnotherActor() {
        var reviews = new ManagedSetupReviews<String>(() -> 0L);
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), target = UUID.randomUUID();
        reviews.put(a, target, "test:a", "old");
        reviews.put(a, target, "test:b", "new");
        reviews.put(b, target, "test:b", "other");
        assertEquals("new", reviews.take(a).evidence());
        reviews.discard(b);
        assertThrows(IllegalStateException.class, () -> reviews.take(b));
    }
}
