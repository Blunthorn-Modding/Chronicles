package io.github.chronicle.core.death;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

import static io.github.chronicle.core.death.DeathPolicy.Outcome.*;
import static org.junit.jupiter.api.Assertions.*;

class DeathPolicyTest {
    @TempDir Path root;

    @Test void defaultPreservesOrdinaryRespawn() {
        var defaults = DeathPolicy.defaults();
        for (boolean sculk : new boolean[]{true, false}) {
            for (boolean player : new boolean[]{true, false}) assertEquals(RESPAWN, defaults.resolve(sculk, player));
        }
        assertEquals(DeathPolicy.Respawn.PLAYER_OR_ROLE, defaults.respawn());
    }

    @Test void specificRulesOverrideDefaultAndOverlapsChooseStricterOutcome() {
        var policy = new DeathPolicy(RESPAWN, PERMANENT, SPECTATOR, DeathPolicy.Respawn.VANILLA);
        assertEquals(RESPAWN, policy.resolve(false, false));
        assertEquals(PERMANENT, policy.resolve(true, false));
        assertEquals(SPECTATOR, policy.resolve(false, true));
        assertEquals(PERMANENT, policy.resolve(true, true));
        var exemption = new DeathPolicy(PERMANENT, RESPAWN, null, DeathPolicy.Respawn.PLAYER_OR_ROLE);
        assertEquals(RESPAWN, exemption.resolve(true, false));
        assertEquals(PERMANENT, exemption.resolve(false, true));
    }

    @Test void settingsAndDeathsSurviveReloadIndependently() throws Exception {
        var store = new DeathStore(root);
        assertEquals(DeathPolicy.defaults(), store.loadPolicy());
        assertTrue(store.loadOutcomes().isEmpty());
        var policy = new DeathPolicy(SPECTATOR, null, PERMANENT, DeathPolicy.Respawn.VANILLA);
        var id = UUID.randomUUID();
        var outcomes = Map.of(id, new DeathStore.Record(PERMANENT, "Player", "survival"));
        store.savePolicy(policy);
        store.saveOutcomes(outcomes);
        var reopened = new DeathStore(root);
        assertEquals(policy, reopened.loadPolicy());
        assertEquals(outcomes, reopened.loadOutcomes());
        reopened.savePolicy(DeathPolicy.defaults());
        assertEquals(outcomes, new DeathStore(root).loadOutcomes());
    }

    @Test void malformedOutcomeIsPreserved() throws Exception {
        var path = root.resolve("death-outcomes.json");
        Files.writeString(path, "{broken");
        var store = new DeathStore(root);
        assertThrows(java.io.IOException.class, store::loadOutcomes);
        assertEquals("{broken", Files.readString(path));
    }

    @Test void unknownConditionalOutcomeDoesNotSilentlyFallBack() throws Exception {
        Files.writeString(root.resolve("death-policy.json"), "{\"fallback\":\"RESPAWN\",\"onSculk\":\"INVALID\",\"respawn\":\"VANILLA\"}");
        assertThrows(java.io.IOException.class, new DeathStore(root)::loadPolicy);
    }
}
