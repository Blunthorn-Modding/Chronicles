package io.github.chronicle.lastcouncil.server;

import io.github.chronicle.core.campaign.ReplayReset;
import io.github.chronicle.core.ballots.BallotVisibility;
import io.github.chronicle.core.persistence.AtomicDataFile;
import io.github.chronicle.core.spawn.SpawnBinding;
import io.github.chronicle.lastcouncil.banquet.BanquetState;
import io.github.chronicle.lastcouncil.banquet.BanquetStore;
import io.github.chronicle.lastcouncil.council.ProceedingsState;
import io.github.chronicle.lastcouncil.council.ProceedingsStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CouncilReplayTest {
    @TempDir Path world;

    @Test void keepsLecternsAndVotingRegionAndArchivesPolitics() throws IOException {
        Path live = world.resolve("chronicle/last-council");
        Files.createDirectories(live);
        var store = new ProceedingsStore(live.resolve("proceedings.json"));
        store.load();
        UUID motion = UUID.randomUUID();
        var proposed = new ProceedingsState.Motion(motion, "Food for the coast", "Send grain to the coastal Houses.",
                UUID.randomUUID(), "", BallotVisibility.PUBLIC, ProceedingsState.Threshold.MAJORITY, true,
                Set.of(), ProceedingsState.MotionStatus.AGENDA, List.of(), List.of());
        var old = new ProceedingsState(7, 1, ProceedingsState.Phase.DISCUSSION, "council", Set.of("motions"),
                Map.of(motion, proposed), Map.of(), null, null, Map.of());
        store.save(old);
        UUID eliminated = UUID.randomUUID();
        var banquet = new BanquetStore(live.resolve("banquet.json"));
        banquet.load();
        banquet.save(new BanquetState(1, Map.of(), Map.of(), Map.of(), Set.of(eliminated)));
        Files.writeString(live.resolve("treaty-lecterns.json"), "authored treaty lecterns");
        Files.writeString(live.resolve("treaties.json"), "private run record");
        var houseStarts = new AtomicDataFile(world.resolve("chronicle").resolve(HouseStarts.FILE), 64 * 1024);
        assertTrue(HouseStarts.load(houseStarts).isEmpty());
        var starts = Map.of("custom:house-east", new SpawnBinding("last_council:house_start", "east_room", 4));
        HouseStarts.save(houseStarts, starts);

        UUID id = ReplayReset.schedule(world);
        ReplayReset.apply(world, (previous, next, run) ->
                assertEquals(Set.of(eliminated), CouncilReplays.prepare(previous, next)));
        var reset = new ProceedingsStore(live.resolve("proceedings.json")).load();
        assertEquals(new ProceedingsState(0, 0, ProceedingsState.Phase.BETWEEN, "council", Set.of("motions"),
                Map.of(), Map.of(), null, null, Map.of()), reset);
        assertEquals("authored treaty lecterns", Files.readString(live.resolve("treaty-lecterns.json")));
        assertEquals(starts, HouseStarts.load(houseStarts));
        assertFalse(Files.exists(live.resolve("treaties.json")));
        assertFalse(Files.exists(live.resolve("banquet.json")));
        Path archive = world.resolve("chronicle-replays").resolve(id.toString()).resolve("previous-run/last-council");
        assertEquals(old, new ProceedingsStore(archive.resolve("proceedings.json")).load());
        assertEquals("private run record", Files.readString(archive.resolve("treaties.json")));
    }
}
