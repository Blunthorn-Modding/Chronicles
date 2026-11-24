package io.github.chronicle.lastcouncil.content;

import com.google.gson.*;
import io.github.chronicle.core.books.BookConfig;
import io.github.chronicle.core.lore.NumberRange;
import io.github.chronicle.lastcouncil.house.HouseDefinition;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.util.*;

/** Strict bounded codec for reusable sample or operator-supplied content. */
public final class CouncilContentJson {
    public static final int MAX_BYTES = 2 * 1024 * 1024;
    private CouncilContentJson() {}
    public static CouncilContent decode(byte[] bytes) throws IOException {
        if (bytes == null || bytes.length == 0 || bytes.length > MAX_BYTES) throw new IOException("content size outside bounds");
        try {
            String text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
            JsonObject root = BookConfig.strictObject(text);
            int schema = integer(root.get("schema"));
            if (schema == 1 || schema == 2) {
                exact(root,"schema","note","houses","secrets","goals","secretsPerHouse","goalsPerHouse","knowledgeChancePercent");
            } else if (schema == 3) {
                exact(root,"schema","note","houses","secrets","goals","secretsPerHouse","goalsPerHouse","knowledgeChancePercent",
                        "secretDrawMode","optionalNeeds","resources","houseOffers","needs");
            } else {
                throw new IllegalArgumentException("unsupported content schema");
            }
            String note = string(root.get("note")); CouncilContent.text(note);
            JsonObject houseObject=object(root.get("houses")); if(houseObject.size()>32)throw new IllegalArgumentException("too many houses");
            Map<String,HouseDefinition> houses=new LinkedHashMap<>();
            for(var entry:houseObject.entrySet()) {
                JsonObject h=object(entry.getValue()); exact(h,"id","title","reputation","description","interests","defaultCandidate");
                var house=new HouseDefinition(string(h.get("id")),string(h.get("title")),string(h.get("reputation")),string(h.get("description")),string(h.get("interests")),bool(h.get("defaultCandidate")));
                houses.put(entry.getKey(),house);
            }
            JsonArray secretArray=array(root.get("secrets")); if(secretArray.size()>256)throw new IllegalArgumentException("too many secrets");
            List<CouncilContent.SecretTemplate> secrets=new ArrayList<>();
            for(JsonElement e:secretArray) {
                JsonObject s=object(e);
                var fields = new HashSet<>(Set.of("id","weight","text","facts","applicableHouseIds"));
                if (schema >= 2 && s.has("numbers")) fields.add("numbers");
                if (schema == 3) fields.addAll(Set.of("kind","maximumExtraNeed","incompatibleNeedTags",
                        "resourcesOffered","resourcesRemoved"));
                if (schema == 3 && s.has("incompatibleSecretIds")) fields.add("incompatibleSecretIds");
                exact(s, fields);
                JsonObject f=object(s.get("facts")); if(f.size()>128)throw new IllegalArgumentException("too many facts");
                Map<String,String> facts=new LinkedHashMap<>(); f.entrySet().forEach(x->facts.put(x.getKey(),string(x.getValue())));
                Map<String,NumberRange> numbers=new LinkedHashMap<>();
                if(s.has("numbers")) { JsonObject n=object(s.get("numbers")); if(n.size()>128)throw new IllegalArgumentException("too many numbers"); for(var x:n.entrySet()) { JsonObject range=object(x.getValue()); exact(range,"min","max"); numbers.put(x.getKey(),new NumberRange(signedInteger(range.get("min")),signedInteger(range.get("max")))); } }
                String id = string(s.get("id"));
                int weight = integer(s.get("weight"));
                String body = string(s.get("text"));
                Set<String> applies = scope(s.get("applicableHouseIds"));
                if (schema == 3) {
                    var rule = new OptionalNeeds.Rule(severity(s.get("maximumExtraNeed")),
                            strings(s.get("incompatibleNeedTags"), CouncilContent.MAX_NEED_TAGS));
                    secrets.add(new CouncilContent.SecretTemplate(id, weight, body, facts, numbers, applies,
                            CouncilContent.SecretKind.valueOf(string(s.get("kind"))), rule,
                            strings(s.get("resourcesOffered"), CouncilContent.MAX_RESOURCES),
                            strings(s.get("resourcesRemoved"), CouncilContent.MAX_RESOURCES),
                            s.has("incompatibleSecretIds") ? strings(s.get("incompatibleSecretIds"), 255) : Set.of()));
                } else {
                    secrets.add(new CouncilContent.SecretTemplate(id, weight, body, facts, numbers, applies));
                }
            }
            JsonArray goalArray=array(root.get("goals")); if(goalArray.size()>256)throw new IllegalArgumentException("too many goals");
            List<CouncilContent.GoalTemplate> goals=new ArrayList<>();
            for (JsonElement e : goalArray) {
                JsonObject g = object(e);
                var eligibility = CouncilContent.GoalEligibility.legacy();
                if (schema == 3 && g.has("eligibility")) {
                    exact(g,"id","weight","text","applicableHouseIds","eligibility");
                    JsonObject rules = object(g.get("eligibility"));
                    exact(rules,"requiresOwnCandidate","requiresOtherCandidate","minimumHouses");
                    eligibility = new CouncilContent.GoalEligibility(bool(rules.get("requiresOwnCandidate")),
                            bool(rules.get("requiresOtherCandidate")), integer(rules.get("minimumHouses")));
                } else {
                    exact(g,"id","weight","text","applicableHouseIds");
                }
                goals.add(new CouncilContent.GoalTemplate(string(g.get("id")), integer(g.get("weight")),
                        string(g.get("text")), scope(g.get("applicableHouseIds")), eligibility));
            }
            return new CouncilContent(houses, secrets, goals, integer(root.get("secretsPerHouse")),
                    integer(root.get("goalsPerHouse")), integer(root.get("knowledgeChancePercent")),
                    schema == 3 ? drawRules(root) : CouncilContent.DrawRules.legacy());
        } catch(CharacterCodingException | RuntimeException e) { throw new IOException("invalid Council content",e); }
    }
    /** Canonical reusable definitions; no live world state is serialized. */
    public static byte[] encode(CouncilContent content) throws IOException {
        Objects.requireNonNull(content);
        // The nonsemantic note stays minimal so a valid near-limit source can still export.
        boolean extended = !content.drawRules().equals(CouncilContent.DrawRules.legacy())
                || content.secrets().stream().anyMatch(CouncilContent.SecretTemplate::hasDrawMetadata)
                || content.goals().stream().anyMatch(g -> !g.eligibility().equals(CouncilContent.GoalEligibility.legacy()));
        JsonObject root=new JsonObject(); root.addProperty("schema",extended ? 3 : 2); root.addProperty("note","");
        JsonObject houses=new JsonObject();
        new TreeMap<>(content.houses()).forEach((id,h)->{ JsonObject o=new JsonObject(); o.addProperty("id",h.id()); o.addProperty("title",h.title()); o.addProperty("reputation",h.reputation()); o.addProperty("description",h.description()); o.addProperty("interests",h.interests()); o.addProperty("defaultCandidate",h.defaultCandidate()); houses.add(id,o); });
        root.add("houses",houses);
        JsonArray secrets=new JsonArray();
        for (var s : content.secrets()) {
            JsonObject o = new JsonObject();
            o.addProperty("id",s.id());
            o.addProperty("weight",s.weight());
            o.addProperty("text",s.text());
            JsonObject facts = new JsonObject();
            new TreeMap<>(s.facts()).forEach(facts::addProperty);
            o.add("facts",facts);
            if (!s.numbers().isEmpty()) {
                JsonObject numbers = new JsonObject();
                new TreeMap<>(s.numbers()).forEach((name, range) -> {
                    JsonObject n = new JsonObject();
                    n.addProperty("min",range.min());
                    n.addProperty("max",range.max());
                    numbers.add(name,n);
                });
                o.add("numbers",numbers);
            }
            o.add("applicableHouseIds",sorted(s.applicableHouseIds()));
            if (extended) {
                o.addProperty("kind",s.kind().name());
                o.addProperty("maximumExtraNeed",s.needRule().maximumExtraNeed().name());
                o.add("incompatibleNeedTags",sorted(s.needRule().incompatibleTags()));
                o.add("resourcesOffered",sorted(s.resourcesOffered()));
                o.add("resourcesRemoved",sorted(s.resourcesRemoved()));
                if (!s.incompatibleSecretIds().isEmpty()) {
                    o.add("incompatibleSecretIds", sorted(s.incompatibleSecretIds()));
                }
            }
            secrets.add(o);
        }
        root.add("secrets",secrets);
        JsonArray goals=new JsonArray();
        for (var g : content.goals()) {
            JsonObject o = new JsonObject();
            o.addProperty("id",g.id());
            o.addProperty("weight",g.weight());
            o.addProperty("text",g.text());
            o.add("applicableHouseIds",sorted(g.applicableHouseIds()));
            if (!g.eligibility().equals(CouncilContent.GoalEligibility.legacy())) {
                JsonObject rules = new JsonObject();
                rules.addProperty("requiresOwnCandidate", g.eligibility().requiresOwnCandidate());
                rules.addProperty("requiresOtherCandidate", g.eligibility().requiresOtherCandidate());
                rules.addProperty("minimumHouses", g.eligibility().minimumHouses());
                o.add("eligibility", rules);
            }
            goals.add(o);
        }
        root.add("goals",goals); root.addProperty("secretsPerHouse",content.secretsPerHouse()); root.addProperty("goalsPerHouse",content.goalsPerHouse()); root.addProperty("knowledgeChancePercent",content.knowledgeChancePercent());
        if (extended) addDrawRules(root, content.drawRules());
        byte[] bytes=new GsonBuilder().disableHtmlEscaping().create().toJson(root).getBytes(StandardCharsets.UTF_8);
        if(!decode(bytes).equals(content))throw new IOException("House definitions did not round-trip unchanged");
        return bytes;
    }
    private static CouncilContent.DrawRules drawRules(JsonObject root) {
        var mode = CouncilContent.SecretDrawMode.valueOf(string(root.get("secretDrawMode")));
        JsonObject settings = object(root.get("optionalNeeds"));
        if (settings.has("chancePercent")) {
            // The dev.21 source format saved a separate roll. Accept it on import and apply current rules.
            exact(settings, "enabled", "chancePercent");
            if (integer(settings.get("chancePercent")) > 100) {
                throw new IllegalArgumentException("invalid legacy optional need chance");
            }
        } else {
            exact(settings, "enabled");
        }
        var policy = new OptionalNeeds.Settings(bool(settings.get("enabled")));
        var resourceEntries = object(root.get("resources"));
        if (resourceEntries.size() > CouncilContent.MAX_RESOURCES) throw new IllegalArgumentException("too many resources");
        Map<String, String> resources = new LinkedHashMap<>();
        resourceEntries.entrySet().forEach(e -> resources.put(e.getKey(), string(e.getValue())));
        var offers = object(root.get("houseOffers"));
        if (offers.size() > CouncilContent.MAX_HOUSES) throw new IllegalArgumentException("too many Houses with offers");
        Map<String, Set<String>> houseOffers = new LinkedHashMap<>();
        offers.entrySet().forEach(e -> houseOffers.put(e.getKey(), strings(e.getValue(), CouncilContent.MAX_RESOURCES)));
        JsonArray needEntries = array(root.get("needs"));
        if (needEntries.size() > 256) throw new IllegalArgumentException("too many need templates");
        List<OptionalNeeds.NeedTemplate> needs = new ArrayList<>();
        for (JsonElement element : needEntries) {
            JsonObject need = object(element);
            exact(need,"id","weight","text","severity","resourceId","applicableHouseIds","incompatibilityTags");
            needs.add(new OptionalNeeds.NeedTemplate(string(need.get("id")), integer(need.get("weight")),
                    string(need.get("text")), severity(need.get("severity")), string(need.get("resourceId")),
                    scope(need.get("applicableHouseIds")), strings(need.get("incompatibilityTags"), CouncilContent.MAX_NEED_TAGS)));
        }
        return new CouncilContent.DrawRules(mode, policy, resources, houseOffers, needs);
    }

    private static void addDrawRules(JsonObject root, CouncilContent.DrawRules rules) {
        root.addProperty("secretDrawMode", rules.secretDrawMode().name());
        JsonObject settings = new JsonObject();
        settings.addProperty("enabled", rules.optionalNeeds().enabled());
        root.add("optionalNeeds", settings);
        JsonObject resources = new JsonObject();
        new TreeMap<>(rules.resources()).forEach(resources::addProperty);
        root.add("resources", resources);
        JsonObject houseOffers = new JsonObject();
        new TreeMap<>(rules.houseOffers()).forEach((id, offered) -> houseOffers.add(id, sorted(offered)));
        root.add("houseOffers", houseOffers);
        JsonArray needs = new JsonArray();
        for (OptionalNeeds.NeedTemplate need : rules.needs()) {
            JsonObject o = new JsonObject();
            o.addProperty("id", need.id());
            o.addProperty("weight", need.weight());
            o.addProperty("text", need.text());
            o.addProperty("severity", need.severity().name());
            o.addProperty("resourceId", need.resourceId());
            o.add("applicableHouseIds", sorted(need.applicableHouseIds()));
            o.add("incompatibilityTags", sorted(need.incompatibilityTags()));
            needs.add(o);
        }
        root.add("needs", needs);
    }

    private static OptionalNeeds.Severity severity(JsonElement e) {
        return OptionalNeeds.Severity.valueOf(string(e));
    }

    private static JsonArray sorted(Set<String> values) { JsonArray result=new JsonArray(); new TreeSet<>(values).forEach(result::add); return result; }
    private static Set<String> scope(JsonElement e) { return strings(e, CouncilContent.MAX_HOUSES); }
    private static Set<String> strings(JsonElement e, int max) {
        JsonArray array = array(e);
        if (array.size() > max) throw new IllegalArgumentException("too many strings");
        Set<String> result = new LinkedHashSet<>();
        for (JsonElement item : array) {
            if (!result.add(string(item))) throw new IllegalArgumentException("duplicate string");
        }
        return result;
    }
    private static JsonObject object(JsonElement e) { if(e==null||!e.isJsonObject())throw new IllegalArgumentException("expected object"); return e.getAsJsonObject(); }
    private static JsonArray array(JsonElement e) { if(e==null||!e.isJsonArray())throw new IllegalArgumentException("expected array"); return e.getAsJsonArray(); }
    private static String string(JsonElement e) { if(e==null||!e.isJsonPrimitive()||!e.getAsJsonPrimitive().isString())throw new IllegalArgumentException("expected string"); return e.getAsString(); }
    private static boolean bool(JsonElement e) { if(e==null||!e.isJsonPrimitive()||!e.getAsJsonPrimitive().isBoolean())throw new IllegalArgumentException("expected boolean"); return e.getAsBoolean(); }
    private static int integer(JsonElement e) { if(e==null||!e.isJsonPrimitive()||!e.getAsJsonPrimitive().isNumber()||!e.getAsString().matches("0|[1-9][0-9]*"))throw new IllegalArgumentException("expected integer"); return Integer.parseInt(e.getAsString()); }
    private static int signedInteger(JsonElement e) { if(e==null||!e.isJsonPrimitive()||!e.getAsJsonPrimitive().isNumber()||!e.getAsString().matches("0|-?[1-9][0-9]*"))throw new IllegalArgumentException("expected integer"); return Integer.parseInt(e.getAsString()); }
    private static void exact(JsonObject o,String... fields) { exact(o, Set.of(fields)); }
    private static void exact(JsonObject o, Set<String> fields) { if(!o.keySet().equals(fields))throw new IllegalArgumentException("incorrect fields"); }
}
