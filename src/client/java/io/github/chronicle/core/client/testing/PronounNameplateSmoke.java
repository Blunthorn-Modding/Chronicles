package io.github.chronicle.core.client.testing;

import com.google.gson.JsonObject;
import io.github.chronicle.core.network.ProfilePayloads;
import io.github.chronicle.core.server.Profiles;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.util.ScreenshotRecorder;

/** Opt-in real two-client nameplate probe, restricted to a marked disposable localhost fixture. */
public final class PronounNameplateSmoke {
    private static final boolean TAB = System.getenv("CHRONICLE_TAB_NAMES_SMOKE") != null;
    private static PronounNameplateSmoke instance;
    private static final UUID SUBJECT = UUID.nameUUIDFromBytes("OfflinePlayer:PronounSubject".getBytes(StandardCharsets.UTF_8));
    private final Path output;
    private final boolean subject;
    private final long deadline = System.nanoTime() + 240_000_000_000L;
    private boolean connecting, finished, capturing;
    private String sent = "", completed = "", observedPronouns = "", observedName = "";
    private String tabObservation = "";
    private boolean observedVisible;
    private int observedFrames, stableTicks;

    private PronounNameplateSmoke(Path output, boolean subject) { this.output = output; this.subject = subject; }

    public static void register() {
        String out = System.getenv("CHRONICLE_PRONOUN_SMOKE");
        if (out == null) return;
        Path server = Path.of(System.getenv("CHRONICLE_PRONOUN_SERVER_DIR")).toAbsolutePath().normalize();
        Path output = Path.of(out).toAbsolutePath().normalize();
        if (!Files.isRegularFile(server.resolve(".pronoun-nameplate-fixture")) || output.startsWith(server)
                || !"127.0.0.1:25579".equals(System.getenv("CHRONICLE_PRONOUN_ENDPOINT"))) {
            throw new IllegalStateException("Nameplate smoke requires a marked disposable fixture and localhost endpoint.");
        }
        String role = System.getenv("CHRONICLE_PRONOUN_ROLE");
        if (!"subject".equals(role) && !"observer".equals(role)) throw new IllegalArgumentException("Invalid nameplate smoke role.");
        instance = new PronounNameplateSmoke(output, "subject".equals(role));
        ClientTickEvents.END_CLIENT_TICK.register(instance::tick);
    }

    public static void observe(PlayerEntityRenderState state, String pronouns, boolean visible) {
        var probe = instance;
        if (probe == null || probe.subject || probe.finished) return;
        var client = MinecraftClient.getInstance();
        var player = client.world == null ? null : client.world.getPlayerByUuid(SUBJECT);
        if (player == null || player.getId() != state.id) return;
        probe.observedPronouns = pronouns;
        probe.observedName = state.displayName == null ? "" : state.displayName.getString();
        probe.observedVisible = visible;
        probe.observedFrames++;
    }

    private void tick(MinecraftClient client) {
        if (finished) return;
        try {
            if (System.nanoTime() > deadline) throw new IllegalStateException("Timed out waiting for nameplate phase.");
            if (client.currentScreen instanceof AccessibilityOnboardingScreen && client.getOverlay() == null) {
                client.options.onboardAccessibility = false;
                client.options.write();
                client.setScreen(new TitleScreen());
            }
            if (client.world == null) {
                if (!connecting && client.getOverlay() == null && client.currentScreen instanceof TitleScreen) {
                    connecting = true;
                    String address = "127.0.0.1:25579";
                    ConnectScreen.connect(client.currentScreen, client, ServerAddress.parse(address),
                            new ServerInfo("Disposable nameplate test", address, ServerInfo.ServerType.OTHER), false, null);
                }
                return;
            }
            String phase = Files.readString(output.resolve("phase.txt")).strip();
            if (phase.equals("stop")) { finished = true; client.scheduleStop(); return; }
            if (subject) { sendProfile(phase); return; }
            if (TAB) { tab(client, phase); return; }
            client.options.hudHidden = phase.equals("hud");
            if (phase.equals(completed) || capturing || client.player == null || observedFrames == 0) return;
            String expected = switch (phase) { case "initial" -> "they/them"; case "edit" -> "she/her"; case "clear" -> ""; default -> "he/him"; };
            boolean visible = !expected.isEmpty() && !phase.equals("hidden") && !phase.equals("hud");
            var target = client.world.getPlayerByUuid(SUBJECT);
            boolean matches = target != null && Profiles.clientPronouns(SUBJECT).equals(expected)
                    && target.getDisplayName().getString().equals("Rowan Vale") && observedPronouns.equals(expected)
                    && observedVisible == visible && (!visible || observedName.equals("Rowan Vale"));
            stableTicks = matches ? stableTicks + 1 : 0;
            if (stableTicks < 15) return;
            capturing = true;
            String name = phase + ".png";
            ScreenshotRecorder.saveScreenshot(output.toFile(), name, client.getFramebuffer(), 1, ignored -> client.execute(() -> {
                try {
                    if (!Files.isRegularFile(output.resolve("screenshots").resolve(name))) throw new IllegalStateException("Screenshot missing.");
                    var result = new JsonObject();
                    result.addProperty("result", "PASS"); result.addProperty("phase", phase);
                    result.addProperty("pronouns", observedPronouns); result.addProperty("visible", observedVisible);
                    result.addProperty("displayName", observedName); result.addProperty("renderedFrames", observedFrames);
                    Files.writeString(output.resolve(phase + ".json"), result.toString() + "\n");
                    completed = phase; stableTicks = 0; capturing = false;
                } catch (Exception failure) { fail(client, failure); }
            }));
        } catch (Exception failure) { fail(client, failure); }
    }

    private void tab(MinecraftClient client, String phase) throws Exception {
        if (phase.equals(completed) || capturing || client.player == null) return;
        client.options.playerListKey.setPressed(true);
        var entry = client.getNetworkHandler().getPlayerListEntry(SUBJECT);
        var ownEntry = client.getNetworkHandler().getPlayerListEntry(client.player.getUuid());
        if (entry == null || ownEntry == null) return;
        if (phase.equals("custom")) entry.setDisplayName(net.minecraft.text.Text.literal("External list label"));
        else if (completed.equals("custom")) entry.setDisplayName(null);
        var label = client.inGameHud.getPlayerListHud().getPlayerName(entry);
        String base = phase.equals("fallback") ? "PronounSubject" : phase.equals("initial") ? "Rowan Vale" : "Eira North";
        boolean crew = java.util.Set.of("team", "team_edit", "spectator", "normal", "far").contains(phase);
        String expected = phase.equals("custom") ? "External list label" : crew ? (phase.equals("team") ? "[Crew] " : "[Captain] ") + base + " *" : base;
        int expectedColor = crew ? (phase.equals("team") ? net.minecraft.util.Formatting.AQUA : net.minecraft.util.Formatting.GOLD).getColorValue() : -1;
        int color = label.getStyle().getColor() == null ? -1 : label.getStyle().getColor().getRgb();
        var result = new JsonObject(); result.addProperty("phase", phase);
        result.addProperty("tabName", label.getString()); result.addProperty("expected", expected);
        result.addProperty("cachedName", Profiles.clientDisplayName(SUBJECT, net.minecraft.text.Text.empty()).getString());
        result.addProperty("color", color); result.addProperty("italic", label.getStyle().isItalic());
        result.addProperty("entityPresent", client.world.getPlayerByUuid(SUBJECT) != null);
        String observation = result.toString();
        if (!observation.equals(tabObservation)) { Files.writeString(output.resolve("tab-observed.json"), observation); tabObservation = observation; }
        boolean matches = label.getString().equals(expected) && color == expectedColor
                && label.getStyle().isItalic() == phase.equals("spectator")
                && client.inGameHud.getPlayerListHud().getPlayerName(ownEntry).getString().equals("PronounObserver")
                && (!phase.equals("far") || client.world.getPlayerByUuid(SUBJECT) == null);
        stableTicks = matches ? stableTicks + 1 : 0;
        if (stableTicks < 15) return;
        capturing = true;
        String name = phase + ".png";
        ScreenshotRecorder.saveScreenshot(output.toFile(), name, client.getFramebuffer(), 1, ignored -> client.execute(() -> {
            try {
                if (!Files.isRegularFile(output.resolve("screenshots").resolve(name))) throw new IllegalStateException("Screenshot missing");
                result.addProperty("result", "PASS");
                Files.writeString(output.resolve(phase + ".json"), result.toString());
                completed = phase; stableTicks = 0; capturing = false;
            } catch (Exception failure) { fail(client, failure); }
        }));
    }

    private void sendProfile(String phase) {
        if (phase.equals(sent) || !ClientPlayNetworking.canSend(ProfilePayloads.Save.ID)) return;
        int revision = switch (phase) { case "initial" -> 0; case "edit" -> 1; case "clear" -> 2; case "restore" -> 3; default -> -1; };
        if (revision < 0) return;
        String value = switch (phase) { case "initial" -> "they/them"; case "edit" -> "she/her"; case "clear" -> ""; default -> "he/him"; };
        ClientPlayNetworking.send(new ProfilePayloads.Save(revision, TAB && !phase.equals("initial") ? "Eira North" : "Rowan Vale", value, "Public nameplate test card."));
        sent = phase;
    }

    private void fail(MinecraftClient client, Exception failure) {
        finished = true;
        try {
            var result = new JsonObject(); result.addProperty("result", "FAIL"); result.addProperty("detail", failure.toString());
            Files.writeString(output.resolve(subject ? "subject-failure.json" : "observer-failure.json"), result.toString());
        } catch (Exception ignored) { }
        client.scheduleStop();
    }
}
