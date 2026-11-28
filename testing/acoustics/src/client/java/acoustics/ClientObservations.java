package acoustics;

import de.maxhenkel.voicechat.api.events.ClientReceiveSoundEvent;
import de.maxhenkel.voicechat.api.events.ClientVoicechatConnectionEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.OpenALSoundEvent;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.EXTEfx;

import java.util.LinkedHashMap;
import java.util.Map;

/** Counts fixture events and records OpenAL state, never audio data. */
public final class ClientObservations {
    private static final Object LOCK = new Object();
    private static final ThreadLocal<Long> START = new ThreadLocal<>();
    private static boolean active;
    private static long received, processed, totalNanos, maxNanos;
    private static Map<String, Object> first, last;

    private ClientObservations() {}

    public static void register(EventRegistration events) {
        events.registerEvent(ClientVoicechatConnectionEvent.class, event -> {
            if (event.isConnected()) {
                try { Guard.write("voice-ready.json", Map.of("connected", true)); }
                catch (RuntimeException ignored) { }
            }
        });
        events.registerEvent(ClientReceiveSoundEvent.EntitySound.class, event -> countReceived());
        events.registerEvent(ClientReceiveSoundEvent.LocationalSound.class, event -> countReceived());
        events.registerEvent(ClientReceiveSoundEvent.StaticSound.class, event -> countReceived());
        events.registerEvent(OpenALSoundEvent.Pre.class, event -> {
            synchronized (LOCK) { if (active) START.set(System.nanoTime()); else START.remove(); }
        }, Integer.MAX_VALUE);
        events.registerEvent(OpenALSoundEvent.Post.class, event -> {
            Long start = START.get();
            START.remove();
            if (start == null) return;
            long elapsed = System.nanoTime() - start;
            Map<String, Object> state = sourceState(event.getSource());
            synchronized (LOCK) {
                if (!active) return;
                processed++;
                totalNanos += elapsed;
                maxNanos = Math.max(maxNanos, elapsed);
                if (first == null) first = state;
                last = state;
            }
        }, Integer.MIN_VALUE);
    }

    private static void countReceived() {
        synchronized (LOCK) { if (active) received++; }
    }

    private static Map<String, Object> sourceState(int source) {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("source", source);
        state.put("gain", AL10.alGetSourcef(source, AL10.AL_GAIN));
        state.put("max_distance", AL10.alGetSourcef(source, AL10.AL_MAX_DISTANCE));
        state.put("reference_distance",AL10.alGetSourcef(source,AL10.AL_REFERENCE_DISTANCE));
        state.put("rolloff_factor",AL10.alGetSourcef(source,AL10.AL_ROLLOFF_FACTOR));
        state.put("filter_query", "Unavailable: OpenAL does not expose the attached filter for reading");
        return state;
    }

    public static void reset() {
        synchronized (LOCK) {
            received = processed = totalNanos = maxNanos = 0;
            first = last = null;
            active = true;
        }
    }

    public static Map<String, Object> snapshot() {
        synchronized (LOCK) {
            active = false;
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("received_frames", received);
            result.put("processed_frames", processed);
            result.put("mean_ms", processed == 0 ? 0.0 : totalNanos / (double) processed / 1_000_000.0);
            result.put("max_ms", maxNanos / 1_000_000.0);
            result.put("first", first);
            result.put("last", last);
            return result;
        }
    }
}
