package io.github.chronicle.core.areas;

import org.junit.jupiter.api.Test;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class AreaPaletteTest {
    @Test void decodingScalesWithDistinctStatesNotSixteenThousandPositions() {
        var decodes = new AtomicInteger();
        var palette = new AreaPalette<>(65536, value -> { decodes.incrementAndGet(); return new String(value); });
        Object stone = palette.get("stone");
        for (int i=0;i<16000;i++) assertSame(stone, palette.get("stone"));
        assertEquals("air", palette.get("air"));
        assertEquals(2, decodes.get());
    }
    @Test void distinctPropertiesRemainDistinct() {
        var palette = new AreaPalette<>(16, value -> value);
        assertNotEquals(palette.get("stairs[facing=east]"), palette.get("stairs[facing=west]"));
    }
    @Test void aFailedDecodeIsNotPublishedIntoTheCache() {
        var decodes = new AtomicInteger();
        var palette = new AreaPalette<>(16, value -> {
            if (decodes.incrementAndGet()==1) throw new IllegalArgumentException("invalid evidence");
            return value;
        });
        assertThrows(IllegalArgumentException.class, () -> palette.get("state"));
        assertEquals("state",palette.get("state"));
        assertEquals(2,decodes.get());
    }
    @Test void overflowingCacheKeepsCorrectValuesWithoutUnboundedRetention() {
        var decodes = new AtomicInteger();
        var palette = new AreaPalette<>(1, value -> { decodes.incrementAndGet(); return value; });
        assertEquals("a",palette.get("a"));
        assertEquals("b",palette.get("b"));
        assertEquals("a",palette.get("a"));
        assertEquals("b",palette.get("b"));
        assertEquals(3,decodes.get());
    }
}
