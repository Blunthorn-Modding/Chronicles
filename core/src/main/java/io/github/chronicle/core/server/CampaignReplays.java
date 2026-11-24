package io.github.chronicle.core.server;

import io.github.chronicle.core.ChronicleCore;
import io.github.chronicle.core.campaign.ReplayContents;
import io.github.chronicle.core.campaign.ReplayReset;
import io.github.chronicle.core.campaign.SessionPhase;
import io.github.chronicle.core.persistence.AtomicDataFile;
import io.github.chronicle.core.scenario.ScenarioEventTemplates;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.WorldSavePath;
import net.minecraft.world.GameMode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/** Scenario opt-in to the stopped-world replay workflow. */
public final class CampaignReplays {
    private static final String HOLD = "campaign-replay";
    private static final String WAITING = "Replay scheduled. Close and reopen the world, or stop and restart the server.";
    private static final String RECOVER = "Finish pending Chronicle operations before preparing a replay.";
    private static final ArrayList<Plan> PLANS = new ArrayList<>();

    public record Plan(BooleanSupplier enabled, Predicate<MinecraftServer> ready, ScenarioArchive archive) { }

    @FunctionalInterface
    public interface ScenarioArchive {
        Set<UUID> prepare(Path previous, Path next) throws IOException;
    }

    private CampaignReplays() { }

    public static void enable(Plan plan) { PLANS.add(plan); }

    public static void register() {
        ServerLifecycleEvents.SERVER_STARTING.register(CampaignReplays::startup);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> restoreMode(server, handler.player));
    }

    private static Plan plan() {
        return PLANS.stream().filter(plan -> plan.enabled().getAsBoolean()).reduce((first, second) -> {
            throw new IllegalStateException("Several installed mechanics have conflicting replay plans.");
        }).orElse(null);
    }

    public static boolean available() { return plan() != null; }

    public static boolean scheduled(MinecraftServer server) {
        try { return ReplayReset.pending(root(server)) != null; }
        catch (IOException error) { throw new IllegalStateException("Replay request is unreadable. Inspect the save before continuing.", error); }
    }

    public static String problem(MinecraftServer server) {
        Plan plan = plan();
        if (plan == null) return "Replay is unavailable for this scenario.";
        if (scheduled(server)) return WAITING;
        if (ChronicleRuntime.service(server).state().phase() != SessionPhase.ENDED) return "Finish play before preparing a replay.";
        if (SessionBuilding.enabled(server)) return "Disable Building Mode before preparing a replay.";
        if (RuntimeHolds.reason(server) != null || EventRuntime.hasPending(server) || Departures.pending(server)
                || !AreaChanges.ready(server) || AreaChanges.busy(server) || WorldAreaOperations.busy(server)
                || !plan.ready().test(server)) return RECOVER;
        return "";
    }

    public static String prepare(ServerCommandSource source) throws IOException {
        if (!source.hasPermissionLevel(2)) throw new IllegalStateException("Replay requires operator permission level 2.");
        MinecraftServer server = source.getServer();
        String problem = problem(server);
        if (!problem.isEmpty()) throw new IllegalStateException(problem);
        UUID id = ReplayReset.schedule(root(server));
        RuntimeHolds.hold(server, HOLD, WAITING);
        ChronicleCore.LOGGER.info("Chronicle replay {} scheduled by {}", id, source.getName());
        return WAITING;
    }

    public static void requireNoReplay(MinecraftServer server) {
        if (scheduled(server)) throw new IllegalStateException(WAITING);
    }

    private static void startup(MinecraftServer server) {
        Path world = root(server);
        try {
            if (ReplayReset.pending(world) == null) return;
            Plan plan = plan();
            if (plan == null) throw new IOException("Restore the scenario's replay support before opening this world.");
            UUID replay = ReplayReset.apply(world, (previous, next, id) -> {
                checkScenarioIdentity(world);
                Map<String, Boolean> initial = ScenarioAuthoringProfiles.active().map(p -> p.content().flags())
                        .orElseGet(ScenarioEventTemplates::flags);
                Set<UUID> modes = new HashSet<>(readModes(modeFile(previous)));
                modes.addAll(ReplayContents.write(previous, next, id, initial));
                modes.addAll(plan.archive().prepare(previous, next));
                AtomicDataFile destination = modeFile(next);
                destination.load();
                saveModes(destination, modes);
            });
            ChronicleCore.LOGGER.info("Chronicle replay {} ready. Previous run archived in chronicle-replays/{}/previous-run", replay, replay);
        } catch (IOException | RuntimeException failure) {
            throw new IllegalStateException("Chronicle replay could not finish; preserve the replay request and archive.", failure);
        }
    }

    private static void restoreMode(MinecraftServer server, ServerPlayerEntity player) {
        var file = modeFile(root(server).resolve("chronicle"));
        try {
            Set<UUID> modes = readModes(file);
            if (!modes.remove(player.getUuid())) return;
            if (player.isSpectator()) {
                GameMode fallback = server.getDefaultGameMode();
                GameMode previous = player.interactionManager.getPreviousGameMode();
                GameMode restored = previous != null && previous != GameMode.SPECTATOR ? previous
                        : fallback != GameMode.SPECTATOR ? fallback : GameMode.SURVIVAL;
                if (!player.changeGameMode(restored)) return;
                server.getPlayerManager().saveAllPlayerData();
            }
            saveModes(file, modes);
        } catch (IOException | RuntimeException failure) {
            ChronicleCore.LOGGER.error("Could not resolve replay spectator restoration for {}", player.getUuid(), failure);
        }
    }

    private static Path root(MinecraftServer server) { return server.getSavePath(WorldSavePath.ROOT); }

    private static AtomicDataFile modeFile(Path chronicle) {
        return new AtomicDataFile(chronicle.resolve("replay-player-modes"), 256 * 1024);
    }

    private static Set<UUID> readModes(AtomicDataFile file) throws IOException {
        Set<UUID> players = new TreeSet<>();
        byte[] bytes = file.load();
        if (bytes == null) return players;
        String text = new String(bytes, StandardCharsets.US_ASCII);
        if (!text.startsWith("1\n") || !text.endsWith("\n")) throw new IOException("Invalid replay player restoration file.");
        try {
            for (String line : text.substring(2).lines().toList()) {
                UUID id = UUID.fromString(line);
                if (!line.equals(id.toString()) || !players.add(id)) throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException invalid) { throw new IOException("Invalid replay player entry.", invalid); }
        return players;
    }

    private static void saveModes(AtomicDataFile file, Set<UUID> players) throws IOException {
        StringBuilder out = new StringBuilder("1\n");
        players.stream().sorted().forEach(id -> out.append(id).append('\n'));
        file.save(out.toString().getBytes(StandardCharsets.US_ASCII));
    }

    private static void checkScenarioIdentity(Path world) throws IOException {
        io.github.chronicle.core.scenario.ScenarioProfileContentStore.checkWorld(world, ScenarioAuthoringProfiles.active().orElse(null));
        byte[] selection = new AtomicDataFile(world.resolve("chronicle/scenario-selection.json"), 4096).load();
        if (selection != null && !PackagedScenarios.selected().orElse("").equals(
                io.github.chronicle.core.scenario.ScenarioSelection.decode(selection))) {
            throw new IOException("Restore the world's selected scenario before applying its replay.");
        }
    }
}
