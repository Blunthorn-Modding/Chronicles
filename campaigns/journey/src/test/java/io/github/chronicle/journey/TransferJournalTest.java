package io.github.chronicle.journey;

import io.github.chronicle.core.areas.AreaBounds;
import io.github.chronicle.core.areas.AreaSnapshot;
import io.github.chronicle.core.authoring.BlockPosition;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class TransferJournalTest {
    @TempDir Path directory;
    private static final String CONFIG_HASH = TransferJournal.fingerprint(new byte[] {1});

    @Test
    void reopeningRecoversExactArrivalAndDiscardIsDurable() throws IOException {
        Path path = directory.resolve("journey-transfer.bin");
        var journal = TransferJournal.open(path);
        assertNull(journal.current());
        assertFalse(Files.exists(path));
        var evidence = evidence();
        var draft = journal.prepare("voyage", CONFIG_HASH, evidence);

        var restarted = TransferJournal.open(path);
        assertEquals(draft, restarted.requirePrepared(draft.id()));
        assertEquals(evidence.landingAfter().cell(0), restarted.current().landingAfter().cell(0));
        assertThrows(IllegalStateException.class, () -> restarted.prepare("voyage", CONFIG_HASH, evidence));
        restarted.discard(draft.id());
        assertNull(TransferJournal.open(path).current());
    }

    @Test
    void changedOrDamagedJournalCannotBeDiscardedOrSilentlyReopened() throws IOException {
        Path path = directory.resolve("journey-transfer.bin");
        var journal = TransferJournal.open(path);
        var draft = journal.prepare("voyage", CONFIG_HASH, evidence());
        byte[] corrupt = Files.readAllBytes(path);
        corrupt[10] ^= 0x10;
        Files.write(path, corrupt);

        assertThrows(IOException.class, () -> journal.discard(draft.id()));
        assertThrows(IOException.class, () -> TransferJournal.open(path));
        assertArrayEquals(corrupt, Files.readAllBytes(path));
    }

    private static VesselInspection.Result evidence() {
        var source = new BlockPosition(2, 100, 1);
        var target = new BlockPosition(2, 120, 1);
        var origin = new AreaBounds("hull", "minecraft:overworld", 1, source, source);
        var arrival = new AreaBounds("hull", "minecraft:the_nether", 1, target, target);
        var chest = List.of("{\"Name\":\"minecraft:chest\"}");
        var sourceSnapshot = new AreaSnapshot(origin, chest, new int[] {0}, Map.of(0, "{id:\"minecraft:chest\",x:2,y:100,z:1}"));
        var targetSnapshot = new AreaSnapshot(arrival, chest, new int[] {0}, Map.of(0, "{id:\"minecraft:chest\",x:2,y:120,z:1}"));
        var empty = new AreaSnapshot(arrival, List.of("{\"Name\":\"minecraft:air\"}"), new int[] {0}, Map.of());
        return new VesselInspection.Result(sourceSnapshot, empty, targetSnapshot, 1, 1);
    }
}
