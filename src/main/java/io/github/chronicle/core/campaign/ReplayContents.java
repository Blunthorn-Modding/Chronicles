package io.github.chronicle.core.campaign;

import io.github.chronicle.core.areas.AreaOperationStore;
import io.github.chronicle.core.books.BookDeliveryState;
import io.github.chronicle.core.content.ChestContentState;
import io.github.chronicle.core.content.ChestContentStore;
import io.github.chronicle.core.content.LootSchedule;
import io.github.chronicle.core.departures.DepartureOperation;
import io.github.chronicle.core.departures.DepartureState;
import io.github.chronicle.core.departures.DepartureStore;
import io.github.chronicle.core.play.EventConfiguration;
import io.github.chronicle.core.play.PlayState;
import io.github.chronicle.core.play.PlayStore;
import io.github.chronicle.core.spawn.AutomaticSpawnState;
import io.github.chronicle.core.spawn.AutomaticSpawnStore;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/** Paths populated in a new run. Every other Chronicle record remains in the previous-run archive. */
public final class ReplayContents {
    private static final List<String> AUTHORING = List.of(
            "authoring.json", "spawns.json", "map-assignments.json", "profiles",
            "scenario-selection.json", "scenario-profile.identity", "scenario-content",
            "player-roles.yaml", "player-roles.yaml.initialized",
            "region-access.json", "region-access.initialized", "voice-rooms.json", "voice-rooms.initialized",
            "managed-blocks.json", "encounter-authoring.json", "encounter-authoring.initialized",
            "encounter-groups.json", "encounter-bindings.json",
            "area-changes/catalog.bin", "area-changes/snapshots", "death-policy.json");

    private ReplayContents() { }

    public static Set<UUID> write(Path previous, Path next, UUID run, Map<String, Boolean> flagDefaults) throws IOException {
        CampaignState campaign = new CampaignStore(previous.resolve("campaign-state.json")).load();
        if (campaign.phase() != SessionPhase.ENDED) throw new IOException("Finish play before applying the replay.");
        PlayState play = new PlayStore(previous.resolve("play-runtime.json")).load();
        ChestContentState chests = new ChestContentStore(previous.resolve("chest-content.json")).load();
        var areas = new AreaOperationStore(previous.resolve("area-changes/operations.bin")).load();
        if (play.executions().values().stream().anyMatch(execution -> !execution.terminal())
                || !chests.pending().isEmpty()
                || areas.operations().values().stream().anyMatch(operation -> operation.unresolved())) {
            throw new IOException("An unfinished map or Event operation prevents replay.");
        }
        for (String name : AUTHORING) ReplayReset.carry(previous, next, name);

        Map<String, Boolean> flags = new TreeMap<>();
        campaign.flags().keySet().forEach(id -> flags.put(id, false));
        flags.putAll(flagDefaults);
        new CampaignStore(next.resolve("campaign-state.json")).save(
                new CampaignState(CampaignState.SCHEMA_VERSION, 0, SessionPhase.INACTIVE, flags, Set.of(), List.of(), 0));

        Map<String, PlayState.Binding> bindings = new LinkedHashMap<>();
        play.bindings().forEach((id, binding) -> bindings.put(id, new PlayState.Binding(id, binding.revision(),
                binding.definitionFingerprint(), binding.mode(), binding.regionId(), binding.regionRevision(),
                0, binding.delayTicks(), binding.requiredFlag())));
        Map<String, EventConfiguration> events = new LinkedHashMap<>();
        play.events().forEach((id, event) -> events.put(id, new EventConfiguration(event.definition(), event.mode(),
                event.triggerRegion(), 0, event.delayTicks(), event.requiredFlags(), event.enabled(), event.source(),
                event.formatVersion(), event.occurrencePolicy())));
        new PlayStore(next.resolve("play-runtime.json")).save(new PlayState(play.revision(), 0, Set.of(), bindings,
                Map.of(), events, Map.of(), play.scenarioDefaults(), play.scenarioDrafts()));

        new ChestContentStore(next.resolve("chest-content.json")).save(new ChestContentState(chests.revision(),
                chests.templates(), chests.bindings(), List.of(), Map.of(), LootSchedule.empty(),
                new BookDeliveryState(run.toString(), Map.of(), Map.of()), Map.of()));

        var spawns = new AutomaticSpawnStore(previous.resolve("automatic-spawns.json")).load();
        new AutomaticSpawnStore(next.resolve("automatic-spawns.json")).save(
                new AutomaticSpawnState(spawns.revision(), spawns.policies(), Map.of()));
        var spectators = new java.util.HashSet<>(writeDepartures(previous, next));
        spectators.addAll(new io.github.chronicle.core.death.DeathStore(previous).loadOutcomes().keySet());
        return Set.copyOf(spectators);
    }

    private static Set<UUID> writeDepartures(Path previous, Path next) throws IOException {
        Path source = previous.resolve("departures.json");
        if (!Files.exists(source, LinkOption.NOFOLLOW_LINKS)) return Set.of();
        DepartureState state;
        try (var store = new DepartureStore(source)) { state = store.load(); }
        if (state.operations().values().stream().anyMatch(op -> op.stage() != DepartureOperation.Stage.COMPLETE)) {
            throw new IOException("A committed departure still needs recovery.");
        }
        try (var store = new DepartureStore(next.resolve("departures.json"))) {
            store.load();
            store.save(new DepartureState(1, state.definitions(), state.tombstones(), Map.of(), Map.of(), Map.of(),
                    Optional.empty()));
        }
        return state.departedByPlayer().keySet();
    }
}
