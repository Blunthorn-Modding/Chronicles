package io.github.chronicle.core.death;

import java.util.Objects;

/** A world-wide default and two independent conditional overrides. */
public record DeathPolicy(Outcome fallback, Outcome onSculk, Outcome killedByPlayer, Respawn respawn) {
    public enum Outcome {
        RESPAWN("Respawn"), SPECTATOR("Spectator"), PERMANENT("Permanent death");
        private final String label;
        Outcome(String label) { this.label = label; }
        public String label() { return label; }
    }

    public enum Respawn { PLAYER_OR_ROLE, VANILLA }

    public DeathPolicy {
        Objects.requireNonNull(fallback);
        Objects.requireNonNull(respawn);
    }

    public static DeathPolicy defaults() {
        return new DeathPolicy(Outcome.RESPAWN, null, null, Respawn.PLAYER_OR_ROLE);
    }

    public Outcome resolve(boolean sculk, boolean playerKill) {
        Outcome surface = sculk ? onSculk : null;
        Outcome attacker = playerKill ? killedByPlayer : null;
        if (surface == null) return attacker == null ? fallback : attacker;
        if (attacker == null) return surface;
        return surface.ordinal() >= attacker.ordinal() ? surface : attacker;
    }
}
