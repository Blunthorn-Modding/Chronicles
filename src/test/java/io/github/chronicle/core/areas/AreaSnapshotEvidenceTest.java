package io.github.chronicle.core.areas;

import io.github.chronicle.core.authoring.BlockPosition;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AreaSnapshotEvidenceTest {
    @Test void immutableOrdinaryEvidenceIsReusedWithoutSharingPositionSpecificInventories() {
        var bounds = new AreaBounds("evidence", "minecraft:overworld", 1, new BlockPosition(0,0,0), new BlockPosition(3,0,0));
        var snapshot = new AreaSnapshot(bounds, List.of("{\"Name\":\"minecraft:chest\"}"), new int[]{0,0,0,0}, Map.of(2,"{Items:[]}",3,"{Items:[{id:diamond}]}"));
        assertSame(snapshot.cell(0), snapshot.cell(1));
        assertNull(snapshot.cell(0).blockEntityNbt());
        assertEquals("{Items:[]}", snapshot.cell(2).blockEntityNbt());
        assertEquals("{Items:[{id:diamond}]}", snapshot.cell(3).blockEntityNbt());
        assertNotEquals(snapshot.cell(2), snapshot.cell(3));
        var encoded = AreaSnapshotCodec.encode(snapshot);
        assertEquals(snapshot, AreaSnapshotCodec.decode(encoded.bytes(), encoded.ref()));
    }
}
