package io.github.chronicle.lastcouncil.content;

import com.google.gson.*;
import io.github.chronicle.core.books.BookConfig;
import io.github.chronicle.lastcouncil.network.CataloguePayloads.Category;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Pure source editing. The strict content codec remains the validation boundary. */
public final class CouncilContentEditor {
    private CouncilContentEditor() {}
    private static final List<String> COUNTS = List.of("secretsPerHouse", "goalsPerHouse", "knowledgeChancePercent");
    private static final Map<String,String> BUILTIN_RESOURCES = Map.ofEntries(
            Map.entry("grain", "Grain"), Map.entry("timber", "Timber"), Map.entry("fuel", "Fuel"),
            Map.entry("weapons", "Weapons"), Map.entry("iron", "Iron"), Map.entry("transport", "Transport"),
            Map.entry("salt", "Salt"), Map.entry("preserved_food", "Preserved food"), Map.entry("horses", "Horses"),
            Map.entry("credit", "Credit"), Map.entry("wagons", "Wagons"), Map.entry("stone", "Stone"), Map.entry("refuge", "Refuge"));

    /** Installed resource types are usable in an empty custom profile without importing its story. */
    public static Map<String,String> resourceChoices(CouncilContent content) {
        var result = new TreeMap<>(content.drawRules().resources());
        for (var entry : new TreeMap<>(BUILTIN_RESOURCES).entrySet()) if (result.size() < 256 || result.containsKey(entry.getKey())) result.putIfAbsent(entry.getKey(), entry.getValue());
        return Collections.unmodifiableMap(result);
    }

    private static JsonArray strings(Collection<String> values) {
        JsonArray out = new JsonArray(); values.stream().sorted().forEach(out::add); return out;
    }

    /** Produce an editable schema-3 view even when its canonical legacy representation is schema 2. */
    private static JsonObject root(CouncilContent content) throws IOException {
        JsonObject out = JsonParser.parseString(new String(CouncilContentJson.encode(content), StandardCharsets.UTF_8)).getAsJsonObject();
        var rules = content.drawRules();
        out.addProperty("schema", 3);
        out.addProperty("secretDrawMode", rules.secretDrawMode().name());
        JsonObject optional = new JsonObject();
        optional.addProperty("enabled", rules.optionalNeeds().enabled());
        optional.addProperty("chancePercent", rules.optionalNeeds().chancePercent());
        out.add("optionalNeeds", optional);
        JsonObject resources = new JsonObject(); new TreeMap<>(rules.resources()).forEach(resources::addProperty); out.add("resources", resources);
        JsonObject offers = new JsonObject(); new TreeMap<>(rules.houseOffers()).forEach((house, ids) -> offers.add(house, strings(ids))); out.add("houseOffers", offers);
        if (!out.has("needs")) out.add("needs", new JsonArray());
        for (JsonElement element : out.getAsJsonArray("secrets")) {
            JsonObject secret = element.getAsJsonObject();
            if (!secret.has("numbers")) secret.add("numbers", new JsonObject());
            if (!secret.has("kind")) secret.addProperty("kind", "UNCLASSIFIED");
            if (!secret.has("maximumExtraNeed")) secret.addProperty("maximumExtraNeed", "NONE");
            for (String key : List.of("incompatibleNeedTags", "resourcesOffered", "resourcesRemoved"))
                if (!secret.has(key)) secret.add(key, new JsonArray());
        }
        return out;
    }

    private static String field(Category category) {
        return switch (category) { case HOUSES -> "houses"; case SECRETS -> "secrets"; case GOALS -> "goals"; case NEEDS -> "needs"; case KNOWLEDGE -> ""; };
    }
    public static List<String> ids(CouncilContent content, Category category) {
        return switch (category) {
            case HOUSES -> content.houses().keySet().stream().sorted().toList();
            case SECRETS -> content.secrets().stream().map(CouncilContent.SecretTemplate::id).sorted().toList();
            case GOALS -> content.goals().stream().map(CouncilContent.GoalTemplate::id).sorted().toList();
            case NEEDS -> content.drawRules().needs().stream().map(OptionalNeeds.NeedTemplate::id).sorted().toList();
            case KNOWLEDGE -> List.of("rules");
        };
    }
    private static JsonObject rulesDocument(JsonObject source) {
        JsonObject out = new JsonObject(); COUNTS.forEach(key -> out.add(key, source.get(key)));
        out.add("secretDrawMode", source.get("secretDrawMode"));
        out.add("optionalNeedsEnabled", source.getAsJsonObject("optionalNeeds").get("enabled"));
        out.add("needChancePercent", source.getAsJsonObject("optionalNeeds").get("chancePercent"));
        return out;
    }
    public static Map<String,JsonObject> documents(CouncilContent content, Category category) throws IOException {
        JsonObject source = root(content); Map<String,JsonObject> result = new HashMap<>();
        if (category == Category.KNOWLEDGE) result.put("rules", rulesDocument(source));
        else if (category == Category.HOUSES) source.getAsJsonObject("houses").entrySet().forEach(entry -> {
            JsonObject house = entry.getValue().getAsJsonObject().deepCopy();
            house.add("resourcesOffered", source.getAsJsonObject("houseOffers").has(entry.getKey())
                    ? source.getAsJsonObject("houseOffers").get(entry.getKey()).deepCopy() : new JsonArray());
            result.put(entry.getKey(), house);
        });
        else for (JsonElement entry : source.getAsJsonArray(field(category))) {
            JsonObject item = entry.getAsJsonObject(); result.put(item.get("id").getAsString(), item);
        }
        return result;
    }
    public static JsonObject document(CouncilContent content, Category category, String id) throws IOException {
        var result = documents(content, category).get(category == Category.KNOWLEDGE ? "rules" : id);
        if (result == null) throw new IllegalArgumentException("Record no longer exists.");
        return result;
    }
    private static String newHouseId() { return "last_council:house/" + UUID.randomUUID(); }
    public static String nextFactKey(Set<String> existing) { for (int i=1;i<=129;i++) if (!existing.contains("fact.value"+i)) return "fact.value"+i; throw new IllegalArgumentException("Too many template values."); }
    public static String nextNumberName(Set<String> existing) { for (int i=1;i<=129;i++) if (!existing.contains("value"+i)) return "value"+i; throw new IllegalArgumentException("Too many template values."); }
    public static JsonObject blank(Category category) {
        JsonObject out = new JsonObject();
        switch (category) {
            case HOUSES -> { out.addProperty("id", newHouseId()); for (String key : List.of("title","reputation","description","interests")) out.addProperty(key, ""); out.addProperty("defaultCandidate", false); out.add("resourcesOffered", new JsonArray()); }
            case SECRETS, GOALS, NEEDS -> {
                out.addProperty("id", category == Category.NEEDS ? "last_council:need/"+UUID.randomUUID() : "");
                out.addProperty("weight", 1); out.addProperty("text", ""); out.add("applicableHouseIds", new JsonArray());
                if (category == Category.SECRETS) {
                    out.add("facts", new JsonObject()); out.add("numbers", new JsonObject()); out.addProperty("kind", "UNCLASSIFIED"); out.addProperty("maximumExtraNeed", "NONE");
                    for (String key : List.of("incompatibleNeedTags", "resourcesOffered", "resourcesRemoved")) out.add(key, new JsonArray());
                } else if (category == Category.NEEDS) {
                    out.addProperty("severity", "LIGHT"); out.addProperty("resourceId", ""); out.add("incompatibilityTags", new JsonArray());
                }
            }
            case KNOWLEDGE -> throw new IllegalArgumentException("Rules already exist.");
        }
        return out;
    }
    public static CouncilContent save(CouncilContent content, Category category, String oldId, byte[] bytes) throws IOException {
        String text;
        try { text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(bytes)).toString(); }
        catch (java.nio.charset.CharacterCodingException failure) { throw new IOException("Invalid UTF-8.", failure); }
        JsonObject item = BookConfig.strictObject(text), source = root(content);
        if (category == Category.KNOWLEDGE) {
            Set<String> oldKeys = Set.copyOf(COUNTS), newKeys = Set.of("secretsPerHouse","goalsPerHouse","knowledgeChancePercent","secretDrawMode","optionalNeedsEnabled","needChancePercent");
            if (!item.keySet().equals(oldKeys) && !item.keySet().equals(newKeys)) throw new IllegalArgumentException("Invalid rules.");
            COUNTS.forEach(key -> source.add(key, item.get(key)));
            if (item.has("secretDrawMode")) {
                source.add("secretDrawMode", item.get("secretDrawMode"));
                source.getAsJsonObject("optionalNeeds").add("enabled", item.get("optionalNeedsEnabled"));
                source.getAsJsonObject("optionalNeeds").add("chancePercent", item.get("needChancePercent"));
            }
        } else {
            if (category == Category.HOUSES && oldId == null && (!item.has("id") || item.get("id").isJsonPrimitive() && item.get("id").getAsJsonPrimitive().isString() && item.get("id").getAsString().isBlank())) item.addProperty("id", newHouseId());
            if (category == Category.SECRETS || category == Category.GOALS) validateTemplate(item, category);
            if (category == Category.NEEDS && item.has("text") && item.get("text").isJsonPrimitive() && item.get("text").getAsString().contains("${")) throw new IllegalArgumentException("Optional needs use plain text, without template variables.");
            if (!item.has("id") || !item.get("id").isJsonPrimitive() || !item.get("id").getAsJsonPrimitive().isString()) throw new IllegalArgumentException("An ID is required.");
            String id = item.get("id").getAsString();
            if (oldId != null && !oldId.equals(id)) throw new IllegalArgumentException("IDs cannot change.");
            if (oldId == null && ids(content,category).contains(id)) throw new IllegalArgumentException("That ID already exists.");
            if (oldId != null && !ids(content,category).contains(oldId)) throw new IllegalArgumentException("Record no longer exists.");
            registerReferencedResources(content, source, item, category);
            if (category == Category.HOUSES) {
                JsonElement offers = item.remove("resourcesOffered");
                if (offers != null) { if (offers.isJsonArray() && offers.getAsJsonArray().isEmpty()) source.getAsJsonObject("houseOffers").remove(id); else source.getAsJsonObject("houseOffers").add(id, offers); }
                source.getAsJsonObject("houses").add(id, item);
            } else {
                JsonArray replaced = new JsonArray();
                for (JsonElement entry : source.getAsJsonArray(field(category))) if (oldId == null || !entry.getAsJsonObject().get("id").getAsString().equals(oldId)) replaced.add(entry);
                replaced.add(item); source.add(field(category), replaced);
            }
        }
        return CouncilContentJson.decode(new GsonBuilder().disableHtmlEscaping().create().toJson(source).getBytes(StandardCharsets.UTF_8));
    }
    private static void registerReferencedResources(CouncilContent content, JsonObject source, JsonObject item, Category category) {
        Set<String> refs = new HashSet<>();
        for (String key : List.of("resourcesOffered", "resourcesRemoved")) if (item.has(key) && item.get(key).isJsonArray()) for (JsonElement value : item.getAsJsonArray(key)) if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) refs.add(value.getAsString());
        if (category == Category.NEEDS && item.has("resourceId") && item.get("resourceId").isJsonPrimitive() && item.get("resourceId").getAsJsonPrimitive().isString()) refs.add(item.get("resourceId").getAsString());
        Map<String,String> choices = resourceChoices(content);
        for (String id : refs) if (!source.getAsJsonObject("resources").has(id) && choices.containsKey(id)) source.getAsJsonObject("resources").addProperty(id, choices.get(id));
    }
    private static void validateTemplate(JsonObject item, Category category) {
        if (!item.has("text") || !item.get("text").isJsonPrimitive() || !item.get("text").getAsJsonPrimitive().isString()) throw new IllegalArgumentException("Template text is required.");
        String text = item.get("text").getAsString(); int position=0;
        while ((position=text.indexOf("${",position))>=0) {
            int end=text.indexOf('}',position+2); if(end<0) throw new IllegalArgumentException("Unclosed template placeholder.");
            String key=text.substring(position+2,end);
            if(key.matches("number\\.[A-Za-z_][A-Za-z0-9_]*")) {
                if(category!=Category.SECRETS || !item.has("numbers") || !item.get("numbers").isJsonObject() || !item.getAsJsonObject("numbers").has(key.substring(7))) throw new IllegalArgumentException("Missing number binding: "+key);
            } else if(!key.equals("house.own") && !key.equals("house.other") && !key.equals("house.title") && !key.equals("other.title") && !key.matches("fact\\.[A-Za-z_][A-Za-z0-9_]*(?:\\.[A-Za-z_][A-Za-z0-9_]*)*")) throw new IllegalArgumentException("Unsupported template placeholder: "+key);
            position=end+1;
        }
    }
    public static CouncilContent delete(CouncilContent content, Category category, String id) throws IOException {
        if(category==Category.KNOWLEDGE) throw new IllegalArgumentException("Rules cannot be deleted.");
        if(!ids(content,category).contains(id)) throw new IllegalArgumentException("Record no longer exists.");
        if(category==Category.HOUSES && (content.secrets().stream().anyMatch(s->s.applicableHouseIds().contains(id)) || content.goals().stream().anyMatch(g->g.applicableHouseIds().contains(id)) || content.drawRules().needs().stream().anyMatch(n->n.applicableHouseIds().contains(id)))) throw new IllegalArgumentException("This House is referenced by a secret, goal or optional need.");
        JsonObject source=root(content);
        if(category==Category.HOUSES) { source.getAsJsonObject("houses").remove(id); source.getAsJsonObject("houseOffers").remove(id); }
        else { JsonArray out=new JsonArray(); for(JsonElement item:source.getAsJsonArray(field(category))) if(!item.getAsJsonObject().get("id").getAsString().equals(id)) out.add(item); source.add(field(category),out); }
        return CouncilContentJson.decode(source.toString().getBytes(StandardCharsets.UTF_8));
    }
}
