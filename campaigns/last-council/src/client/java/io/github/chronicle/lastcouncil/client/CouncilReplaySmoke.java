package io.github.chronicle.lastcouncil.client;

import com.google.gson.JsonObject;
import io.github.chronicle.core.client.CoreMenuScreen;
import io.github.chronicle.core.network.ProfilePayloads;
import io.github.chronicle.lastcouncil.network.CouncilPayloads;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextWidget;
import net.minecraft.client.input.MouseInput;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.decoration.painting.PaintingEntity;
import net.minecraft.util.Atlases;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.HashSet;
import java.util.UUID;
import java.util.stream.Collectors;

/** Native client proof for a fresh catalogue and a replay on the same connection. */
final class CouncilReplaySmoke {
    private static final Set<String> HOUSES = Set.of(
            "harrowmere", "brackenholt", "morcant", "rooke", "tern", "marwick", "keld", "talvern",
            "ormont", "bellayne", "veyne", "avenor", "caldren", "durnholt", "selwyn", "wrenford");
    private static final Identifier PAINTING = Identifier.of("last_council", "the_last_council");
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
                        openDirectory(client);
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
                    openDirectory(client);
                }
                case 6 -> {
                    if (!(client.currentScreen instanceof PersonalScreen screen)) return;
                    press(screen, "Other houses");
                    step++;
                }
                case 7 -> {
                    if (!(client.currentScreen instanceof PersonalScreen screen) || visibleHouses(screen).isEmpty()) return;
                    checkPages(screen);
                    if (fresh) {
                        finish(client, null);
                        return;
                    }
                    screen.close();
                    connection.sendChatCommand("chronicle session building on");
                    connection.sendChatCommand("item replace entity @s hotbar.0 with minecraft:painting[minecraft:painting/variant=\"last_council:the_last_council\"]");
                    step++;
                }
                case 8 -> {
                    var variant = client.player.getMainHandStack().get(DataComponentTypes.PAINTING_VARIANT);
                    if (variant == null) return;
                    require(variant.value().assetId().equals(PAINTING), "The painting item has the wrong image.");
                    var wall = new BlockPos(0, 66, -3);
                    client.interactionManager.interactBlock(client.player, Hand.MAIN_HAND,
                            new BlockHitResult(new Vec3d(.5, 66.5, -2), Direction.SOUTH, wall, false));
                    step++;
                }
                case 9 -> {
                    var paintings = client.world.getEntitiesByClass(PaintingEntity.class,
                            client.player.getBoundingBox().expand(8), painting -> painting.getVariant().value().assetId().equals(PAINTING));
                    if (paintings.isEmpty()) return;
                    var painting = paintings.getFirst().getVariant().value();
                    require(painting.width() == 5 && painting.height() == 4, "Wrong painting size.");
                    var sprite = client.getAtlasManager().getAtlasTexture(Atlases.PAINTINGS).getSprite(PAINTING).getContents();
                    require(sprite.getId().equals(PAINTING) && sprite.getWidth() == 2048 && sprite.getHeight() == 1536,
                            "The supplied painting texture did not load.");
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

    private void openDirectory(MinecraftClient client) {
        ClientPlayNetworking.send(new ProfilePayloads.Request(client.player.getUuid()));
        step = 6;
    }

    private static void checkPages(PersonalScreen screen) {
        Set<String> first = visibleHouses(screen);
        Set<String> visited = new HashSet<>();
        while (true) {
            Set<String> visible = visibleHouses(screen);
            require(visible.stream().noneMatch(visited::contains), "A House appeared on two pages.");
            visited.addAll(visible);
            var range = screen.children().stream().filter(TextWidget.class::isInstance).map(TextWidget.class::cast)
                    .map(widget -> widget.getMessage().getString()).findFirst().orElse("");
            require(range.endsWith(" of 16"), "The directory footer should show the total.");
            if (!button(screen, "Next").active) break;
            press(screen, "Next");
        }
        require(visited.size() == HOUSES.size(), "Paging did not cover all 16 Houses.");
        while (button(screen, "Previous").active) press(screen, "Previous");
        require(visibleHouses(screen).equals(first), "Previous did not return to the first page.");
    }

    private static Set<String> visibleHouses(PersonalScreen screen) {
        return screen.children().stream().filter(ButtonWidget.class::isInstance).map(ButtonWidget.class::cast)
                .map(widget -> widget.getMessage().getString().replaceFirst("^> ", ""))
                .filter(label -> label.startsWith("House ")).collect(Collectors.toSet());
    }

    private static ButtonWidget button(PersonalScreen screen, String label) {
        return screen.children().stream().filter(ButtonWidget.class::isInstance).map(ButtonWidget.class::cast)
                .filter(widget -> widget.getMessage().getString().equals(label)).findFirst().orElseThrow();
    }

    private static void press(PersonalScreen screen, String label) {
        ButtonWidget button = button(screen, label);
        require(button.active, "Button unavailable: " + label);
        button.onPress(new MouseInput(0, 0));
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
        result.addProperty("detail", error == null ? fresh ? "Fresh world returned 16 Houses on disjoint pages."
                : "Replay retained the same connection. All 16 Houses paged without overlap and the original PNG rendered on a placed 5×4 painting." : error);
        try { Files.writeString(output, result + "\n"); }
        catch (Exception failure) { throw new IllegalStateException("Could not write replay test result.", failure); }
        finally { client.scheduleStop(); }
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new IllegalStateException(message);
    }
}
