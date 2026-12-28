package io.github.chronicle.core.server;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.github.chronicle.core.areas.AreaPalette;
import io.github.chronicle.core.areas.AreaSnapshot;
import io.github.chronicle.core.areas.AreaCell;
import net.minecraft.block.BlockState;
import net.minecraft.registry.RegistryOps;
import net.minecraft.server.MinecraftServer;
import java.util.IdentityHashMap;
import java.util.Map;

/** Native state palette retained by one operation and scoped to its bounded server-thread work. */
final class AreaBlockStates {
    private static final ThreadLocal<AreaBlockStates> CURRENT = new ThreadLocal<>();
    private final Map<BlockState,String> encoded = new IdentityHashMap<>();
    private MinecraftServer server;
    private RegistryOps<JsonElement> ops;
    private AreaPalette<BlockState> decoded;
    private final AreaPalette<AreaCell> ordinary = new AreaPalette<>(AreaSnapshot.MAX_PALETTE, text -> new AreaCell(text, null));

    Scope open(MinecraftServer server) {
        if (this.server == null) {
            this.server = server;
            ops = RegistryOps.of(JsonOps.INSTANCE, server.getRegistryManager());
            decoded = new AreaPalette<>(AreaSnapshot.MAX_PALETTE, text -> {
                AreaPerformanceMetrics.increment("decodes");
                return BlockState.CODEC.parse(ops,JsonParser.parseString(text)).getOrThrow(m -> new IllegalArgumentException("Invalid saved Area block: " + m));
            });
        } else if (this.server != server) throw new IllegalStateException("Area palette belongs to another server");
        AreaBlockStates previous = CURRENT.get();
        CURRENT.set(this);
        return new Scope(previous);
    }
    static String encode(MinecraftServer server, BlockState state) {
        AreaBlockStates scope = CURRENT.get();
        if (scope != null && scope.server != server) throw new IllegalStateException("Area palette server changed");
        if (scope != null) {
            String existing = scope.encoded.get(state);
            if (existing != null) return existing;
        }
        AreaPerformanceMetrics.increment("encodes");
        String text = BlockState.CODEC.encodeStart(scope == null ? RegistryOps.of(JsonOps.INSTANCE,server.getRegistryManager()) : scope.ops,state)
                .getOrThrow(m -> new IllegalArgumentException("Unable to encode Area block: " + m)).toString();
        if (scope != null && scope.encoded.size() < AreaSnapshot.MAX_PALETTE) scope.encoded.put(state,text);
        return text;
    }
    static BlockState decode(MinecraftServer server, String text) {
        AreaBlockStates scope = CURRENT.get();
        if (scope != null) {
            if (scope.server != server) throw new IllegalStateException("Area palette server changed");
            return scope.decoded.get(text);
        }
        AreaPerformanceMetrics.increment("decodes");
        return BlockState.CODEC.parse(RegistryOps.of(JsonOps.INSTANCE,server.getRegistryManager()),JsonParser.parseString(text))
                .getOrThrow(m -> new IllegalArgumentException("Invalid saved Area block: " + m));
    }
    static AreaCell evidence(MinecraftServer server, String text, String nbt) {
        AreaBlockStates scope = CURRENT.get();
        if (scope != null && scope.server != server) throw new IllegalStateException("Area palette server changed");
        return nbt == null && scope != null ? scope.ordinary.get(text) : new AreaCell(text, nbt);
    }
    static final class Scope implements AutoCloseable {
        private final AreaBlockStates previous;
        private boolean closed;
        Scope(AreaBlockStates previous) { this.previous = previous; }
        @Override public void close() {
            if (closed) return;
            closed = true;
            if (previous == null) CURRENT.remove(); else CURRENT.set(previous);
        }
    }
}
