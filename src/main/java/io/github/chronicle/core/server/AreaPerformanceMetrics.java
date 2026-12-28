package io.github.chronicle.core.server;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.ArrayList;
import java.util.List;

/** Opt-in counters for the disposable native performance trial; silent in normal worlds. */
final class AreaPerformanceMetrics {
    static final boolean ENABLED = System.getenv("CHRONICLE_AREA_PERFORMANCE_TRIAL") != null;
    private static final Map<String, Long> counters = new LinkedHashMap<>();
    private static final Map<String,List<Long>> samples = new LinkedHashMap<>();
    private static long operationStarted;
    static boolean suspended;
    static boolean suspendBeforeCommit;
    private AreaPerformanceMetrics() { }
    static void add(String key, long value) { if (ENABLED) counters.merge(key, value, Long::sum); }
    static void increment(String key) { add(key, 1); }
    static void reset() { counters.clear(); samples.clear(); operationStarted = System.nanoTime(); }
    static void terrainReady() { if (ENABLED) counters.put("terrainReadyNanos", System.nanoTime() - operationStarted); }
    static Map<String, Long> snapshot() {
        var result = new LinkedHashMap<>(counters);
        samples.forEach((phase, values) -> {
            var sorted = values.stream().sorted().toList();
            result.put(phase + "P95TickNanos", sorted.get(Math.max(0, (int)Math.ceil(sorted.size() * .95) - 1)));
        });
        return Map.copyOf(result);
    }
    static long start() { return ENABLED ? System.nanoTime() : 0; }
    static void finish(String phase, long start) {
        if (ENABLED) {
            long elapsed = System.nanoTime() - start;
            add(phase + "Nanos", elapsed);
            counters.merge(phase + "MaxTickNanos", elapsed, Math::max);
            increment(phase + "Ticks");
            var values = samples.computeIfAbsent(phase, ignored -> new ArrayList<>());
            if (values.size() < 8192) values.add(elapsed);
        }
    }
    static boolean save(net.minecraft.server.MinecraftServer server) {
        long start = start();
        try { return server.saveAll(true, true, true); }
        finally { finish("worldSave", start); }
    }
}
