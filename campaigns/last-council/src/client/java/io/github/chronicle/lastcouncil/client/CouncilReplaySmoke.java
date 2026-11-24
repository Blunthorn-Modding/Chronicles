package io.github.chronicle.lastcouncil.client;

import com.google.gson.JsonObject;
import io.github.chronicle.core.client.CoreMenuScreen;
import io.github.chronicle.lastcouncil.network.CouncilPayloads;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Native client proof for a fresh catalogue and a replay on the same connection. */
final class CouncilReplaySmoke {
    private static final Set<String> HOUSES = Set.of(
            "harrowmere", "brackenholt", "morcant", "rooke", "tern", "marwick", "keld", "talvern",
            "ormont", "bellayne", "veyne", "avenor", "caldren", "durnholt", "selwyn", "wrenford");
    private static CouncilReplaySmoke instance;

    private final Path output;
    private final boolean fresh;
    private final long deadline = System.nanoTime() + 150_000_000_000L;
    private boolean connecting, done;
    private int step;
    private ClientPlayNetworkHandler connection;
    private UUID request;
    private CouncilPayloads.PersonalView houses;

    private CouncilReplaySmoke(Path output, boolean fresh) {
        this.output = output;
        this.fresh = fresh;
    }

    static void register() {
        String file = System.getenv("CHRONICLE_REPLAY_SMOKE");
        if (file == null) return;
        Path world = Path.of(System.getenv("CHRONICLE_REPLAY_ROOT")).toAbsolutePath().normalize();
        if (world.getParent() == null || !world.getParent().getFileName().toString().equals("test-runs")
                || !Files.isRegularFile(world.resolve(".council-live-replay-fixture"))) {
            throw new IllegalStateException("Replay smoke requires a disposable fixture.");
        }
        instance = new CouncilReplaySmoke(Path.of(file), "fresh".equals(System.getenv("CHRONICLE_REPLAY_MODE")));
        ClientTickEvents.END_CLIENT_TICK.register(instance::tick);
    }

    static void accept(CouncilPayloads.PersonalView view) {
        if (instance != null && view.request().equals(instance.request)) instance.houses = view;
    }

    private void tick(MinecraftClient client) {
        if (done) return;
        try {
            require(System.nanoTime() < deadline, "Replay smoke timed out at step " + step);
            if (client.player == null && client.getOverlay() == null) {
                if (client.currentScreen instanceof AccessibilityOnboardingScreen) client.setScreen(new TitleScreen());
                if (!connecting && client.currentScreen instanceof TitleScreen) {
                    connecting = true;
                    String address = "127.0.0.1:25576";
                    ConnectScreen.connect(client.currentScreen, client, ServerAddress.parse(address),
                            new ServerInfo("Replay smoke", address, ServerInfo.ServerType.OTHER), false, null);
                }
                require(connection == null, "Replay disconnected the player.");
                return;
            }
            if (client.player == null || !ClientPlayNetworking.canSend(CouncilPayloads.PersonalRequest.ID)) return;
            if (connection == null) connection = client.getNetworkHandler();
            require(connection == client.getNetworkHandler(), "Replay created another connection.");
            switch (step) {
                case 0 -> { requestHouses(); step++; }
                case 1 -> {
                    if (houses == null) return;
                    checkHouses();
                    if (fresh) {
                        require(!houses.castIssued() && houses.ownHouse().isBlank(), "Fresh player has assigned papers.");
                        finish(client, null);
                        return;
                    }
                    require(houses.castIssued() && !houses.ownHouse().isBlank(), "The first run needs a committed cast.");
                    connection.sendChatCommand("chronicle");
                    step++;
                }
                case 2 -> {
                    if (!(client.currentScreen instanceof CoreMenuScreen menu) || menu.pending()) return;
                    menu.selectForTest("replay");
                    step++;
                }
                case 3 -> {
                    if (!(client.currentScreen instanceof CoreMenuScreen menu) || menu.pending()
                            || !menu.state().selected().equals("replay")) return;
                    require(menu.triggerForTest("Review reset"), "Replay review button unavailable.");
                    require(menu.triggerForTest("Confirm: Prepare replay"), "Replay confirmation button unavailable.");
                    step++;
                }
                case 4 -> {
                    if (!(client.currentScreen instanceof CoreMenuScreen menu) || menu.pending()) return;
                    require(menu.state().session() == 0 && menu.state().phase().equalsIgnoreCase("INACTIVE"), menu.state().message());
                    requestHouses();
                    step++;
                }
                case 5 -> {
                    if (houses == null) return;
                    checkHouses();
                    require(!houses.castIssued() && houses.ownHouse().isBlank(), "Previous assignment still visible.");
                    finish(client, null);
                }
                default -> throw new IllegalStateException("Unexpected replay test step.");
            }
        } catch (Exception failure) { finish(client, failure.toString()); }
    }

    private void requestHouses() {
        houses = null;
        request = UUID.randomUUID();
        ClientPlayNetworking.send(new CouncilPayloads.PersonalRequest(request, CouncilPayloads.Section.INFORMATION, 0));
    }

    private void checkHouses() {
        var ids = houses.houses().stream().map(CouncilPayloads.PublicHouse::id).collect(Collectors.toSet());
        require(houses.houses().size() == HOUSES.size()
                && HOUSES.stream().allMatch(name -> ids.contains("last_council:" + name)), "Unexpected House directory: " + ids);
    }

    private void finish(MinecraftClient client, String error) {
        done = true;
        var result = new JsonObject();
        result.addProperty("result", error == null ? "PASS" : "FAIL");
        result.addProperty("detail", error == null ? fresh ? "Fresh world returned 16 Houses."
                : "The replay button reset the campaign and retained the same player connection and 16 Houses." : error);
        try { Files.writeString(output, result + "\n"); }
        catch (Exception failure) { throw new IllegalStateException("Could not write replay test result.", failure); }
        finally { client.scheduleStop(); }
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new IllegalStateException(message);
    }
}
