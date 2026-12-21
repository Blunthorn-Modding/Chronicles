package io.github.chronicle.core.death;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import io.github.chronicle.core.persistence.AtomicDataFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Authoring settings travel with the map; death records belong to one run. */
public final class DeathStore {
    private static final Gson JSON = new GsonBuilder().setStrictness(com.google.gson.Strictness.STRICT).setPrettyPrinting().create();
    private final AtomicDataFile policy;
    private final AtomicDataFile outcomes;

    public record Record(DeathPolicy.Outcome outcome, String name, String previousMode) {
        public Record {
            Objects.requireNonNull(outcome);
            Objects.requireNonNull(name);
            if (outcome == DeathPolicy.Outcome.RESPAWN || name.isBlank() || name.length() > 64
                    || !java.util.Set.of("survival", "adventure", "creative").contains(previousMode)) {
                throw new IllegalArgumentException("Invalid recorded death outcome");
            }
        }
    }

    public DeathStore(Path root) {
        policy = new AtomicDataFile(root.resolve("death-policy.json"), 16384);
        outcomes = new AtomicDataFile(root.resolve("death-outcomes.json"), 1024 * 1024);
    }

    public DeathPolicy loadPolicy() throws IOException {
        byte[] bytes = policy.load();
        if (bytes == null) return DeathPolicy.defaults();
        try {
            var object = io.github.chronicle.core.books.BookConfig.strictObject(new String(bytes, StandardCharsets.UTF_8));
            if (!java.util.Set.of("fallback", "onSculk", "killedByPlayer", "respawn").containsAll(object.keySet()))
                throw new IllegalArgumentException("Unknown death policy setting");
            return new DeathPolicy(outcome(object, "fallback"), outcome(object, "onSculk"),
                    outcome(object, "killedByPlayer"), DeathPolicy.Respawn.valueOf(object.get("respawn").getAsString()));
        } catch (RuntimeException error) { throw new IOException("Invalid death policy", error); }
    }

    private static DeathPolicy.Outcome outcome(com.google.gson.JsonObject object, String key) {
        var value = object.get(key);
        return value == null || value.isJsonNull() ? null : DeathPolicy.Outcome.valueOf(value.getAsString());
    }

    public Map<UUID, Record> loadOutcomes() throws IOException {
        byte[] bytes = outcomes.load();
        if (bytes == null) return Map.of();
        try {
            Map<UUID, Record> decoded = JSON.fromJson(new String(bytes, StandardCharsets.UTF_8),
                    new TypeToken<Map<UUID, Record>>(){}.getType());
            return Map.copyOf(decoded);
        } catch (RuntimeException error) { throw new IOException("Invalid death outcomes", error); }
    }

    public void savePolicy(DeathPolicy value) throws IOException {
        policy.save(JSON.toJson(value).getBytes(StandardCharsets.UTF_8));
    }

    public void saveOutcomes(Map<UUID, Record> value) throws IOException {
        outcomes.save(JSON.toJson(value).getBytes(StandardCharsets.UTF_8));
    }
}
