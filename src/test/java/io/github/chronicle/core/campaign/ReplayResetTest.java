package io.github.chronicle.core.campaign;

import io.github.chronicle.core.content.ChestContentStore;
import io.github.chronicle.core.play.PlayState;
import io.github.chronicle.core.play.PlayStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ReplayResetTest {
    @TempDir Path world;

    @Test void carriesAuthoringAndArchivesTheRunTwice() throws IOException {
        Path live = Files.createDirectory(world.resolve("chronicle"));
        Path terrain = Files.writeString(world.resolve("level.dat"), "terrain");
        Files.writeString(live.resolve("authoring.json"), "map settings");
        UUID participant = UUID.randomUUID();
        finish(live, participant);
        var bookCampaign = new ChestContentStore(live.resolve("chest-content.json")).load().bookDelivery().campaignId();

        var id = ReplayReset.schedule(world);
        assertThrows(IOException.class, () -> ReplayReset.schedule(world));
        assertEquals(SessionPhase.ENDED, new CampaignStore(live.resolve("campaign-state.json")).load().phase());
        assertEquals(id, ReplayReset.apply(world, ReplayResetTest::prepare));
        assertNull(ReplayReset.pending(world));
        assertEquals("terrain", Files.readString(terrain));
        assertEquals("map settings", Files.readString(live.resolve("authoring.json")));
        assertFalse(Files.exists(live.resolve("completed-history")));
        assertEquals("previous records", Files.readString(archive(id).resolve("completed-history")));

        var reset = new CampaignStore(live.resolve("campaign-state.json")).load();
        assertEquals(CampaignState.SCHEMA_VERSION, reset.schemaVersion());
        assertEquals(0, reset.sessionNumber());
        assertEquals(SessionPhase.INACTIVE, reset.phase());
        assertEquals(Map.of("test:progress", false, "test:starting", true), reset.flags());
        assertTrue(reset.history().isEmpty());
        assertTrue(reset.completedEvents().isEmpty());
        assertEquals(PlayState.empty(), new PlayStore(live.resolve("play-runtime.json")).load());
        var newBookCampaign = new ChestContentStore(live.resolve("chest-content.json")).load().bookDelivery().campaignId();
        assertEquals(id.toString(), newBookCampaign);
        assertNotEquals(bookCampaign, newBookCampaign);
        assertNull(ReplayReset.apply(world, (old, next, run) -> fail("A completed replay must not rerun.")));

        finish(live, participant);
        var second = ReplayReset.schedule(world);
        assertEquals(second, ReplayReset.apply(world, ReplayResetTest::prepare));
        assertEquals(second, ReplayReset.current(world));
        assertTrue(Files.isDirectory(archive(id)));
        assertTrue(Files.isDirectory(archive(second)));
        assertEquals("terrain", Files.readString(terrain));
    }

    @Test void resumesAfterTheOriginalDirectoryMoves() throws IOException {
        Path live = Files.createDirectory(world.resolve("chronicle"));
        Files.writeString(live.resolve("evidence"), "original");
        var id = ReplayReset.schedule(world);
        Path marker = world.resolve("chronicle-replay.pending");
        byte[] request = Files.readAllBytes(marker);
        ReplayReset.apply(world, (old, next, run) -> Files.writeString(next.resolve("content"), "new"));
        Files.move(live, archive(id).resolveSibling("next-run"));
        Files.write(marker, request);

        assertEquals(id, ReplayReset.apply(world, (old, next, run) -> fail("The prepared directory must be reused.")));
        assertEquals("original", Files.readString(archive(id).resolve("evidence")));
        assertEquals("new", Files.readString(live.resolve("content")));

        Files.write(marker, request);
        assertEquals(id, ReplayReset.apply(world, (old, next, run) -> fail("Only the pending request needs clearing.")));
        assertNull(ReplayReset.pending(world));
    }

    @Test void failedPreparationLeavesLiveDataAndCanBeRetried() throws IOException {
        Path live = Files.createDirectory(world.resolve("chronicle"));
        Path evidence = Files.writeString(live.resolve("evidence"), "intact");
        UUID id = ReplayReset.schedule(world);
        assertThrows(IOException.class, () -> ReplayReset.apply(world, (old, next, run) -> {
            Files.writeString(next.resolve("partial"), "partial");
            throw new IOException("Interrupted preparing.");
        }));
        assertEquals(id, ReplayReset.pending(world));
        assertEquals("intact", Files.readString(evidence));
        assertFalse(Files.exists(archive(id)));
        assertEquals(id, ReplayReset.apply(world, (old, next, run) -> {}));
        assertFalse(Files.exists(live.resolve("partial")));
    }

    @Test void refusesToApplyAnActiveRun() throws IOException {
        Path live = Files.createDirectory(world.resolve("chronicle"));
        var store = new CampaignStore(live.resolve("campaign-state.json"));
        store.save(new CampaignState(2, 1, SessionPhase.ACTIVE, Map.of(), Set.of(), List.of(), 0));
        ReplayReset.schedule(world);
        assertThrows(IOException.class, () -> ReplayReset.apply(world, ReplayResetTest::prepare));
        assertEquals(SessionPhase.ACTIVE, store.load().phase());
    }

    @Test void replayKeepsDeathRulesAndClearsRecordedDeaths() throws IOException {
        Path live = Files.createDirectory(world.resolve("chronicle"));
        UUID participant = UUID.randomUUID();
        finish(live, participant);
        var store = new io.github.chronicle.core.death.DeathStore(live);
        store.loadPolicy(); store.loadOutcomes();
        var policy = new io.github.chronicle.core.death.DeathPolicy(io.github.chronicle.core.death.DeathPolicy.Outcome.PERMANENT,
                null, null, io.github.chronicle.core.death.DeathPolicy.Respawn.VANILLA);
        store.savePolicy(policy);
        store.saveOutcomes(Map.of(participant, new io.github.chronicle.core.death.DeathStore.Record(
                io.github.chronicle.core.death.DeathPolicy.Outcome.PERMANENT, "Player", "survival")));
        UUID id = ReplayReset.schedule(world);
        ReplayReset.apply(world, (previous, next, run) -> assertTrue(ReplayContents.write(previous, next, run, Map.of()).contains(participant)));
        var reset = new io.github.chronicle.core.death.DeathStore(live);
        assertEquals(policy, reset.loadPolicy());
        assertTrue(reset.loadOutcomes().isEmpty());
        assertTrue(new io.github.chronicle.core.death.DeathStore(archive(id)).loadOutcomes().containsKey(participant));
    }

    private static void finish(Path live, UUID participant) throws IOException {
        var store = new CampaignStore(live.resolve("campaign-state.json"));
        store.load();
        store.save(new CampaignState(2, 1, SessionPhase.ENDED, Map.of("test:progress", true),
                Set.of("test:completed"), List.of(), 1));
        var play = new PlayStore(live.resolve("play-runtime.json"));
        play.load();
        play.save(new PlayState(0, 600, Set.of(participant), Map.of(), Map.of()));
        Files.writeString(live.resolve("completed-history"), "previous records");
    }

    private static void prepare(Path previous, Path next, UUID id) throws IOException {
        ReplayContents.write(previous, next, id, Map.of("test:starting", true));
    }

    private Path archive(UUID id) { return world.resolve("chronicle-replays").resolve(id.toString()).resolve("previous-run"); }
}
