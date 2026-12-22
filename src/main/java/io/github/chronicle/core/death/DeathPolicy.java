package io.github.chronicle.core.death;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/** Ordered, world-wide rules which decide what happens when a participant dies. */
public record DeathPolicy(Outcome fallback, List<Rule> rules) {
    public static final int MAX_RULES = 128;
    public static final int MAX_CONDITIONS_PER_RULE = 16;
    public static final int MAX_VALUES_PER_CONDITION = 128;
    public static final int MAX_VALUES_PER_RULE = 256;
    public static final int MAX_NAME_LENGTH = 80;
    public static final int MAX_VALUE_LENGTH = 160;

    public enum Outcome {
        RESPAWN("Respawn"), SPECTATOR("Spectator"), PERMANENT("Permanent death");
        private final String label;
        Outcome(String label) { this.label = label; }
        public String label() { return label; }
    }

    public enum Match { ALL, ANY }

    public enum Kind {
        CAUSE("Damage cause"),
        ATTACKER("Attacker"),
        RECENT_ATTACKER("Recent attacker"),
        REGION("Region"),
        DIMENSION("Dimension"),
        BIOME("Biome"),
        SURFACE("Surface"),
        EFFECT("Status effect"),
        ROLE("Player role");

        private final String label;
        Kind(String label) { this.label = label; }
        public String label() { return label; }
    }

    public DeathPolicy {
        Objects.requireNonNull(fallback, "fallback");
        rules = List.copyOf(Objects.requireNonNull(rules, "rules"));
        if (rules.size() > MAX_RULES) throw new IllegalArgumentException("Too many death rules");
        Set<UUID> ids = new HashSet<>();
        Set<String> names = new HashSet<>();
        for (Rule rule : rules) {
            Objects.requireNonNull(rule, "rule");
            if (!ids.add(rule.id())) throw new IllegalArgumentException("Duplicate death rule ID");
            if (!names.add(rule.name().toLowerCase(Locale.ROOT))) throw new IllegalArgumentException("Duplicate death rule name");
        }
    }

    public static DeathPolicy defaults() { return new DeathPolicy(Outcome.RESPAWN, List.of()); }

    /** Resolves the first rule whose condition group is satisfied, otherwise the fallback. */
    public Decision resolve(Predicate<Condition> matches) {
        Objects.requireNonNull(matches, "matches");
        for (Rule rule : rules) {
            boolean applies = rule.match() == Match.ALL
                    ? rule.conditions().stream().allMatch(matches)
                    : rule.conditions().stream().anyMatch(matches);
            if (applies) return new Decision(rule.outcome(), rule.name());
        }
        return new Decision(fallback, "Default outcome");
    }

    public record Rule(UUID id, String name, Outcome outcome, Match match, List<Condition> conditions) {
        public Rule {
            Objects.requireNonNull(id, "id");
            requireText(name, MAX_NAME_LENGTH, "rule name");
            Objects.requireNonNull(outcome, "outcome");
            Objects.requireNonNull(match, "match");
            conditions = List.copyOf(Objects.requireNonNull(conditions, "conditions"));
            if (conditions.isEmpty()) throw new IllegalArgumentException("A death rule needs a condition");
            if (conditions.size() > MAX_CONDITIONS_PER_RULE) throw new IllegalArgumentException("Too many death rule conditions");
            int values = 0;
            for (Condition condition : conditions) {
                Objects.requireNonNull(condition, "condition");
                values += condition.values().size();
            }
            if (values > MAX_VALUES_PER_RULE) throw new IllegalArgumentException("Too many death rule values");
        }
    }

    /** Values within one condition are alternatives; rule matching joins conditions with {@link Match}. */
    public record Condition(Kind kind, List<String> values, int recentSeconds) {
        public Condition {
            Objects.requireNonNull(kind, "kind");
            values = List.copyOf(Objects.requireNonNull(values, "values"));
            if (values.isEmpty()) throw new IllegalArgumentException("A death condition needs a value");
            if (values.size() > MAX_VALUES_PER_CONDITION) throw new IllegalArgumentException("Too many death condition values");
            Set<String> distinct = new HashSet<>();
            for (String value : values) {
                requireText(value, MAX_VALUE_LENGTH, "condition value");
                if (!distinct.add(value)) throw new IllegalArgumentException("Duplicate death condition value");
            }
            if (kind == Kind.RECENT_ATTACKER) {
                if (recentSeconds < 1 || recentSeconds > 60) throw new IllegalArgumentException("Recent attacker duration must be between 1 and 60 seconds");
            } else if (recentSeconds != 0) {
                throw new IllegalArgumentException("Only recent attacker conditions have a duration");
            }
        }
    }

    public record Decision(Outcome outcome, String ruleName) {
        public Decision {
            Objects.requireNonNull(outcome, "outcome");
            requireText(ruleName, MAX_NAME_LENGTH, "rule name");
        }
    }

    private static void requireText(String value, int maximum, String field) {
        Objects.requireNonNull(value, field);
        if (value.isBlank() || value.length() > maximum || value.codePoints().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Invalid " + field);
    }
}
