package io.github.chronicle.core.trade;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class VillagerTradePolicyTest {
    private static final String FARMER = "minecraft:farmer";
    private static final String FINGERPRINT = "a".repeat(64);

    @Test void capturesCustomAndNativeOverridesAndDeletedSlots() {
        var nativeEdit = new VillagerTradePolicy.Edit(null, 5, null, null, null, null, 8, null, null);
        var custom = new VillagerTradePolicy.Edit("minecraft:coal", 3, "minecraft:emerald", 1, "minecraft:bread", 4, 12, 2, 0f);
        var pool = new VillagerTradePolicy.Pool(FARMER, 1, false, FINGERPRINT, 3,
                List.of(new VillagerTradePolicy.Rule(0, nativeEdit), new VillagerTradePolicy.Rule(null, custom)));
        var policy = VillagerTradePolicy.EMPTY.withPool(pool, false).requestRefresh(FARMER);
        assertEquals(policy, VillagerTradePolicy.decode(VillagerTradePolicy.encode(policy)));
        assertEquals(pool, policy.pool(FARMER, 1, false));
        assertNull(policy.pool(FARMER, 1, true));
        assertTrue(policy.portable().refreshRequests().isEmpty());
        assertEquals(pool, policy.portable().pool(FARMER, 1, false));
        assertNull(policy.withPool(pool, true).pool(FARMER, 1, false));
    }

    @Test void rejectsDuplicateNativeSlotsAndIncompleteCustomTrades() {
        var rule = new VillagerTradePolicy.Rule(0, VillagerTradePolicy.Edit.NATIVE);
        assertThrows(IllegalArgumentException.class, () -> new VillagerTradePolicy.Pool(FARMER, 1, false, FINGERPRINT, 2, List.of(rule, rule)));
        assertThrows(IllegalArgumentException.class, () -> new VillagerTradePolicy.Rule(null, VillagerTradePolicy.Edit.NATIVE));
        assertThrows(IllegalArgumentException.class, () -> new VillagerTradePolicy.Edit("minecraft:coal", null, null, null, null, null, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new VillagerTradePolicy.Edit(null, null, "", 1, null, null, null, null, null));
    }
}
