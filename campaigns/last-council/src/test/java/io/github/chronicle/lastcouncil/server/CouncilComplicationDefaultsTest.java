package io.github.chronicle.lastcouncil.server;

import io.github.chronicle.core.eventpool.EventPoolCatalogStore;
import io.github.chronicle.core.eventpool.EventPoolDefinition;
import io.github.chronicle.core.play.EventOccurrencePolicy;
import io.github.chronicle.core.play.ObservationCatalog;
import io.github.chronicle.core.play.PlayState;
import io.github.chronicle.lastcouncil.content.CouncilDefaults;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

final class CouncilComplicationDefaultsTest {
    @TempDir Path root;

    @Test void newDefaultPoolMatchesTenPlayableAnnouncements() {
        var events = CouncilDefaults.complications();
        var pool = CouncilDefaults.complicationPool();
        assertEquals(10, events.size());
        assertEquals(events.stream().map(event -> event.id()).toList(),
                pool.entries().stream().map(EventPoolDefinition.Entry::eventId).toList());
        assertTrue(pool.entries().stream().allMatch(entry -> entry.weight() == 1));
        assertTrue(events.stream().allMatch(event -> event.mode() == PlayState.Mode.MANUAL
                && event.occurrencePolicy() == EventOccurrencePolicy.ONCE && event.delayTicks() == 0
                && event.audience() == ObservationCatalog.Audience.PARTICIPANTS && event.text().startsWith(event.label() + "\n")
                && !event.sound().equals(CouncilDefaults.meetingCall().sound())));
        assertTrue(events.stream().noneMatch(event -> event.id().equals("last_council:empty_chalice")));
    }

    @Test void upgradesOnlyUntouchedStockPoolAndKeepsOtherPools() throws IOException {
        var file = new EventPoolCatalogStore(root.resolve("event-pools.json"));
        assertNull(file.load());
        var old = CouncilDefaults.previousComplicationPool();
        var extra = new EventPoolDefinition("last_council:extra", "Custom interruptions", old.entries());
        file.save(EventPoolCatalogStore.encode(Map.of(old.id(), old, extra.id(), extra)));

        assertTrue(ComplicationsRuntime.upgradeStockPool(file));
        assertEquals(Map.of(old.id(), CouncilDefaults.complicationPool(), extra.id(), extra),
                EventPoolCatalogStore.decode(file.load()));
        assertFalse(ComplicationsRuntime.upgradeStockPool(file));
    }

    @Test void preservesCustomizedAndMissingPool() throws IOException {
        var file = new EventPoolCatalogStore(root.resolve("event-pools.json"));
        assertFalse(ComplicationsRuntime.upgradeStockPool(file));
        assertNull(file.load());
        var old = CouncilDefaults.previousComplicationPool();
        var changed = new EventPoolDefinition(old.id(), old.label(),
                List.of(new EventPoolDefinition.Entry(old.entries().getFirst().eventId(), 4)));
        for (Map<String, EventPoolDefinition> state : List.of(Map.of(old.id(), changed), Map.<String, EventPoolDefinition>of())) {
            byte[] expected = EventPoolCatalogStore.encode(state);
            file.save(expected);
            assertFalse(ComplicationsRuntime.upgradeStockPool(file));
            assertArrayEquals(expected, file.load());
        }
    }
}
