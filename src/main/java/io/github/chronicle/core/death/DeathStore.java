package io.github.chronicle.core.death;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.chronicle.core.books.BookConfig;
import io.github.chronicle.core.persistence.AtomicDataFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Authoring rules travel with the map; recorded outcomes belong to one run. */
public final class DeathStore {
    private static final Gson JSON = new GsonBuilder().setStrictness(com.google.gson.Strictness.STRICT).setPrettyPrinting().create();
    private static final int POLICY_SCHEMA = 2;
    public static final int MAX_POLICY_BYTES = 2 * 1024 * 1024;
    public static final int MAX_RULE_JSON_CHARS = 131072;
    private static final int MAX_OUTCOME_BYTES = 1024 * 1024;
    private static final String SCULK_SURFACE = "#chronicle_core:permanent_death_sculk";
    private final AtomicDataFile policy;
    private final AtomicDataFile outcomes;

    public record Record(DeathPolicy.Outcome outcome, String name, String previousMode, String ruleName, String causeId) {
        public Record {
            Objects.requireNonNull(outcome, "outcome");
            requireText(name, 64, "recorded player name");
            if (outcome == DeathPolicy.Outcome.RESPAWN || !Set.of("survival", "adventure", "creative").contains(previousMode))
                throw new IllegalArgumentException("Invalid recorded death outcome");
            requireOptionalText(ruleName, DeathPolicy.MAX_NAME_LENGTH, "recorded rule name");
            requireOptionalText(causeId, DeathPolicy.MAX_VALUE_LENGTH, "recorded cause");
        }

        /** Compatibility constructor for records made before rule and cause provenance existed. */
        public Record(DeathPolicy.Outcome outcome, String name, String previousMode) {
            this(outcome, name, previousMode, "", "");
        }
    }

    public DeathStore(Path root) {
        policy = new AtomicDataFile(root.resolve("death-policy.json"), MAX_POLICY_BYTES);
        outcomes = new AtomicDataFile(root.resolve("death-outcomes.json"), MAX_OUTCOME_BYTES);
    }

    public DeathPolicy loadPolicy() throws IOException {
        return loadPolicy(null);
    }

    /** A companion's default is installed only for a map without a saved policy. */
    public DeathPolicy loadPolicy(DeathPolicy initial) throws IOException {
        byte[] bytes = policy.load();
        if (bytes == null) {
            if (initial == null) return DeathPolicy.defaults();
            savePolicy(initial);
            return initial;
        }
        try {
            JsonObject root = BookConfig.strictObject(new String(bytes, StandardCharsets.UTF_8));
            return root.has("schema") ? decodeCurrent(root) : migrateLegacy(root);
        } catch (RuntimeException error) {
            throw new IOException("Invalid death policy", error);
        }
    }

    /** Decodes exactly one editor-submitted rule using the persisted-rule schema. */
    public static DeathPolicy.Rule decodeRule(String json) {
        if (json == null || json.length() > MAX_RULE_JSON_CHARS) throw new IllegalArgumentException("Death rule request is absent or too large");
        return decodeRule(BookConfig.strictObject(json));
    }

    public Map<UUID, Record> loadOutcomes() throws IOException {
        byte[] bytes = outcomes.load();
        if (bytes == null) return Map.of();
        try {
            JsonObject root = BookConfig.strictObject(new String(bytes, StandardCharsets.UTF_8));
            if (root.size() > 4096) throw new IllegalArgumentException("Too many recorded death outcomes");
            Map<UUID, Record> result = new LinkedHashMap<>();
            for (var entry : root.entrySet()) {
                UUID id = UUID.fromString(entry.getKey());
                if (result.containsKey(id)) throw new IllegalArgumentException("Duplicate recorded death");
                result.put(id, decodeRecord(object(entry.getValue(), "recorded outcome")));
            }
            return Map.copyOf(result);
        } catch (RuntimeException error) {
            throw new IOException("Invalid death outcomes", error);
        }
    }

    public void savePolicy(DeathPolicy value) throws IOException {
        byte[] bytes = JSON.toJson(encodePolicy(Objects.requireNonNull(value))).getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_POLICY_BYTES) throw new IllegalArgumentException("Death rules exceed the saved policy size limit.");
        policy.save(bytes);
    }

    public void saveOutcomes(Map<UUID, Record> value) throws IOException {
        Objects.requireNonNull(value, "value");
        if (value.size() > 4096) throw new IllegalArgumentException("Too many recorded death outcomes");
        JsonObject root = new JsonObject();
        for (var entry : value.entrySet())
            root.add(Objects.requireNonNull(entry.getKey(), "recorded player").toString(), encodeRecord(Objects.requireNonNull(entry.getValue(), "recorded outcome")));
        outcomes.save(JSON.toJson(root).getBytes(StandardCharsets.UTF_8));
    }

    private static DeathPolicy decodeCurrent(JsonObject root) {
        exact(root, Set.of("schema", "fallback", "rules"), "death policy");
        if (integer(root.get("schema"), "schema") != POLICY_SCHEMA) throw new IllegalArgumentException("Unsupported death policy schema");
        JsonArray rules = array(root.get("rules"), "rules");
        if (rules.size() > DeathPolicy.MAX_RULES) throw new IllegalArgumentException("Too many death rules");
        List<DeathPolicy.Rule> decoded = new ArrayList<>();
        for (JsonElement element : rules) decoded.add(decodeRule(object(element, "death rule")));
        return new DeathPolicy(enumValue(root.get("fallback"), DeathPolicy.Outcome.class, "fallback"), decoded);
    }

    private static DeathPolicy migrateLegacy(JsonObject root) {
        Set<String> keys = root.keySet();
        if (!keys.containsAll(Set.of("fallback", "respawn")) || !Set.of("fallback", "onSculk", "killedByPlayer", "respawn").containsAll(keys))
            throw new IllegalArgumentException("Unknown legacy death policy setting");
        DeathPolicy.Outcome fallback = enumValue(root.get("fallback"), DeathPolicy.Outcome.class, "fallback");
        // Validate the removed global respawn setting before deliberately dropping it. Spawn policy remains role-owned.
        enumValue(root.get("respawn"), LegacyRespawn.class, "respawn");
        List<DeathPolicy.Rule> migrated = new ArrayList<>();
        DeathPolicy.Outcome sculk = optionalEnum(root.get("onSculk"), DeathPolicy.Outcome.class, "onSculk");
        DeathPolicy.Outcome player = optionalEnum(root.get("killedByPlayer"), DeathPolicy.Outcome.class, "killedByPlayer");
        if (sculk != null) migrated.add(legacyRule("sculk", "Deaths on permanent-death sculk", sculk,
                new DeathPolicy.Condition(DeathPolicy.Kind.SURFACE, List.of(SCULK_SURFACE), 0)));
        if (player != null) migrated.add(legacyRule("player", "Deaths caused by a player", player,
                new DeathPolicy.Condition(DeathPolicy.Kind.ATTACKER, List.of("player"), 0)));
        // TimSort is stable: for equal outcomes preserve legacy surface-before-attacker precedence.
        migrated.sort(Comparator.comparing(DeathPolicy.Rule::outcome).reversed());
        return new DeathPolicy(fallback, migrated);
    }

    private static DeathPolicy.Rule legacyRule(String key, String name, DeathPolicy.Outcome outcome, DeathPolicy.Condition condition) {
        UUID id = UUID.nameUUIDFromBytes(("chronicle_core:death-rule:" + key).getBytes(StandardCharsets.UTF_8));
        return new DeathPolicy.Rule(id, name, outcome, DeathPolicy.Match.ALL, List.of(condition));
    }

    private static JsonObject encodePolicy(DeathPolicy policy) {
        JsonObject root = new JsonObject();
        root.addProperty("schema", POLICY_SCHEMA);
        root.addProperty("fallback", policy.fallback().name());
        JsonArray rules = new JsonArray();
        for (DeathPolicy.Rule rule : policy.rules()) rules.add(encodeRule(rule));
        root.add("rules", rules);
        return root;
    }

    private static DeathPolicy.Rule decodeRule(JsonObject object) {
        exact(object, Set.of("id", "name", "outcome", "match", "conditions"), "death rule");
        JsonArray conditions = array(object.get("conditions"), "conditions");
        if (conditions.size() > DeathPolicy.MAX_CONDITIONS_PER_RULE) throw new IllegalArgumentException("Too many death rule conditions");
        List<DeathPolicy.Condition> decoded = new ArrayList<>();
        for (JsonElement element : conditions) decoded.add(decodeCondition(object(element, "death condition")));
        return new DeathPolicy.Rule(UUID.fromString(string(object.get("id"), "rule id")), string(object.get("name"), "rule name"),
                enumValue(object.get("outcome"), DeathPolicy.Outcome.class, "rule outcome"),
                enumValue(object.get("match"), DeathPolicy.Match.class, "rule match"), decoded);
    }

    private static JsonObject encodeRule(DeathPolicy.Rule rule) {
        JsonObject object = new JsonObject();
        object.addProperty("id", rule.id().toString());
        object.addProperty("name", rule.name());
        object.addProperty("outcome", rule.outcome().name());
        object.addProperty("match", rule.match().name());
        JsonArray conditions = new JsonArray();
        for (DeathPolicy.Condition condition : rule.conditions()) conditions.add(encodeCondition(condition));
        object.add("conditions", conditions);
        return object;
    }

    private static DeathPolicy.Condition decodeCondition(JsonObject object) {
        exact(object, Set.of("kind", "values", "recentSeconds"), "death condition");
        JsonArray values = array(object.get("values"), "condition values");
        if (values.size() > DeathPolicy.MAX_VALUES_PER_CONDITION) throw new IllegalArgumentException("Too many death condition values");
        List<String> decoded = new ArrayList<>();
        for (JsonElement value : values) decoded.add(string(value, "condition value"));
        return new DeathPolicy.Condition(enumValue(object.get("kind"), DeathPolicy.Kind.class, "condition kind"), decoded,
                integer(object.get("recentSeconds"), "recentSeconds"));
    }

    private static JsonObject encodeCondition(DeathPolicy.Condition condition) {
        JsonObject object = new JsonObject();
        object.addProperty("kind", condition.kind().name());
        JsonArray values = new JsonArray();
        for (String value : condition.values()) values.add(value);
        object.add("values", values);
        object.addProperty("recentSeconds", condition.recentSeconds());
        return object;
    }

    private static Record decodeRecord(JsonObject object) {
        Set<String> legacy = Set.of("outcome", "name", "previousMode");
        Set<String> current = Set.of("outcome", "name", "previousMode", "ruleName", "causeId");
        if (!object.keySet().equals(legacy) && !object.keySet().equals(current)) throw new IllegalArgumentException("Unexpected recorded death fields");
        return new Record(enumValue(object.get("outcome"), DeathPolicy.Outcome.class, "recorded outcome"),
                string(object.get("name"), "recorded name"), string(object.get("previousMode"), "recorded previous mode"),
                object.has("ruleName") ? string(object.get("ruleName"), "recorded rule name") : "",
                object.has("causeId") ? string(object.get("causeId"), "recorded cause") : "");
    }

    private static JsonObject encodeRecord(Record record) {
        JsonObject object = new JsonObject();
        object.addProperty("outcome", record.outcome().name());
        object.addProperty("name", record.name());
        object.addProperty("previousMode", record.previousMode());
        object.addProperty("ruleName", record.ruleName());
        object.addProperty("causeId", record.causeId());
        return object;
    }

    private static JsonObject object(JsonElement value, String field) {
        if (value == null || !value.isJsonObject()) throw new IllegalArgumentException("Expected " + field + " object");
        return value.getAsJsonObject();
    }

    private static JsonArray array(JsonElement value, String field) {
        if (value == null || !value.isJsonArray()) throw new IllegalArgumentException("Expected " + field + " array");
        return value.getAsJsonArray();
    }

    private static String string(JsonElement value, String field) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) throw new IllegalArgumentException("Expected " + field + " string");
        return value.getAsString();
    }

    private static int integer(JsonElement value, String field) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) throw new IllegalArgumentException("Expected " + field + " number");
        String text = value.getAsString();
        if (!text.matches("0|[1-9][0-9]*")) throw new IllegalArgumentException("Expected " + field + " integer");
        try { return Integer.parseInt(text); }
        catch (NumberFormatException error) { throw new IllegalArgumentException("Invalid " + field + " integer", error); }
    }

    private static <T extends Enum<T>> T enumValue(JsonElement value, Class<T> type, String field) {
        try { return Enum.valueOf(type, string(value, field)); }
        catch (IllegalArgumentException error) { throw new IllegalArgumentException("Invalid " + field, error); }
    }

    private static <T extends Enum<T>> T optionalEnum(JsonElement value, Class<T> type, String field) {
        if (value == null || value.isJsonNull()) return null;
        return enumValue(value, type, field);
    }

    private static void exact(JsonObject object, Set<String> expected, String name) {
        if (!object.keySet().equals(expected)) throw new IllegalArgumentException("Unexpected " + name + " fields");
    }

    private static void requireText(String value, int maximum, String field) {
        if (value == null || value.isBlank() || value.length() > maximum || value.codePoints().anyMatch(Character::isISOControl)) throw new IllegalArgumentException("Invalid " + field);
    }

    private static void requireOptionalText(String value, int maximum, String field) {
        if (value == null || value.length() > maximum || value.codePoints().anyMatch(Character::isISOControl)) throw new IllegalArgumentException("Invalid " + field);
    }

    private enum LegacyRespawn { PLAYER_OR_ROLE, VANILLA }
}
