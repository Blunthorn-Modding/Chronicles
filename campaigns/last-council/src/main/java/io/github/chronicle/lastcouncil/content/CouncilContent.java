package io.github.chronicle.lastcouncil.content;

import io.github.chronicle.lastcouncil.house.HouseDefinition;
import io.github.chronicle.core.lore.WeightedDraw;
import io.github.chronicle.core.lore.NumberRange;
import java.util.*;
import java.util.regex.Pattern;

/** Reusable public definitions and private template pools, never committed cast state. */
public record CouncilContent(Map<String, HouseDefinition> houses, List<SecretTemplate> secrets,
                             List<GoalTemplate> goals, int secretsPerHouse, int goalsPerHouse,
                             int knowledgeChancePercent, DrawRules drawRules) {
    public static final int MAX_TEXT = 4096;
    static final int MAX_HOUSES = 32;
    static final int MAX_RESOURCES = 256;
    static final int MAX_NEED_TAGS = 256;
    private static final Pattern RESOURCE_ID = Pattern.compile("[A-Za-z0-9_][A-Za-z0-9_.:/-]*");
    private static final Pattern FACT_KEY = Pattern.compile("fact\\.[A-Za-z_][A-Za-z0-9_]*(?:\\.[A-Za-z_][A-Za-z0-9_]*)*");

    public CouncilContent(Map<String, HouseDefinition> houses, List<SecretTemplate> secrets,
                          List<GoalTemplate> goals, int secretsPerHouse, int goalsPerHouse,
                          int knowledgeChancePercent) {
        this(houses, secrets, goals, secretsPerHouse, goalsPerHouse, knowledgeChancePercent, DrawRules.legacy());
    }

    public CouncilContent {
        Objects.requireNonNull(houses); Objects.requireNonNull(secrets); Objects.requireNonNull(goals);
        Objects.requireNonNull(drawRules, "draw rules");
        if (houses.size() > MAX_HOUSES || secrets.size() > 256 || goals.size() > 256 || secretsPerHouse < 0 || secretsPerHouse > 4 || goalsPerHouse < 0 || goalsPerHouse > 4 || knowledgeChancePercent < 0 || knowledgeChancePercent > 100) throw new IllegalArgumentException("content exceeds bounds");
        houses.forEach((id, house) -> { if (house == null || !house.id().equals(id)) throw new IllegalArgumentException("house key mismatch"); });
        houses = Map.copyOf(houses); secrets = List.copyOf(secrets); goals = List.copyOf(goals);
        var ids = new HashSet<String>();
        for (SecretTemplate item : secrets) {
            if (!ids.add(item.id())) throw new IllegalArgumentException("duplicate secret ID");
            checkScope(item.applicableHouseIds(), houses);
            checkResourceReferences(item.resourcesOffered(), drawRules.resources());
            checkResourceReferences(item.resourcesRemoved(), drawRules.resources());
        }
        for (SecretTemplate secret : secrets) {
            if (secret.incompatibleSecretIds().contains(secret.id()) || !ids.containsAll(secret.incompatibleSecretIds())) {
                throw new IllegalArgumentException("incompatible secret IDs must reference other defined secrets");
            }
        }
        ids.clear();
        for (GoalTemplate item : goals) { if (!ids.add(item.id())) throw new IllegalArgumentException("duplicate goal ID"); checkScope(item.applicableHouseIds(), houses); }
        if (!houses.keySet().containsAll(drawRules.houseOffers().keySet())) {
            throw new IllegalArgumentException("resource offers reference an unknown House");
        }
        for (OptionalNeeds.NeedTemplate need : drawRules.needs()) {
            checkScope(need.applicableHouseIds(), houses);
        }
    }

    public enum SecretDrawMode { MIXED, HOUSE_AND_GENERAL }

    public enum SecretKind { UNCLASSIFIED, HOUSE, GENERAL }

    public int requiredSecretCount() {
        return drawRules.secretDrawMode() == SecretDrawMode.HOUSE_AND_GENERAL ? 2 : secretsPerHouse;
    }

    public record DrawRules(SecretDrawMode secretDrawMode, OptionalNeeds.Settings optionalNeeds,
                            Map<String, String> resources, Map<String, Set<String>> houseOffers,
                            List<OptionalNeeds.NeedTemplate> needs) {
        private static final DrawRules LEGACY = new DrawRules(SecretDrawMode.MIXED,
                new OptionalNeeds.Settings(false, 50), Map.of(), Map.of(), List.of());

        public static DrawRules legacy() {
            return LEGACY;
        }

        public DrawRules {
            Objects.requireNonNull(secretDrawMode, "secret draw mode");
            Objects.requireNonNull(optionalNeeds, "optional need settings");
            resources = Map.copyOf(resources);
            if (resources.size() > MAX_RESOURCES) throw new IllegalArgumentException("too many resources");
            resources.forEach((id, label) -> {
                checkResourceId(id);
                text(label);
                if (label.isBlank() || label.codePointCount(0, label.length()) > 80
                        || label.codePoints().anyMatch(Character::isISOControl)) {
                    throw new IllegalArgumentException("invalid resource label");
                }
            });
            houseOffers = copyOffers(houseOffers);
            for (Set<String> offers : houseOffers.values()) checkResourceReferences(offers, resources);
            needs = List.copyOf(needs);
            new OptionalNeeds(needs);
            for (OptionalNeeds.NeedTemplate need : needs) {
                checkResourceReferences(Set.of(need.resourceId()), resources);
                if (need.incompatibilityTags().size() > MAX_NEED_TAGS) {
                    throw new IllegalArgumentException("too many need incompatibility tags");
                }
            }
        }
    }

    private static void checkScope(Set<String> ids, Map<String, HouseDefinition> houses) {
        if (ids.isEmpty() || !houses.keySet().containsAll(ids)) throw new IllegalArgumentException("invalid house scope");
    }

    private static void checkResourceReferences(Set<String> ids, Map<String, String> resources) {
        if (!resources.keySet().containsAll(ids)) throw new IllegalArgumentException("unknown resource ID");
    }

    static void checkResourceId(String id) {
        if (id == null || id.length() > 128 || !RESOURCE_ID.matcher(id).matches()) {
            throw new IllegalArgumentException("invalid resource ID");
        }
    }

    static Set<String> copyResources(Set<String> resources) {
        if (resources.size() > MAX_RESOURCES) throw new IllegalArgumentException("too many referenced resources");
        resources.forEach(CouncilContent::checkResourceId);
        return Set.copyOf(resources);
    }

    static Map<String, Set<String>> copyOffers(Map<String, Set<String>> source) {
        if (source.size() > MAX_HOUSES) throw new IllegalArgumentException("too many Houses with offers");
        Map<String, Set<String>> copy = new HashMap<>();
        source.forEach((house, offered) -> copy.put(house, copyResources(offered)));
        return Map.copyOf(copy);
    }

    static void text(String value) {
        Objects.requireNonNull(value);
        if (value.codePointCount(0, value.length()) > MAX_TEXT || value.codePoints().anyMatch(c -> c == 0xA7 || (Character.isISOControl(c) && c != '\n' && c != '\t'))) throw new IllegalArgumentException("invalid template text");
    }
    public record SecretTemplate(String id, int weight, String text, Map<String,String> facts,
                                 Map<String,NumberRange> numbers, Set<String> applicableHouseIds, SecretKind kind,
                                 OptionalNeeds.Rule needRule, Set<String> resourcesOffered, Set<String> resourcesRemoved,
                                 Set<String> incompatibleSecretIds) {
        private static final OptionalNeeds.Rule LEGACY_NEED_RULE =
                new OptionalNeeds.Rule(OptionalNeeds.Severity.NONE, Set.of());

        public SecretTemplate(String id, int weight, String text, Map<String,String> facts, Set<String> applicableHouseIds) {
            this(id, weight, text, facts, Map.of(), applicableHouseIds);
        }

        public SecretTemplate(String id, int weight, String text, Map<String,String> facts,
                              Map<String,NumberRange> numbers, Set<String> applicableHouseIds) {
            this(id, weight, text, facts, numbers, applicableHouseIds, SecretKind.UNCLASSIFIED,
                    LEGACY_NEED_RULE, Set.of(), Set.of());
        }

        public SecretTemplate(String id, int weight, String text, Map<String,String> facts,
                              Map<String,NumberRange> numbers, Set<String> applicableHouseIds, SecretKind kind,
                              OptionalNeeds.Rule needRule, Set<String> resourcesOffered, Set<String> resourcesRemoved) {
            this(id, weight, text, facts, numbers, applicableHouseIds, kind, needRule,
                    resourcesOffered, resourcesRemoved, Set.of());
        }

        public SecretTemplate {
            new WeightedDraw.Entry<>(id, weight, text); CouncilContent.text(text);
            Objects.requireNonNull(facts); Objects.requireNonNull(numbers); Objects.requireNonNull(applicableHouseIds);
            if (facts.size() > 128 || (!numbers.isEmpty() && facts.size() + numbers.size() > 124) || applicableHouseIds.size() > 32) throw new IllegalArgumentException("template exceeds bounds");
            facts.forEach((key,value) -> { if (key == null || !FACT_KEY.matcher(key).matches()) throw new IllegalArgumentException("invalid fact key"); CouncilContent.text(value); });
            numbers.forEach((key,value) -> { if (key == null || (key.length() > 64 || !key.matches("[A-Za-z_][A-Za-z0-9_]*")) || value == null) throw new IllegalArgumentException("invalid number binding"); });
            facts = Map.copyOf(facts); numbers = Map.copyOf(numbers); applicableHouseIds = Set.copyOf(applicableHouseIds);
            Objects.requireNonNull(kind, "secret kind");
            Objects.requireNonNull(needRule, "secret need rule");
            if (needRule.incompatibleTags().size() > MAX_NEED_TAGS) {
                throw new IllegalArgumentException("too many secret incompatibility tags");
            }
            resourcesOffered = copyResources(resourcesOffered);
            resourcesRemoved = copyResources(resourcesRemoved);
            incompatibleSecretIds = Set.copyOf(incompatibleSecretIds);
            if (incompatibleSecretIds.size() >= WeightedDraw.MAX_ENTRIES
                    || incompatibleSecretIds.stream().anyMatch(String::isBlank)) {
                throw new IllegalArgumentException("invalid incompatible secret IDs");
            }
        }

        boolean hasDrawMetadata() {
            return kind != SecretKind.UNCLASSIFIED || !needRule.equals(LEGACY_NEED_RULE)
                    || !resourcesOffered.isEmpty() || !resourcesRemoved.isEmpty() || !incompatibleSecretIds.isEmpty();
        }
    }
    public record GoalEligibility(boolean requiresOwnCandidate, boolean requiresOtherCandidate, int minimumHouses) {
        private static final GoalEligibility LEGACY = new GoalEligibility(false, false, 1);

        public static GoalEligibility legacy() {
            return LEGACY;
        }

        public GoalEligibility {
            if (minimumHouses < 1 || minimumHouses > MAX_HOUSES) {
                throw new IllegalArgumentException("goal minimum Houses outside bounds");
            }
        }
    }

    public record GoalTemplate(String id, int weight, String text, Set<String> applicableHouseIds,
                               GoalEligibility eligibility) {
        public GoalTemplate(String id, int weight, String text, Set<String> applicableHouseIds) {
            this(id, weight, text, applicableHouseIds, GoalEligibility.legacy());
        }

        public GoalTemplate {
            new WeightedDraw.Entry<>(id, weight, text); CouncilContent.text(text);
            Objects.requireNonNull(applicableHouseIds);
            Objects.requireNonNull(eligibility, "goal eligibility");
            if (applicableHouseIds.size() > 32) throw new IllegalArgumentException("template exceeds bounds");
            applicableHouseIds = Set.copyOf(applicableHouseIds);
        }
    }
}
