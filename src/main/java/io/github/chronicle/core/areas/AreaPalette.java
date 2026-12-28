package io.github.chronicle.core.areas;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/** Operation-scoped immutable state values. Mutable block entities never enter this palette. */
public final class AreaPalette<T> {
    private final Map<String,T> values = new HashMap<>();
    private final Function<String,T> decoder;
    private final int capacity;
    public AreaPalette(int capacity, Function<String,T> decoder) {
        if (capacity <= 0) throw new IllegalArgumentException("Positive palette capacity required");
        this.capacity = capacity; this.decoder = Objects.requireNonNull(decoder);
    }
    public T get(String state) {
        Objects.requireNonNull(state);
        T value = values.get(state);
        if (value != null) return value;
        value = Objects.requireNonNull(decoder.apply(state), "Decoded area state is required");
        if (values.size() < capacity) values.put(state,value);
        return value;
    }
}
