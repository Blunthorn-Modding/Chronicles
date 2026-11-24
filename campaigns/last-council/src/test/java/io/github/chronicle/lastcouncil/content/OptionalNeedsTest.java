package io.github.chronicle.lastcouncil.content;

import io.github.chronicle.core.lore.WeightedDraw;
import io.github.chronicle.lastcouncil.content.OptionalNeeds.NeedTemplate;
import io.github.chronicle.lastcouncil.content.OptionalNeeds.Rule;
import io.github.chronicle.lastcouncil.content.OptionalNeeds.Settings;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;

import static io.github.chronicle.lastcouncil.content.OptionalNeeds.Severity.LIGHT;
import static io.github.chronicle.lastcouncil.content.OptionalNeeds.Severity.MEDIUM;
import static io.github.chronicle.lastcouncil.content.OptionalNeeds.Severity.NONE;
import static io.github.chronicle.lastcouncil.content.OptionalNeeds.Severity.SEVERE;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OptionalNeedsTest {
    private static final String CONSUMER = "council:consumer";
    private static final String SUPPLIER = "council:supplier";
    private static final String OTHER_HOUSE = "council:other";
    private static final Settings ENABLED = new Settings(true);
    private static final Rule ALLOW_SEVERE = new Rule(SEVERE, Set.of());
    private static final Map<String, Set<String>> GRAIN_OFFER = Map.of(SUPPLIER, Set.of("grain"));
    private static final NeedTemplate LIGHT_NEED = new NeedTemplate("grain", 1, "Winter grain is needed.",
            LIGHT, "grain", Set.of(CONSUMER), Set.of());

    @Test
    void strictestSecretCapAllowsItsSeverityAndExcludesHigherSeverities() {
        var medium = new NeedTemplate("medium", 7, "The grain stores are failing.",
                MEDIUM, "grain", Set.of(CONSUMER), Set.of());
        var severe = new NeedTemplate("severe", 20, "Winter food contracts were cancelled.",
                SEVERE, "grain", Set.of(CONSUMER), Set.of());
        var lightCap = new Rule(LIGHT, Set.of());
        var mediumCap = new Rule(MEDIUM, Set.of());

        assertTrue(select(List.of(medium, severe), List.of(ALLOW_SEVERE, lightCap)).isEmpty());
        assertEquals(Optional.of(LIGHT_NEED),
                select(List.of(medium, LIGHT_NEED, severe), List.of(lightCap, ALLOW_SEVERE)));
        assertEquals(Optional.of(medium), select(List.of(severe, medium), List.of(ALLOW_SEVERE, mediumCap)));
        assertEquals(Optional.of(severe), select(List.of(severe), List.of(ALLOW_SEVERE, ALLOW_SEVERE)));
    }

    @Test
    void noneCapOrMissingRulesDoesNotAddANeed() {
        assertTrue(select(List.of(LIGHT_NEED), List.of(ALLOW_SEVERE, new Rule(NONE, Set.of()))).isEmpty());
        assertTrue(select(List.of(LIGHT_NEED), List.of()).isEmpty());
    }

    @Test
    void anotherParticipantMustActuallyOfferTheResource() {
        var selector = new OptionalNeeds(List.of(LIGHT_NEED));
        var rules = List.of(ALLOW_SEVERE);

        assertTrue(selector.select(CONSUMER, rules, Map.of(), Set.of(), ENABLED, 23).isEmpty());
        assertTrue(selector.select(CONSUMER, rules, Map.of(SUPPLIER, Set.of()), Set.of(), ENABLED, 23).isEmpty());
        assertTrue(selector.select(CONSUMER, rules, Map.of(SUPPLIER, Set.of("timber")), Set.of(), ENABLED, 23).isEmpty());
        assertTrue(selector.select(CONSUMER, rules, Map.of(CONSUMER, Set.of("grain")), Set.of(), ENABLED, 23).isEmpty());
        assertEquals(Optional.of(LIGHT_NEED), selector.select(CONSUMER, rules, GRAIN_OFFER, Set.of(), ENABLED, 23));
    }

    @Test
    void templateMustApplyToTheConsumer() {
        var otherHouseOnly = new NeedTemplate("other-house-grain", 1, "Grain supplies are low.",
                LIGHT, "grain", Set.of(OTHER_HOUSE), Set.of());

        assertTrue(select(List.of(otherHouseOnly), List.of(ALLOW_SEVERE)).isEmpty());
        var selector = new OptionalNeeds(List.of(otherHouseOnly));
        assertEquals(Optional.of(otherHouseOnly),
                selector.select(OTHER_HOUSE, List.of(ALLOW_SEVERE), GRAIN_OFFER, Set.of(), ENABLED, 23));
    }

    @Test
    void tagsFromEachSecretAndGoalContextCanBlockACompatibleNeed() {
        var rules = List.of(new Rule(SEVERE, Set.of("stock-secured")), new Rule(MEDIUM, Set.of("grain-exempt")));
        var goalTags = Set.of("conflicting-policy");
        var blockedNeeds = List.of(
                taggedNeed("stock-secured"),
                taggedNeed("grain-exempt"),
                taggedNeed("conflicting-policy"));

        for (NeedTemplate blockedNeed : blockedNeeds) {
            var selector = new OptionalNeeds(List.of(blockedNeed));
            assertTrue(selector.select(CONSUMER, rules, GRAIN_OFFER, goalTags, ENABLED, 23).isEmpty());
            assertEquals(Optional.of(blockedNeed),
                    selector.select(CONSUMER, List.of(ALLOW_SEVERE), GRAIN_OFFER, Set.of(), ENABLED, 23));
        }
        var selector = new OptionalNeeds(List.of(blockedNeeds.get(0), LIGHT_NEED));
        assertEquals(Optional.of(LIGHT_NEED), selector.select(CONSUMER, rules, GRAIN_OFFER, goalTags, ENABLED, 23));
    }

    @Test
    void issuesOneNeedForEveryEligibleSeedUsingAllThreeSecretLimits() {
        var medium = new NeedTemplate("medium", 7, "Medium grain need.",
                MEDIUM, "grain", Set.of(CONSUMER), Set.of());
        var severe = new NeedTemplate("severe", 1_000_000, "Severe grain need.",
                SEVERE, "grain", Set.of(CONSUMER), Set.of());
        var selector = new OptionalNeeds(List.of(LIGHT_NEED, medium, severe));
        var rules = List.of(ALLOW_SEVERE, new Rule(MEDIUM, Set.of()), ALLOW_SEVERE);
        var drawn = new HashSet<NeedTemplate>();
        for (long seed = 0; seed < 128; seed++) {
            drawn.add(selector.select(CONSUMER, rules, GRAIN_OFFER, Set.of(), ENABLED, seed).orElseThrow());
        }
        assertEquals(Set.of(LIGHT_NEED, medium), drawn);
        assertTrue(selector.select(CONSUMER, rules, GRAIN_OFFER, Set.of(), new Settings(false), 23).isEmpty());
        assertTrue(selector.select(CONSUMER, List.of(rules.getFirst(), rules.get(1), new Rule(NONE, Set.of())),
                GRAIN_OFFER, Set.of(), ENABLED, 23).isEmpty());
    }

    @Test
    void selectionIsIndependentOfInputIterationOrder() {
        var timber = new NeedTemplate("timber", 7, "Shipbuilders need timber.",
                MEDIUM, "timber", Set.of(CONSUMER), Set.of());
        var first = new OptionalNeeds(List.of(timber, LIGHT_NEED));
        var second = new OptionalNeeds(List.of(LIGHT_NEED, timber));
        var offers = new LinkedHashMap<String, Set<String>>();
        offers.put(SUPPLIER, Set.of("grain"));
        offers.put(OTHER_HOUSE, Set.of("timber"));
        var reversedOffers = new LinkedHashMap<String, Set<String>>();
        reversedOffers.put(OTHER_HOUSE, Set.of("timber"));
        reversedOffers.put(SUPPLIER, Set.of("grain"));
        var mediumCap = new Rule(MEDIUM, Set.of("blocked"));

        for (long seed = 0; seed < 100; seed++) {
            assertEquals(first.select(CONSUMER, List.of(ALLOW_SEVERE, mediumCap), offers, Set.of(), ENABLED, seed),
                    second.select(CONSUMER, List.of(mediumCap, ALLOW_SEVERE), reversedOffers, Set.of(), ENABLED, seed));
        }
    }

    @Test
    void emptyPoolReturnsNoNeed() {
        assertTrue(select(List.of(), List.of(ALLOW_SEVERE)).isEmpty());
    }

    @Test
    void copiesTemplateInputsAndDoesNotReserveOffers() {
        var houseIds = new HashSet<>(Set.of(CONSUMER, OTHER_HOUSE));
        var templateTags = new HashSet<>(Set.of("grain"));
        var ruleTags = new HashSet<>(Set.of("timber"));
        var template = new NeedTemplate("grain", 1, "Winter grain is needed.", LIGHT, "grain", houseIds, templateTags);
        var rule = new Rule(SEVERE, ruleTags);
        var templates = new ArrayList<>(List.of(template));
        var selector = new OptionalNeeds(templates);

        houseIds.clear();
        templateTags.clear();
        ruleTags.add("grain");
        templates.clear();
        assertEquals(Set.of(CONSUMER, OTHER_HOUSE), template.applicableHouseIds());
        assertEquals(Set.of("grain"), template.incompatibilityTags());
        assertEquals(Set.of("timber"), rule.incompatibleTags());
        assertThrows(UnsupportedOperationException.class, () -> template.applicableHouseIds().clear());

        var rules = new ArrayList<>(List.of(rule));
        var offers = new LinkedHashMap<String, Set<String>>();
        offers.put(SUPPLIER, new HashSet<>(Set.of("grain")));
        var goalTags = new HashSet<>(Set.of("shipbuilding"));
        assertEquals(Optional.of(template), selector.select(CONSUMER, rules, offers, goalTags, ENABLED, 23));
        assertEquals(Optional.of(template), selector.select(OTHER_HOUSE, rules, offers, goalTags, ENABLED, 23));
        assertEquals(GRAIN_OFFER, offers);
        assertEquals(List.of(rule), rules);
        assertEquals(Set.of("shipbuilding"), goalTags);
    }

    @Test
    void duplicateTemplateIdsFailEvenIfTheTemplateWouldBeIneligible() {
        var duplicate = new NeedTemplate(LIGHT_NEED.id(), 1, "No timber available.", LIGHT, "timber",
                Set.of(OTHER_HOUSE), Set.of());
        assertThrows(IllegalArgumentException.class, () -> new OptionalNeeds(List.of(LIGHT_NEED, duplicate)));
    }

    @Test
    void malformedTemplatesAndPoolsFailWithBounds() {
        assertThrows(IllegalArgumentException.class, () -> new NeedTemplate("x".repeat(129), 1, "Need", LIGHT,
                "grain", Set.of(CONSUMER), Set.of()));
        assertThrows(IllegalArgumentException.class, () -> new NeedTemplate("grain", 0, "Need", LIGHT,
                "grain", Set.of(CONSUMER), Set.of()));
        assertThrows(IllegalArgumentException.class, () -> new NeedTemplate("grain", WeightedDraw.MAX_WEIGHT + 1,
                "Need", LIGHT, "grain", Set.of(CONSUMER), Set.of()));
        assertThrows(IllegalArgumentException.class, () -> new NeedTemplate("grain", 1, "Need", NONE,
                "grain", Set.of(CONSUMER), Set.of()));
        assertThrows(IllegalArgumentException.class, () -> new NeedTemplate("grain", 1, "Need", LIGHT,
                "not an id", Set.of(CONSUMER), Set.of()));
        assertThrows(IllegalArgumentException.class, () -> new NeedTemplate("grain", 1, "Need", LIGHT,
                "grain", Set.of(), Set.of()));
        assertThrows(IllegalArgumentException.class, () -> new NeedTemplate("grain", 1, "Need", LIGHT,
                "grain", Set.of("invalid-house-id"), Set.of()));
        assertThrows(IllegalArgumentException.class, () -> new NeedTemplate("grain", 1, "  ", LIGHT,
                "grain", Set.of(CONSUMER), Set.of()));
        assertThrows(IllegalArgumentException.class, () -> new NeedTemplate("grain", 1,
                "x".repeat(CouncilContent.MAX_TEXT + 1), LIGHT, "grain", Set.of(CONSUMER), Set.of()));
        assertThrows(IllegalArgumentException.class, () -> new OptionalNeeds(IntStream
                .rangeClosed(0, WeightedDraw.MAX_ENTRIES).mapToObj(i -> taggedNeed("tag" + i)).toList()));
        assertDoesNotThrow(() -> new NeedTemplate("grain", WeightedDraw.MAX_WEIGHT,
                "x".repeat(CouncilContent.MAX_TEXT), LIGHT, "grain", Set.of(CONSUMER), Set.of()));
    }

    @Test
    void malformedRulesOrOffersFailWithBounds() {
        assertThrows(IllegalArgumentException.class, () -> new Rule(MEDIUM, Set.of("not a tag")));

        var selector = new OptionalNeeds(List.of(LIGHT_NEED));
        var offers = new LinkedHashMap<String, Set<String>>();
        offers.put(CONSUMER, Set.of());
        for (int i = 0; i < 31; i++) {
            offers.put("council:supplier" + i, Set.of("grain"));
        }
        var tooManyOffers = new LinkedHashMap<>(offers);
        tooManyOffers.put(OTHER_HOUSE, Set.of("grain"));
        assertFalse(selector.select(CONSUMER, List.of(ALLOW_SEVERE), offers, Set.of(), ENABLED, 23).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> new NeedTemplate("grain", 1, "Need", LIGHT,
                "grain", tooManyOffers.keySet(), Set.of()));
        assertThrows(IllegalArgumentException.class, () -> selector.select(CONSUMER, List.of(ALLOW_SEVERE),
                tooManyOffers, Set.of(), ENABLED, 23));
    }

    private static NeedTemplate taggedNeed(String tag) {
        return new NeedTemplate(tag, 1, "More grain is needed.", LIGHT, "grain", Set.of(CONSUMER), Set.of(tag));
    }

    private static Optional<NeedTemplate> select(List<NeedTemplate> templates, List<Rule> rules) {
        return new OptionalNeeds(templates).select(CONSUMER, rules, GRAIN_OFFER, Set.of(), ENABLED, 23);
    }
}
