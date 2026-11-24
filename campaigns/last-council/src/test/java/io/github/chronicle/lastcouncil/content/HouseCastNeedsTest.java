package io.github.chronicle.lastcouncil.content;

import com.google.gson.JsonParser;
import io.github.chronicle.lastcouncil.content.CouncilContent.DrawRules;
import io.github.chronicle.lastcouncil.content.CouncilContent.GoalEligibility;
import io.github.chronicle.lastcouncil.content.CouncilContent.GoalTemplate;
import io.github.chronicle.lastcouncil.content.CouncilContent.SecretDrawMode;
import io.github.chronicle.lastcouncil.content.CouncilContent.SecretKind;
import io.github.chronicle.lastcouncil.content.CouncilContent.SecretTemplate;
import io.github.chronicle.lastcouncil.house.HouseAssignment;
import io.github.chronicle.lastcouncil.house.HouseRoster;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static io.github.chronicle.lastcouncil.content.HouseCastTest.A;
import static io.github.chronicle.lastcouncil.content.HouseCastTest.B;
import static io.github.chronicle.lastcouncil.content.HouseCastTest.C;
import static io.github.chronicle.lastcouncil.content.OptionalNeeds.Severity.MEDIUM;
import static org.junit.jupiter.api.Assertions.*;

class HouseCastNeedsTest {
    private static final String A_HOUSE = "c:a";
    private static final String B_HOUSE = "c:b";
    private static final String C_HOUSE = "c:c";
    private static final Set<String> ALL_HOUSES = Set.of(A_HOUSE, B_HOUSE, C_HOUSE);
    private static final String GRAIN = "grain";
    private static final OptionalNeeds.NeedTemplate NEED = new OptionalNeeds.NeedTemplate("winter-grain", 1,
            "Your winter grain contract fell through.", MEDIUM, GRAIN, Set.of(A_HOUSE, C_HOUSE), Set.of("grain-secured"));

    @Test void splitDealsUniqueKindsAndDoesNotPerturbPapersWhenEnabled() {
        var secrets = standardSecrets(Set.of(GRAIN), Set.of());
        var enabled = content(secrets, Map.of(), true);
        var cast = HouseCastGenerator.generate(enabled, pair(), 13);
        var disabled = HouseCastGenerator.generate(content(secrets, Map.of(), false), pair(), 13);

        assertEquals(cast, HouseCastGenerator.generate(enabled, pair(), 13));
        assertEquals(disabled.papers(), cast.papers());
        assertEquals(disabled.castId(), cast.castId());
        assertEquals(disabled.usedSecretIds(), cast.usedSecretIds());
        assertTrue(disabled.assignedNeeds().isEmpty());
        assertEquals(Map.of(A, new HouseCast.AssignedNeed(NEED.id(), NEED.text())), cast.assignedNeeds());
        assertEquals(Map.of(B_HOUSE, Set.of(GRAIN)), cast.effectiveOffers());
        assertEquals(4, cast.usedSecretIds().size());
        for (var papers : cast.papers().values()) {
            assertEquals(2, papers.secrets().size());
            assertTrue(papers.secrets().getFirst().startsWith("house-"));
            assertTrue(papers.secrets().getLast().startsWith("general-"));
            assertEquals(2, papers.knownSecrets().size());
            assertTrue(papers.knownSecrets().stream().noneMatch(k -> k.body().equals(NEED.text())));
        }
    }

    @Test void scarcityCannotFillGeneralSlotFromOtherKinds() {
        var choices = standardSecrets(Set.of(), Set.of()).stream()
                .filter(s -> !s.id().equals("general-2") && !s.id().equals("general-3")).toList();
        var content = content(choices, Map.of(), false);
        var failure = assertThrows(IllegalArgumentException.class, () -> HouseCastGenerator.validateAssignments(content, pair()));
        assertTrue(failure.getMessage().contains("general secret"));
    }

    @Test void withdrawalWinsOverAdditionsAndBaseSupplyAndSelfOrAbsentSupplyDoesNotMatch() {
        var secrets = standardSecrets(Set.of(GRAIN), Set.of(GRAIN));
        var baseSuppliers = Map.of(A_HOUSE, Set.of(GRAIN), B_HOUSE, Set.of(GRAIN), C_HOUSE, Set.of(GRAIN));
        var cast = HouseCastGenerator.generate(content(secrets, baseSuppliers, true), pair(), 13);
        assertEquals(Map.of(A_HOUSE, Set.of(GRAIN)), cast.effectiveOffers());
        assertTrue(cast.assignedNeeds().isEmpty());
    }

    @Test void legacyMixedKeepsItsQuotaAndMissingRulesBlockNeeds() throws IOException {
        var legacy = HouseCastTest.content(100);
        var cast = HouseCastGenerator.generate(legacy, pair(), 13);
        var enabled = new CouncilContent(legacy.houses(), legacy.secrets(), legacy.goals(), 1, 1, 100,
                new DrawRules(SecretDrawMode.MIXED, new OptionalNeeds.Settings(true),
                        Map.of(GRAIN, "Grain"), Map.of(B_HOUSE, Set.of(GRAIN)), List.of(NEED)));
        var compared = HouseCastGenerator.generate(enabled, pair(), 13);
        assertTrue(cast.papers().values().stream().allMatch(p -> p.secrets().size() == 1));
        assertEquals(cast.papers(), compared.papers());
        assertTrue(compared.assignedNeeds().isEmpty());
        byte[] bytes = CouncilContentJson.encode(legacy);
        assertTrue(new String(bytes, StandardCharsets.UTF_8).contains("\"schema\":2"));
        assertEquals(legacy, CouncilContentJson.decode(bytes));
    }

    @Test void pairedFactsRespectOneSidedIncompatibilityAndChooseAnAlternative() throws IOException {
        var secrets = new ArrayList<>(standardSecrets(Set.of(), Set.of()));
        secrets.set(0, new SecretTemplate("house-a", 1, "Caldren cannot meet large cash withdrawals.", Map.of(),
                Map.of(), Set.of(A_HOUSE), SecretKind.HOUSE, new OptionalNeeds.Rule(MEDIUM, Set.of()),
                Set.of(), Set.of()));
        secrets.set(3, new SecretTemplate("general-1", 1_000_000, "The family has cash in reserve.", Map.of(),
                Map.of(), Set.of(A_HOUSE), SecretKind.GENERAL, new OptionalNeeds.Rule(MEDIUM, Set.of()),
                Set.of(), Set.of(), Set.of("house-a")));
        var blocked = content(secrets, Map.of(), false);
        assertThrows(IllegalArgumentException.class, () -> HouseCastGenerator.validateAssignments(blocked, pair()));

        secrets.add(secret("general-alternative", SecretKind.GENERAL, Set.of(A_HOUSE), Set.of(), Set.of()));
        var valid = content(secrets, Map.of(), false);
        var cast = HouseCastGenerator.generate(valid, pair(), 13);
        assertTrue(cast.usedSecretIds().contains("general-alternative"));
        assertFalse(cast.usedSecretIds().contains("general-1"));
        var restored = CouncilContentJson.decode(CouncilContentJson.encode(valid));
        assertEquals(valid, restored);
        assertEquals(Set.of("house-a"), restored.secrets().get(3).incompatibleSecretIds());
    }

    @Test void sourceSchemaThreeRoundTripsAndRefusesUnknownFieldsAndReferences() throws IOException {
        var content = content(standardSecrets(Set.of(GRAIN), Set.of()), Map.of(C_HOUSE, Set.of(GRAIN)), true);
        byte[] encoded = CouncilContentJson.encode(content);
        String text = new String(encoded, StandardCharsets.UTF_8);
        var root = JsonParser.parseString(text).getAsJsonObject();
        assertEquals(3, root.get("schema").getAsInt());
        assertEquals(content, CouncilContentJson.decode(encoded));
        assertArrayEquals(encoded, CouncilContentJson.encode(CouncilContentJson.decode(encoded)));
        root.getAsJsonObject("optionalNeeds").addProperty("automaticPenalty", true);
        assertThrows(IOException.class, () -> CouncilContentJson.decode(root.toString().getBytes(StandardCharsets.UTF_8)));
        root.getAsJsonObject("optionalNeeds").remove("automaticPenalty");
        root.getAsJsonArray("needs").get(0).getAsJsonObject().addProperty("resourceId", "unknown");
        assertThrows(IOException.class, () -> CouncilContentJson.decode(root.toString().getBytes(StandardCharsets.UTF_8)));
    }

    @Test void migratesOldChanceOnImportAndIssuesNeedsUsingOnlyEligibility() throws IOException {
        var content = content(standardSecrets(Set.of(GRAIN), Set.of()), Map.of(), true);
        var root = JsonParser.parseString(new String(CouncilContentJson.encode(content), StandardCharsets.UTF_8)).getAsJsonObject();
        var policy = root.getAsJsonObject("optionalNeeds");
        policy.addProperty("chancePercent", 0);
        var imported = CouncilContentJson.decode(root.toString().getBytes(StandardCharsets.UTF_8));
        assertEquals(content, imported);
        for (long seed = 0; seed < 100; seed++) {
            assertEquals(NEED.text(), HouseCastGenerator.generate(imported, pair(), seed).assignedNeeds().get(A).text());
        }
        var exported = JsonParser.parseString(new String(CouncilContentJson.encode(imported), StandardCharsets.UTF_8)).getAsJsonObject();
        assertEquals(Set.of("enabled"), exported.getAsJsonObject("optionalNeeds").keySet());
        policy.addProperty("enabled", false);
        var disabled = CouncilContentJson.decode(root.toString().getBytes(StandardCharsets.UTF_8));
        assertTrue(HouseCastGenerator.generate(disabled, pair(), 0).assignedNeeds().isEmpty());
    }

    @Test void appendUsesSavedOffersAcrossSourceChangesAndCastsRestart(@TempDir Path dir) throws IOException {
        var initial = content(standardSecrets(Set.of(GRAIN), Set.of()), Map.of(), true);
        var fresh = HouseCastGenerator.generate(initial, pair(), 13);
        Path path = dir.resolve("cast.json");
        var store = new HouseCastStore(path);
        assertNull(store.load());
        store.save(fresh);
        var restartedStore = new HouseCastStore(path);
        var restarted = restartedStore.load();
        assertEquals(fresh, restarted);
        assertTrue(new String(HouseCastStore.encode(restarted), StandardCharsets.UTF_8).contains("\"schema\":3"));

        var edited = content(standardSecrets(Set.of(), Set.of(GRAIN)), Map.of(), true);
        var extended = HouseCastGenerator.append(edited, pair(), restarted, triple(), C, 42);
        assertEquals(restarted.papers().get(A), extended.papers().get(A));
        assertEquals(restarted.assignedNeeds().get(A), extended.assignedNeeds().get(A));
        assertEquals(new HouseCast.AssignedNeed(NEED.id(), NEED.text()), extended.assignedNeeds().get(C));
        assertEquals(restarted.effectiveOffers(), extended.effectiveOffers());
        assertTrue(extended.usedSecretIds().containsAll(restarted.usedSecretIds()));
        restartedStore.save(extended);
        assertEquals(extended, new HouseCastStore(path).load());
    }

    @Test void schemaTwoDoesNotBackfillOffersOrNeedsOnAppend() throws IOException {
        var source = content(standardSecrets(Set.of(GRAIN), Set.of()), Map.of(B_HOUSE, Set.of(GRAIN)), true);
        var fresh = HouseCastGenerator.generate(source, pair(), 13);
        var old = new HouseCast(fresh.castId(), fresh.rosterRevision(), fresh.seed(), fresh.papers(), fresh.usedSecretIds());
        var historic = HouseCastStore.decode(HouseCastStore.encode(old));
        assertEquals(old, historic);
        var extended = HouseCastGenerator.append(source, pair(), historic, triple(), C, 42);
        assertNull(extended.effectiveOffers());
        assertTrue(extended.assignedNeeds().isEmpty());
        assertEquals(old.papers().get(A), extended.papers().get(A));
    }

    @Test void goalsUseActualCandidatesAndCastSizeForDrawAndAppend() throws IOException {
        var base = content(standardSecrets(Set.of(), Set.of()), Map.of(), false);
        var goals = List.of(
                new GoalTemplate("other-candidate", 1, "Support ${house.other}", Set.of(A_HOUSE),
                        new GoalEligibility(false, true, 2)),
                new GoalTemplate("own-candidate", 1, "Claim the Crown", Set.of(B_HOUSE),
                        new GoalEligibility(true, false, 1)),
                new GoalTemplate("three-houses", 1, "Build a coalition", Set.of(C_HOUSE),
                        new GoalEligibility(false, false, 3)));
        var content = new CouncilContent(base.houses(), base.secrets(), goals, 0, 1, 0, base.drawRules());
        assertEquals(content, CouncilContentJson.decode(CouncilContentJson.encode(content)));
        assertThrows(IllegalArgumentException.class, () -> HouseCastGenerator.validateAssignments(content, pair()));

        var pair = withCandidate(pair(), B);
        var triple = withCandidate(triple(), B);
        var committed = HouseCastGenerator.generate(content, pair, 9);
        var extended = HouseCastGenerator.append(content, pair, committed, triple, C, 42);
        assertEquals(List.of("Build a coalition"), extended.papers().get(C).goals());
        for (int seed = 0; seed < 20; seed++) {
            var cast = HouseCastGenerator.generate(content, triple, seed);
            assertEquals(List.of("Support b"), cast.papers().get(A).goals());
            assertEquals(List.of("Claim the Crown"), cast.papers().get(B).goals());
        }
    }

    static CouncilContent content(List<SecretTemplate> secrets, Map<String, Set<String>> offers, boolean enabled) {
        var houses = HouseCastTest.content(100).houses();
        var rules = new DrawRules(SecretDrawMode.HOUSE_AND_GENERAL, new OptionalNeeds.Settings(enabled),
                Map.of(GRAIN, "Grain"), offers, List.of(NEED));
        return new CouncilContent(houses, secrets, List.of(new GoalTemplate("goal", 1, "Help ${house.other}", ALL_HOUSES)),
                0, 1, 100, rules);
    }

    static List<SecretTemplate> standardSecrets(Set<String> supplierAdds, Set<String> supplierRemoves) {
        return List.of(
                secret("house-a", SecretKind.HOUSE, Set.of(A_HOUSE), Set.of(), Set.of()),
                secret("house-b", SecretKind.HOUSE, Set.of(B_HOUSE), supplierAdds, Set.of()),
                secret("house-c", SecretKind.HOUSE, Set.of(C_HOUSE), Set.of(), Set.of()),
                secret("general-1", SecretKind.GENERAL, Set.of(A_HOUSE), Set.of(), Set.of()),
                secret("general-2", SecretKind.GENERAL, Set.of(B_HOUSE), Set.of(), supplierRemoves),
                secret("general-3", SecretKind.GENERAL, Set.of(C_HOUSE), Set.of(), Set.of()),
                new SecretTemplate("unclassified", 1_000_000, "unclassified", Map.of(), ALL_HOUSES));
    }

    private static SecretTemplate secret(String id, SecretKind kind, Set<String> houses, Set<String> adds, Set<String> removes) {
        return new SecretTemplate(id, 1, id, Map.of(), Map.of(), houses, kind,
                new OptionalNeeds.Rule(MEDIUM, Set.of()), adds, removes);
    }

    private static HouseRoster pair() {
        var all = HouseCastTest.roster().assignments();
        return new HouseRoster(7, Map.of(A, all.get(A), B, all.get(B)));
    }

    private static HouseRoster triple() {
        return new HouseRoster(8, HouseCastTest.roster().assignments());
    }

    private static HouseRoster withCandidate(HouseRoster roster, UUID candidate) {
        var assignments = new HashMap<>(roster.assignments());
        var current = assignments.get(candidate);
        assignments.put(candidate, new HouseAssignment(candidate, current.houseId(), true, true));
        return new HouseRoster(roster.revision(), assignments);
    }
}
