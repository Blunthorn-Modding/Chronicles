package io.github.chronicle.core.menu;

import io.github.chronicle.core.death.DeathPolicy;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Private editor draft. Empty names and conditions are allowed until the operator saves. */
public record DeathEditorForm(UUID id, String name, DeathPolicy.Outcome outcome, DeathPolicy.Match match,
                              List<DeathPolicy.Condition> conditions, boolean creating, Map<String, String> labels) {
    public DeathEditorForm {
        Objects.requireNonNull(id);
        Objects.requireNonNull(outcome);
        Objects.requireNonNull(match);
        Objects.requireNonNull(name);
        conditions = List.copyOf(conditions);
        labels = Map.copyOf(labels);
        if (name.length() > 80 || conditions.size() > 16 || labels.size() > 256
                || conditions.stream().mapToInt(condition -> condition.values().size()).sum() > 256
                || labels.entrySet().stream().anyMatch(entry -> entry.getKey().length() > 200 || entry.getValue().length() > 160)) {
            throw new IllegalArgumentException("Death editor draft exceeds its bounds.");
        }
    }

    public String label(DeathPolicy.Kind kind, String value) {
        return labels.getOrDefault(kind.name() + ":" + value, value);
    }
}
