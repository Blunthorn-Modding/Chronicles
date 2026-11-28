package acoustics;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.audiosender.AudioSender;
import de.maxhenkel.voicechat.api.opus.OpusEncoder;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.network.ServerPlayerEntity;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public final class FixtureServer implements ModInitializer {
    static volatile VoicechatServerApi voice;
    private static final AtomicBoolean PLAYING = new AtomicBoolean();
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "acoustics-synthetic-sender");
        t.setDaemon(true);
        return t;
    });
    private static String lastId;

    @Override public void onInitialize() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            try {
                Path request = Guard.root().resolve("play.json");
                if (!Files.isRegularFile(request) || PLAYING.get()) return;
                JsonObject json = JsonParser.parseString(Files.readString(request)).getAsJsonObject();
                String id = json.get("id").getAsString();
                if (id.equals(lastId)) return;
                VoicechatServerApi api = voice;
                ServerPlayerEntity player = server.getPlayerManager().getPlayer("AcousticSpeaker");
                if (api == null || player == null) return;
                UUID uuid = player.getUuid();
                boolean overlap = json.has("overlap") && json.get("overlap").getAsBoolean();
                ServerPlayerEntity second = overlap ? server.getPlayerManager().getPlayer("AcousticSecond") : null;
                ServerPlayerEntity third = overlap ? server.getPlayerManager().getPlayer("AcousticThird") : null;
                if (overlap && (second == null || third == null)) return;
                UUID secondId = overlap ? second.getUuid() : null;
                UUID thirdId = overlap ? third.getUuid() : null;
                boolean whisper = json.has("whisper") && json.get("whisper").getAsBoolean();
                if (!PLAYING.compareAndSet(false, true)) return;
                lastId = id;
                WORKER.execute(() -> { if (overlap) playOverlap(api, new UUID[]{uuid, secondId, thirdId}, id, whisper); else play(api, uuid, id, whisper); });
            } catch (Exception e) {
                // An absent marker disables the fixture; malformed input is reported once requested.
                if (System.getenv("ACOUSTICS_TEST_ROOT") != null) {
                    try { Guard.write("failure.json", Map.of("error", e.toString())); } catch (Exception ignored) { }
                }
            }
        });
    }

    private static void play(VoicechatServerApi api, UUID uuid, String id, boolean whisper) {
        AudioSender sender = null;
        OpusEncoder encoder = null;
        boolean registered = false;
        try {
            short[] pcm = readPcm(Guard.root().resolve("speech.wav"));
            VoicechatConnection connection = api.getConnectionOf(uuid);
            if (connection == null) throw new IllegalStateException("Speaker connection unavailable");
            sender = api.createAudioSender(connection).whispering(whisper);
            if (!api.registerAudioSender(sender)) throw new IllegalStateException("AudioSender registration failed; speaker must be online without Voice Chat");
            registered = true;
            if (!sender.canSend()) throw new IllegalStateException("AudioSender cannot send");
            encoder = api.createEncoder();
            int frames = (pcm.length + 959) / 960;
            Guard.write("play-started.json", Map.of("id", id, "frames", frames, "seconds", frames * 0.02, "whisper", whisper));
            long start = System.nanoTime();
            for (int i = 0; i < frames; i++) {
                short[] frame = Arrays.copyOfRange(pcm, i * 960, (i + 1) * 960);
                if (!sender.send(encoder.encode(frame))) throw new IllegalStateException("AudioSender refused frame " + i);
                long remaining = start + (i + 1L) * 20_000_000L - System.nanoTime();
                if (remaining > 0) Thread.sleep(remaining / 1_000_000L, (int) (remaining % 1_000_000L));
            }
            if (!sender.reset()) throw new IllegalStateException("AudioSender reset failed");
            Guard.write("play-finished.json", Map.of("id", id, "frames", frames, "seconds", frames * 0.02, "whisper", whisper));
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            try { Guard.write("failure.json", Map.of("id", id, "error", e.toString())); } catch (Exception ignored) { }
        } finally {
            try {
                if (encoder != null) encoder.close();
            } finally {
                try { if (registered) api.unregisterAudioSender(sender); }
                finally { PLAYING.set(false); }
            }
        }
    }

    private static void playOverlap(VoicechatServerApi api, UUID[] players, String id, boolean whisper) {
        AudioSender[] senders = new AudioSender[3];
        OpusEncoder[] encoders = new OpusEncoder[3];
        try {
            Path root = Guard.root();
            short[] main = readPcm(root.resolve("speech.wav"));
            Path otherFile = root.resolve("speech-other.wav");
            short[] other = Files.isRegularFile(otherFile) ? readPcm(otherFile) : main;
            short[][] pcm = { main, other, main };
            int[] offsets = { 0, 0, 35 };
            int frames = Math.max((main.length + 959) / 960 + offsets[2], (other.length + 959) / 960);
            for (int i = 0; i < 3; i++) {
                VoicechatConnection connection = api.getConnectionOf(players[i]);
                if (connection == null) throw new IllegalStateException("Speaker connection unavailable: " + players[i]);
                AudioSender candidate = api.createAudioSender(connection).whispering(whisper);
                if (!api.registerAudioSender(candidate)) throw new IllegalStateException("AudioSender registration failed: " + players[i]);
                senders[i] = candidate;
                if (!candidate.canSend()) throw new IllegalStateException("AudioSender cannot send: " + players[i]);
                encoders[i] = api.createEncoder();
            }
            Guard.write("play-started.json", Map.of("id", id, "frames", frames, "seconds", frames * 0.02, "whisper", whisper, "senders", 3));
            long start = System.nanoTime();
            for (int frameIndex = 0; frameIndex < frames; frameIndex++) {
                for (int i = 0; i < 3; i++) {
                    int offset = (frameIndex - offsets[i]) * 960;
                    if (offset < 0 || offset >= pcm[i].length) continue;
                    short[] frame = Arrays.copyOfRange(pcm[i], offset, offset + 960);
                    if (!senders[i].send(encoders[i].encode(frame))) throw new IllegalStateException("AudioSender refused frame " + frameIndex);
                }
                long remaining = start + (frameIndex + 1L) * 20_000_000L - System.nanoTime();
                if (remaining > 0) Thread.sleep(remaining / 1_000_000L, (int) (remaining % 1_000_000L));
            }
            for (AudioSender sender : senders) if (!sender.reset()) throw new IllegalStateException("AudioSender reset failed");
            Guard.write("play-finished.json", Map.of("id", id, "frames", frames, "seconds", frames * 0.02, "whisper", whisper, "senders", 3));
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            try { Guard.write("failure.json", Map.of("id", id, "error", e.toString())); } catch (Exception ignored) { }
        } finally {
            for (int i = 0; i < 3; i++) {
                try { if (encoders[i] != null) encoders[i].close(); } catch (Exception ignored) { }
                try { if (senders[i] != null) api.unregisterAudioSender(senders[i]); } catch (Exception ignored) { }
            }
            PLAYING.set(false);
        }
    }
    private static short[] readPcm(Path wav) throws Exception {
        try (AudioInputStream input = AudioSystem.getAudioInputStream(wav.toFile())) {
            AudioFormat target = new AudioFormat(48000F, 16, 1, true, false);
            try (AudioInputStream converted = AudioSystem.getAudioInputStream(target, input)) {
                byte[] bytes = converted.readAllBytes();
                if (bytes.length == 0 || (bytes.length & 1) != 0) throw new IllegalArgumentException("Invalid or empty speech PCM");
                short[] samples = new short[bytes.length / 2];
                for (int i = 0; i < samples.length; i++) samples[i] = (short) ((bytes[2 * i] & 255) | (bytes[2 * i + 1] << 8));
                return samples;
            }
        }
    }
}
