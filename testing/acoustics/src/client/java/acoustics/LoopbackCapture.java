package acoustics;

import de.maxhenkel.voicechat.plugins.ClientPluginManager;
import de.maxhenkel.voicechat.voice.client.SoundManager;
import de.maxhenkel.voicechat.voice.client.speaker.SpeakerException;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.ALC;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.ALCapabilities;
import org.lwjgl.openal.EXTThreadLocalContext;
import org.lwjgl.openal.SOFTLoopback;
import org.lwjgl.system.MemoryStack;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** Test-only OpenAL Soft output. This never opens a system recording device. */
public final class LoopbackCapture {
    private static final Object LOCK = new Object();
    private static final int RATE = 48000;
    private static final int FRAMES = 480;
    private static final int MAX_BYTES = RATE * 2 * 2 * 120;
    private static volatile boolean running;
    private static volatile long device;
    private static Thread renderer;
    private static SoundManager manager;
    private static ByteArrayOutputStream recording;
    private static Path destination;
    private static boolean overflow;

    private LoopbackCapture() {}

    public static boolean enabled() {
        String root = System.getenv("ACOUSTICS_TEST_ROOT");
        return root != null && !root.isBlank() && Files.isRegularFile(Path.of(root).resolve(".acoustics-fixture"));
    }

    public static SoundManager createManager(String name) throws SpeakerException {
        if (!enabled()) throw new SpeakerException("Acoustics fixture marker missing");
        synchronized (LOCK) {
            if (device != 0) throw new SpeakerException("Loopback device already active");
            long opened = 0, context = 0;
            boolean handedOff = false;
            try {
                opened = SOFTLoopback.alcLoopbackOpenDeviceSOFT((CharSequence) null);
                if (opened == 0 || !SOFTLoopback.alcIsRenderFormatSupportedSOFT(opened, RATE, SOFTLoopback.ALC_STEREO_SOFT, SOFTLoopback.ALC_SHORT_SOFT))
                    throw new SpeakerException("OpenAL loopback stereo 48 kHz unavailable");
                try (MemoryStack stack = MemoryStack.stackPush()) {
                    IntBuffer attrs = stack.ints(ALC10.ALC_FREQUENCY, RATE, SOFTLoopback.ALC_FORMAT_CHANNELS_SOFT,
                            SOFTLoopback.ALC_STEREO_SOFT, SOFTLoopback.ALC_FORMAT_TYPE_SOFT, SOFTLoopback.ALC_SHORT_SOFT, 0);
                    context = ALC10.alcCreateContext(opened, attrs);
                }
                if (context == 0 || !EXTThreadLocalContext.alcSetThreadContext(context))
                    throw new SpeakerException("Failed to create loopback context");
                ALCapabilities caps = AL.createCapabilities(ALC.createCapabilities(opened));
                ClientPluginManager.instance().onCreateALContext(context, opened);
                SoundManager result = new SoundManager(name, opened, context, caps, 1F);
                device = opened;
                manager = result;
                running = true;
                renderer = new Thread(LoopbackCapture::render, "acoustics-loopback");
                renderer.setDaemon(true);
                renderer.start();
                handedOff = true;
                return result;
            } catch (SpeakerException e) {
                throw e;
            } catch (Throwable e) {
                throw new SpeakerException("Failed to initialize loopback", e);
            } finally {
                EXTThreadLocalContext.alcSetThreadContext(0);
                AL.setCurrentThread(null);
                if (!handedOff) {
                    if (context != 0) ALC10.alcDestroyContext(context);
                    if (opened != 0) ALC10.alcCloseDevice(opened);
                }
            }
        }
    }

    private static void render() {
        short[] samples = new short[FRAMES * 2];
        long next = System.nanoTime();
        while (running) {
            SOFTLoopback.alcRenderSamplesSOFT(device, samples, FRAMES);
            synchronized (LOCK) {
                if (recording != null) {
                    if (recording.size() + samples.length * 2 > MAX_BYTES) overflow = true;
                    else for (short sample : samples) { recording.write(sample & 255); recording.write((sample >>> 8) & 255); }
                }
            }
            next += 10_000_000L;
            long delay = next - System.nanoTime();
            if (delay > 0) {
                try { Thread.sleep(delay / 1_000_000L, (int) (delay % 1_000_000L)); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
            } else if (delay < -100_000_000L) next = System.nanoTime();
        }
    }

    public static void begin(Path wav) {
        synchronized (LOCK) {
            if (!enabled() || !running) throw new IllegalStateException("Loopback fixture is not active");
            if (recording != null) throw new IllegalStateException("Capture already active");
            destination = wav;
            recording = new ByteArrayOutputStream();
            overflow = false;
        }
    }

    public static Map<String, Object> end() throws IOException {
        byte[] bytes;
        Path wav;
        boolean truncated;
        synchronized (LOCK) {
            if (recording == null) throw new IllegalStateException("No capture active");
            bytes = recording.toByteArray();
            wav = destination;
            truncated = overflow;
            recording = null;
            destination = null;
        }
        int peak = 0;
        for (int i = 0; i < bytes.length; i += 2) peak = Math.max(peak, Math.abs((int) (short) ((bytes[i] & 255) | (bytes[i + 1] << 8))));
        Path parent = wav.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        AudioFormat format = new AudioFormat(RATE, 16, 2, true, false);
        try (AudioInputStream stream = new AudioInputStream(new ByteArrayInputStream(bytes), format, bytes.length / 4)) {
            AudioSystem.write(stream, AudioFileFormat.Type.WAVE, wav.toFile());
        }
        return Map.of("frames", bytes.length / 4, "samples", bytes.length / 2, "peak", peak, "truncated", truncated, "path", wav.toString());
    }

    public static void reloadReverb() {
        SoundManager current;
        synchronized (LOCK) { current = manager; }
        if (current == null) throw new IllegalStateException("Loopback manager is not active");
        java.util.concurrent.atomic.AtomicBoolean invoked = new java.util.concurrent.atomic.AtomicBoolean();
        java.util.concurrent.atomic.AtomicReference<Throwable> failure = new java.util.concurrent.atomic.AtomicReference<>();
        // A fresh thread prevents SoundManager.closeContext() from clearing the caller's AL context.
        Thread thread = new Thread(() -> {
            try {
                current.runInContext(Runnable::run, () -> {
                    invoked.set(true);
                    com.sonicether.soundphysics.SoundPhysics.syncReverbParams();
                });
            } catch (Throwable e) { failure.set(e); }
        }, "acoustics-reverb-config");
        thread.setDaemon(true);
        thread.start();
        try { thread.join(); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IllegalStateException(e); }
        if (failure.get() != null) throw new IllegalStateException("Reverb update failed", failure.get());
        if (!invoked.get()) throw new IllegalStateException("Failed to make loopback context current");
    }

    public static long device() { return device; }

    public static void beforeClose(SoundManager closing) {
        synchronized (LOCK) { if (manager != closing) return; }
        shutdown();
    }

    public static void shutdown() {
        Thread thread;
        synchronized (LOCK) { running = false; thread = renderer; }
        if (thread != null && thread != Thread.currentThread()) {
            thread.interrupt();
            try { thread.join(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IllegalStateException(e); }
        }
        synchronized (LOCK) { renderer = null; device = 0; manager = null; }
    }
}
