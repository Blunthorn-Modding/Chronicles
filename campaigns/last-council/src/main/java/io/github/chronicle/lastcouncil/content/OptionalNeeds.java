package io.github.chronicle.lastcouncil.content;

import io.github.chronicle.core.lore.WeightedDraw;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.regex.Pattern;

/** Selects fictional pressures after a cast's private facts and goals have been chosen. */
public final class OptionalNeeds {
    private static final int MAX_HOUSES = 32;
    private static final int MAX_ID_LENGTH = 128;
    private static final Pattern HOUSE_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_][A-Za-z0-9_.:/-]*");

    public enum Severity {
        NONE, LIGHT, MEDIUM, SEVERE
    }

    public record Settings(boolean enabled, int chancePercent) {
        public Settings {
            if (chancePercent < 0 || chancePercent > 100) {
                throw new IllegalArgumentException("optional need chance must be between 0 and 100");
            }
        }
    }

    /** A cap and blocking tags from one selected secret. */
    public record Rule(Severity maximumExtraNeed, Set<String> incompatibleTags) {
        public Rule {
            Objects.requireNonNull(maximumExtraNeed, "maximum extra need");
            incompatibleTags = checkedIds(incompatibleTags, ID, "secret incompatibility tag");
        }
    }

    public record NeedTemplate(String id, int weight, String text, Severity severity, String resourceId,
                               Set<String> applicableHouseIds, Set<String> incompatibilityTags) {
        public NeedTemplate {
            checkId(id, ID, "need template ID");
            if (weight < 1 || weight > WeightedDraw.MAX_WEIGHT) {
                throw new IllegalArgumentException("need template weight outside bounds");
            }
            CouncilContent.text(text);
            if (text.isBlank()) {
                throw new IllegalArgumentException("need template text is required");
            }
            Objects.requireNonNull(severity, "need severity");
            if (severity == Severity.NONE) {
                throw new IllegalArgumentException("need template severity must be Light, Medium or Severe");
            }
            checkId(resourceId, ID, "need resource ID");
            Objects.requireNonNull(applicableHouseIds, "applicable house IDs");
            if (applicableHouseIds.isEmpty() || applicableHouseIds.size() > MAX_HOUSES) {
                throw new IllegalArgumentException("need template house scope outside bounds");
            }
            applicableHouseIds = checkedIds(applicableHouseIds, HOUSE_ID, "applicable house ID");
            incompatibilityTags = checkedIds(incompatibilityTags, ID, "need incompatibility tag");
        }
    }

    private final List<NeedTemplate> templates;

    public OptionalNeeds(List<NeedTemplate> templates) {
        Objects.requireNonNull(templates, "need templates");
        if (templates.size() > WeightedDraw.MAX_ENTRIES) {
            throw new IllegalArgumentException("too many need templates");
        }
        this.templates = List.copyOf(templates);
        var ids = new HashSet<String>();
        for (NeedTemplate template : this.templates) {
            if (!ids.add(template.id())) {
                throw new IllegalArgumentException("duplicate need template ID: " + template.id());
            }
        }
    }

    /**
     * Selects at most one need for a participating House using a seed dedicated to this draw.
     * Supply one rule per selected secret, using a NONE rule for a secret without opt-in metadata.
     * Effective offers contain only participating Houses' resources after their chosen private facts
     * have been applied. The map may omit Houses with no offers. No offer is reserved or consumed.
     */
    public Optional<NeedTemplate> select(String consumerHouseId, List<Rule> selectedRules,
                                         Map<String, Set<String>> effectiveOffers, Set<String> goalBlockedTags,
                                         Settings settings, long seed) {
        checkId(consumerHouseId, HOUSE_ID, "consumer house ID");
        var rules = List.copyOf(selectedRules);
        var blockedTags = new HashSet<>(checkedIds(goalBlockedTags, ID, "goal incompatibility tag"));
        var offeredResources = collectOtherOffers(consumerHouseId, effectiveOffers);
        Objects.requireNonNull(settings, "optional need settings");
        if (!settings.enabled() || settings.chancePercent() == 0 || rules.isEmpty()) {
            return Optional.empty();
        }

        Severity cap = Severity.SEVERE;
        for (Rule rule : rules) {
            if (rule.maximumExtraNeed().compareTo(cap) < 0) {
                cap = rule.maximumExtraNeed();
            }
            blockedTags.addAll(rule.incompatibleTags());
        }
        if (cap == Severity.NONE) {
            return Optional.empty();
        }

        Severity maximum = cap;
        var candidates = templates.stream()
                .filter(template -> template.applicableHouseIds().contains(consumerHouseId))
                .filter(template -> template.severity().compareTo(maximum) <= 0)
                .filter(template -> offeredResources.contains(template.resourceId()))
                .filter(template -> Collections.disjoint(template.incompatibilityTags(), blockedTags))
                .map(template -> new WeightedDraw.Entry<>(template.id(), template.weight(), template))
                .toList();
        var random = new Random(seed);
        if (candidates.isEmpty() || random.nextInt(100) >= settings.chancePercent()) {
            return Optional.empty();
        }
        return Optional.of(WeightedDraw.draw(candidates, 1, random).getFirst().value());
    }

    private static Set<String> collectOtherOffers(String consumerHouseId, Map<String, Set<String>> effectiveOffers) {
        Objects.requireNonNull(effectiveOffers, "effective offers");
        int houseCount = effectiveOffers.size() + (effectiveOffers.containsKey(consumerHouseId) ? 0 : 1);
        if (houseCount > MAX_HOUSES) {
            throw new IllegalArgumentException("too many Houses in optional need selection");
        }
        var resources = new HashSet<String>();
        effectiveOffers.forEach((supplier, offers) -> {
            checkId(supplier, HOUSE_ID, "supplier house ID");
            Set<String> validOffers = checkedIds(offers, ID, "offered resource ID");
            if (!supplier.equals(consumerHouseId)) {
                resources.addAll(validOffers);
            }
        });
        return resources;
    }

    private static Set<String> checkedIds(Set<String> values, Pattern pattern, String field) {
        Objects.requireNonNull(values, field + " set");
        values.forEach(value -> checkId(value, pattern, field));
        return Set.copyOf(values);
    }

    private static void checkId(String value, Pattern pattern, String field) {
        if (value == null || value.length() > MAX_ID_LENGTH || !pattern.matcher(value).matches()) {
            throw new IllegalArgumentException("invalid " + field);
        }
    }
}
