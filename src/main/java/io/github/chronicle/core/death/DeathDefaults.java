package io.github.chronicle.core.death;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Startup registration of companion-owned defaults. Saved map policies always take precedence. */
public final class DeathDefaults {
    private static final Map<String, DeathPolicy> POLICIES = new HashMap<>();

    private DeathDefaults() { }

    public static synchronized void register(String scenarioId, DeathPolicy policy) {
        Objects.requireNonNull(scenarioId);
        Objects.requireNonNull(policy);
        if (!scenarioId.matches("[a-z0-9_.-]+:[a-z0-9_./-]+") || scenarioId.length() > 160)
            throw new IllegalArgumentException("Invalid scenario ID");
        if (POLICIES.putIfAbsent(scenarioId, policy) != null)
            throw new IllegalArgumentException("Duplicate death policy defaults for " + scenarioId);
    }

    public static synchronized Optional<DeathPolicy> forScenario(String scenarioId) {
        return Optional.ofNullable(POLICIES.get(scenarioId));
    }
}
