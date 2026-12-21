package io.github.chronicle.core.trade;

import com.google.gson.Gson;
import io.github.chronicle.core.books.BookConfig;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/** Durable changes to native profession/level pools. Null override fields retain vanilla behavior. */
public record VillagerTradePolicy(int schemaVersion, List<Pool> pools, Map<String, String> refreshRequests) {
    public static final int MAX_BYTES = 512 * 1024;
    public static final int MAX_ENTRIES = 128;
    private static final Gson JSON = new Gson();
    public static final VillagerTradePolicy EMPTY = new VillagerTradePolicy(1, List.of(), Map.of());

    public VillagerTradePolicy {
        if (schemaVersion != 1 || pools == null || refreshRequests == null || pools.size() > 512 || refreshRequests.size() > 256)
            throw new IllegalArgumentException("Invalid villager trade policy.");
        pools = List.copyOf(pools);
        var keys = new HashSet<String>();
        for (var pool : pools) if (!keys.add(pool.key())) throw new IllegalArgumentException("Duplicate villager trade pool.");
        for (var entry : refreshRequests.entrySet()) {
            requireId(entry.getKey());
            UUID.fromString(entry.getValue());
        }
        refreshRequests = Map.copyOf(refreshRequests);
    }

    public record Pool(String profession, int level, boolean experimental, String fingerprint, int draws, List<Rule> rules) {
        public Pool {
            requireId(profession);
            if (level < 1 || level > 5 || fingerprint == null || !fingerprint.matches("[a-f0-9]{64}")
                    || draws < 0 || draws > MAX_ENTRIES || rules == null || rules.size() > MAX_ENTRIES) {
                throw new IllegalArgumentException("Invalid profession trade pool.");
            }
            rules = List.copyOf(rules);
            var nativeSlots = new HashSet<Integer>();
            for (var rule : rules) {
                if (rule.nativeIndex() != null && !nativeSlots.add(rule.nativeIndex())) throw new IllegalArgumentException("A native trade was included twice.");
            }
        }
        public String key() { return profession + "/" + level + "/" + experimental; }
    }

    public record Rule(Integer nativeIndex, Edit edit) {
        public Rule {
            if (edit == null || nativeIndex != null && (nativeIndex < 0 || nativeIndex >= MAX_ENTRIES)) throw new IllegalArgumentException("Invalid trade entry.");
            if (nativeIndex == null && (edit.buy() == null || edit.buyCount() == null || edit.sell() == null || edit.sellCount() == null
                    || edit.maxUses() == null || edit.experience() == null || edit.multiplier() == null)) {
                throw new IllegalArgumentException("Custom trades require both items, quantities, stock, XP and price multiplier.");
            }
        }
    }

    /** A blank second item removes the native second cost; null retains it. */
    public record Edit(String buy, Integer buyCount, String second, Integer secondCount, String sell, Integer sellCount,
                       Integer maxUses, Integer experience, Float multiplier) {
        public static final Edit NATIVE = new Edit(null, null, null, null, null, null, null, null, null);
        public Edit {
            if (buy != null) { requireId(buy); if (buyCount == null) throw new IllegalArgumentException("Set the first item's quantity."); }
            if (sell != null) { requireId(sell); if (sellCount == null) throw new IllegalArgumentException("Set the result quantity."); }
            if (second != null && !second.isEmpty()) { requireId(second); if (secondCount == null) throw new IllegalArgumentException("Set the second item's quantity."); }
            if ("".equals(second) && secondCount != null) throw new IllegalArgumentException("A removed second item cannot have a quantity.");
            bounded(buyCount, 1, 64, "First quantity");
            bounded(secondCount, 1, 64, "Second quantity");
            bounded(sellCount, 1, 64, "Result quantity");
            bounded(maxUses, 1, 100000, "Maximum uses");
            bounded(experience, 0, 1000, "Villager experience");
            if (multiplier != null && (!Float.isFinite(multiplier) || multiplier < 0))
                throw new IllegalArgumentException("Price multiplier must be finite and nonnegative.");
        }
    }

    public Pool pool(String profession, int level, boolean experimental) {
        return pools.stream().filter(p -> p.profession().equals(profession) && p.level() == level && p.experimental() == experimental).findFirst().orElse(null);
    }

    public VillagerTradePolicy withPool(Pool pool, boolean nativePool) {
        var next = new ArrayList<>(pools);
        next.removeIf(p -> p.key().equals(pool.key()));
        if (!nativePool) next.add(pool);
        next.sort(java.util.Comparator.comparing(Pool::key));
        return new VillagerTradePolicy(schemaVersion, next, refreshRequests);
    }

    public VillagerTradePolicy requestRefresh(String profession) {
        var next = new TreeMap<>(refreshRequests);
        next.put(profession, UUID.randomUUID().toString());
        return new VillagerTradePolicy(schemaVersion, pools, next);
    }

    public VillagerTradePolicy portable() { return new VillagerTradePolicy(schemaVersion, pools, Map.of()); }

    public static byte[] encode(VillagerTradePolicy policy) {
        byte[] bytes = JSON.toJson(policy).getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_BYTES) throw new IllegalArgumentException("Villager trade settings exceed the file limit.");
        return bytes;
    }

    public static VillagerTradePolicy decode(byte[] bytes) {
        if (bytes == null || bytes.length == 0 || bytes.length > MAX_BYTES) throw new IllegalArgumentException("Invalid villager trade settings size.");
        try {
            var object = BookConfig.strictObject(new String(bytes, StandardCharsets.UTF_8));
            return JSON.fromJson(object, VillagerTradePolicy.class);
        } catch (RuntimeException invalid) { throw new IllegalArgumentException("Invalid villager trade settings.", invalid); }
    }

    private static void requireId(String id) {
        if (id == null || id.length() > 128 || !id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) throw new IllegalArgumentException("Use a namespaced Minecraft ID.");
    }
    private static void bounded(Integer value, int min, int max, String field) {
        if (value != null && (value < min || value > max)) throw new IllegalArgumentException(field + " must be between " + min + " and " + max + ".");
    }
}
