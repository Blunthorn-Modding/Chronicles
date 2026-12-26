package io.github.chronicle.core.server;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class SetupChecksTest {
    @Test void noProvidersRetainsExistingReadinessAndWarningsAreNotErrors() {
        var registry = new SetupChecks.Registry();
        assertTrue(registry.check(null).ready());
        registry.register("test:optional", "Optional", server -> List.of(
                new SetupChecks.Finding("Growth", "Deliberately disabled", SetupChecks.Severity.WARNING)));
        assertTrue(registry.check(null).ready());
        registry.register("test:required", "Required", server -> List.of(
                new SetupChecks.Finding("Source", "Choose a source region", SetupChecks.Severity.ERROR)));
        assertFalse(registry.check(null).ready());
        assertEquals(2, registry.check(null).findings().size());
    }
    @Test void failedProviderCannotHideMissingSetupOrOtherProvidersAndRegistryFreezes() {
        var registry = new SetupChecks.Registry();
        registry.register("test:broken", "Broken", server -> { throw new IllegalStateException("Unavailable store"); });
        registry.register("test:ready", "Ready", server -> List.of(
                new SetupChecks.Finding("State", "Ready", SetupChecks.Severity.INFO)));
        var result = registry.check(null);
        assertFalse(result.ready());
        assertEquals(2, result.findings().size());
        assertTrue(result.findings().getFirst().message().contains("Unavailable store"));
        registry.freeze();
        assertThrows(IllegalStateException.class, () -> registry.register("test:late", "Late", s -> List.of()));
    }
}
