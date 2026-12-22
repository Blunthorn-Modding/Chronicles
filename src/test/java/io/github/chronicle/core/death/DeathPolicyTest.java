package io.github.chronicle.core.death;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import static io.github.chronicle.core.death.DeathPolicy.Outcome.*;
import static org.junit.jupiter.api.Assertions.*;

class DeathPolicyTest {
    @TempDir Path root;

    @Test void defaultsPreserveOrdinaryRespawn() {
        var defaults = DeathPolicy.defaults();
        assertEquals(RESPAWN, defaults.resolve(condition -> true).outcome());
        assertEquals("Default outcome", defaults.resolve(condition -> true).ruleName());
        assertTrue(defaults.rules().isEmpty());
    }

    @Test void registeredDefaultsOnlySeedAnUnconfiguredMap() throws Exception {
        var first = new DeathPolicy(SPECTATOR, List.of(rule("Companion rule", PERMANENT, DeathPolicy.Match.ALL,
                condition(DeathPolicy.Kind.CAUSE, "example:poison"))));
        DeathDefaults.register("example:scenario", first);
        assertTrue(DeathDefaults.forScenario("other:scenario").isEmpty());
        assertEquals(first, DeathDefaults.forScenario("example:scenario").orElseThrow());
        var store = new DeathStore(root);
        assertEquals(first, store.loadPolicy(first));
        store.savePolicy(DeathPolicy.defaults());
        assertEquals(DeathPolicy.defaults(), new DeathStore(root).loadPolicy(first));
    }

    @Test void firstMatchingRuleWinsAndSupportsAllAndAny() {
        var sculk = condition(DeathPolicy.Kind.SURFACE, "#test:sculk");
        var player = condition(DeathPolicy.Kind.ATTACKER, "player");
        var strict = rule("strict", PERMANENT, DeathPolicy.Match.ALL, sculk, player);
        var broad = rule("broad", SPECTATOR, DeathPolicy.Match.ANY, sculk, player);
        var policy = new DeathPolicy(RESPAWN, List.of(strict, broad));

        assertEquals(PERMANENT, policy.resolve(matches(sculk, player)).outcome());
        assertEquals("strict", policy.resolve(matches(sculk, player)).ruleName());
        assertEquals(SPECTATOR, policy.resolve(matches(sculk)).outcome());
        assertEquals(SPECTATOR, policy.resolve(matches(player)).outcome());
        assertEquals(RESPAWN, policy.resolve(matches()).outcome());
    }

    @Test void migrationRetainsLegacyPriorityWithStableOrderedRules() throws Exception {
        Files.writeString(root.resolve("death-policy.json"), """
                {"fallback":"RESPAWN","onSculk":"PERMANENT","killedByPlayer":"SPECTATOR","respawn":"VANILLA"}
                """);
        var migrated = new DeathStore(root).loadPolicy();
        assertEquals(RESPAWN, migrated.fallback());
        assertEquals(List.of(PERMANENT, SPECTATOR), migrated.rules().stream().map(DeathPolicy.Rule::outcome).toList());
        assertEquals(DeathPolicy.Kind.SURFACE, migrated.rules().getFirst().conditions().getFirst().kind());
        assertEquals("#chronicle_core:permanent_death_sculk", migrated.rules().getFirst().conditions().getFirst().values().getFirst());
        assertEquals(DeathPolicy.Kind.ATTACKER, migrated.rules().get(1).conditions().getFirst().kind());
        assertEquals("player", migrated.rules().get(1).conditions().getFirst().values().getFirst());
        assertEquals(migrated.rules().getFirst().id(), new DeathStore(root).loadPolicy().rules().getFirst().id());
    }

    @Test void policyAndProvenanceRoundTripIndependently() throws Exception {
        var policy = new DeathPolicy(SPECTATOR, List.of(rule("Poison", PERMANENT, DeathPolicy.Match.ALL,
                new DeathPolicy.Condition(DeathPolicy.Kind.CAUSE, List.of("minecraft:magic"), 0))));
        UUID id = UUID.randomUUID();
        var outcomes = Map.of(id, new DeathStore.Record(PERMANENT, "Player", "survival", "Poison", "minecraft:magic"));
        var store = new DeathStore(root);
        assertEquals(DeathPolicy.defaults(), store.loadPolicy());
        assertTrue(store.loadOutcomes().isEmpty());
        store.savePolicy(policy);
        store.saveOutcomes(outcomes);

        var reopened = new DeathStore(root);
        assertEquals(policy, reopened.loadPolicy());
        assertEquals(outcomes, reopened.loadOutcomes());
        reopened.savePolicy(DeathPolicy.defaults());
        assertEquals(outcomes, new DeathStore(root).loadOutcomes());
    }

    @Test void invalidRulesAndPersistedDataAreRejectedWithoutResettingFiles() throws Exception {
        var condition = condition(DeathPolicy.Kind.ROLE, "guard");
        assertThrows(IllegalArgumentException.class, () -> new DeathPolicy.Condition(DeathPolicy.Kind.ROLE, List.of("guard", "guard"), 0));
        assertThrows(IllegalArgumentException.class, () -> new DeathPolicy.Condition(DeathPolicy.Kind.RECENT_ATTACKER, List.of("player"), 0));
        assertThrows(IllegalArgumentException.class, () -> new DeathPolicy(RESPAWN, List.of(
                rule("Same", PERMANENT, DeathPolicy.Match.ALL, condition), rule("same", SPECTATOR, DeathPolicy.Match.ALL, condition))));
        assertThrows(IllegalArgumentException.class, () -> new DeathPolicy.Rule(UUID.randomUUID(), "empty", RESPAWN, DeathPolicy.Match.ALL, List.of()));
        assertThrows(IllegalArgumentException.class, () -> DeathStore.decodeRule("{\"id\":\"" + UUID.randomUUID() + "\",\"name\":\"x\",\"outcome\":\"RESPAWN\",\"match\":\"ALL\",\"conditions\":[],\"extra\":true}"));

        Path policy = root.resolve("death-policy.json");
        Files.writeString(policy, "{\"schema\":2,\"fallback\":\"INVALID\",\"rules\":[]}");
        assertThrows(java.io.IOException.class, new DeathStore(root)::loadPolicy);
        assertEquals("{\"schema\":2,\"fallback\":\"INVALID\",\"rules\":[]}", Files.readString(policy));
    }

    @Test void legacyRecordsWithoutProvenanceRemainReadable() throws Exception {
        UUID id = UUID.randomUUID();
        Files.writeString(root.resolve("death-outcomes.json"), "{\"" + id + "\":{\"outcome\":\"SPECTATOR\",\"name\":\"Player\",\"previousMode\":\"adventure\"}}");
        var record = new DeathStore(root).loadOutcomes().get(id);
        assertEquals("", record.ruleName());
        assertEquals("", record.causeId());
    }

    private static DeathPolicy.Condition condition(DeathPolicy.Kind kind, String value) {
        return new DeathPolicy.Condition(kind, List.of(value), kind == DeathPolicy.Kind.RECENT_ATTACKER ? 10 : 0);
    }

    private static DeathPolicy.Rule rule(String name, DeathPolicy.Outcome outcome, DeathPolicy.Match match, DeathPolicy.Condition... conditions) {
        return new DeathPolicy.Rule(UUID.nameUUIDFromBytes(name.getBytes()), name, outcome, match, List.of(conditions));
    }

    private static Predicate<DeathPolicy.Condition> matches(DeathPolicy.Condition... conditions) {
        return candidate -> List.of(conditions).contains(candidate);
    }
}
