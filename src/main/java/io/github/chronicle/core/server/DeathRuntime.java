package io.github.chronicle.core.server;

import io.github.chronicle.core.ChronicleCore;
import io.github.chronicle.core.death.DeathPolicy;
import io.github.chronicle.core.death.DeathStore;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.WorldSavePath;
import net.minecraft.world.GameMode;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;

/** Server-owned, run-scoped death outcomes. Vanilla still owns inventory loss and respawn screens. */
public final class DeathRuntime {
    private static final String HOLD = "chronicle_core:death";
    private static final long MAX_RECENT_TICKS = 20L * 60L;
    private static final Map<MinecraftServer, Runtime> WORLDS = new IdentityHashMap<>();

    private DeathRuntime() { }

    public static void register() {
        CampaignRuntimeLifecycle.onLoad(DeathRuntime::load);
        CampaignRuntimeLifecycle.onClose(WORLDS::remove);
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damage, blocked) -> {
            if (entity instanceof ServerPlayerEntity player && damage > 0.0F && !blocked) damaged(player, source);
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayerEntity player) died(player, source);
        });
        ServerPlayerEvents.AFTER_RESPAWN.register((old, player, alive) -> {
            clearRecent(player.getEntityWorld().getServer(), player.getUuid());
            enforce(player);
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> enforce(handler.player));
        ServerDisconnects.register((handler, server) -> clearRecent(server, handler.player.getUuid()));
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            Runtime runtime = WORLDS.get(server);
            if (runtime == null) return;
            pruneRecent(server, runtime);
            if (!runtime.records.isEmpty()) for (UUID id : runtime.records.keySet()) enforce(server.getPlayerManager().getPlayer(id));
        });
    }

    private static void load(MinecraftServer server) {
        try {
            var store = new DeathStore(server.getSavePath(WorldSavePath.ROOT).resolve("chronicle"));
            var initial = PackagedScenarios.selected().filter(PackagedScenarios::defaultsFor)
                    .flatMap(io.github.chronicle.core.death.DeathDefaults::forScenario).orElse(null);
            var runtime = new Runtime(store, store.loadPolicy(initial), store.loadOutcomes());
            WORLDS.put(server, runtime);
            // A shutdown between the outcome write and participation update is recoverable.
            if (runtime.records.values().stream().anyMatch(record -> record.outcome() == DeathPolicy.Outcome.PERMANENT)) {
                var play = PlayRuntime.service(server);
                for (var entry : runtime.records.entrySet()) {
                    if (entry.getValue().outcome() == DeathPolicy.Outcome.PERMANENT && play.state().participants().contains(entry.getKey()))
                        play.setParticipant(entry.getKey(), false);
                }
            }
            RuntimeHolds.release(server, HOLD);
        } catch (IOException | RuntimeException error) { fail(server, error); }
    }

    public static DeathPolicy policy(MinecraftServer server) {
        Runtime runtime = WORLDS.get(server);
        return runtime == null ? DeathPolicy.defaults() : runtime.policy;
    }

    public static Map<UUID, DeathStore.Record> records(MinecraftServer server) {
        Runtime runtime = WORLDS.get(server);
        return runtime == null ? Map.of() : runtime.records;
    }

    public static boolean ready(MinecraftServer server) { return WORLDS.containsKey(server); }
    public static boolean excluded(MinecraftServer server, UUID id) { return records(server).containsKey(id); }

    public static void requireParticipation(MinecraftServer server, UUID id) {
        if (excluded(server, id)) throw new IllegalStateException("This character is spectating after death. Review Death.");
    }

    public static void configure(ServerPlayerEntity actor, DeathPolicy value) throws IOException {
        var server = actor.getEntityWorld().getServer();
        if (!actor.getCommandSource().hasPermissionLevel(2) || !AuthoringRuntime.isAuthor(actor)
                || !AuthoringRuntime.editable(server) || RuntimeHolds.reason(server) != null) {
            throw new IllegalStateException("Pause or stop play and enable Editing to change the death policy.");
        }
        Runtime runtime = requireRuntime(server);
        try { runtime.store.savePolicy(value); runtime.policy = value; }
        catch (IOException error) { fail(server, error); throw error; }
    }

    private static void died(ServerPlayerEntity player, DamageSource source) {
        var server = player.getEntityWorld().getServer();
        Runtime runtime = WORLDS.get(server);
        var play = PlayRuntime.available(server);
        if (runtime == null || play == null || SessionGameplay.frozen(server) || AuthoringRuntime.isAuthor(player)
                || !play.participants().contains(player.getUuid()) || player.isSpectator()
                || excluded(server, player.getUuid()) || Departures.departed(server, player.getUuid())) return;
        DeathPolicy.Decision decision = runtime.policy.resolve(condition ->
                DeathConditionMatcher.matches(server, player, source, runtime.recent, condition));
        DeathPolicy.Outcome outcome = server.isHardcore() ? DeathPolicy.Outcome.PERMANENT : decision.outcome();
        clearRecent(server, player.getUuid());
        if (outcome == DeathPolicy.Outcome.RESPAWN) return;
        var record = new DeathStore.Record(outcome, player.getName().getString(), player.interactionManager.getGameMode().asString(),
                server.isHardcore() ? "Vanilla hardcore" : decision.ruleName(), DeathConditionMatcher.causeId(source));
        var next = new HashMap<>(runtime.records);
        next.put(player.getUuid(), record);
        try {
            runtime.store.saveOutcomes(next);
            runtime.records = Map.copyOf(next);
            if (outcome == DeathPolicy.Outcome.PERMANENT) PlayRuntime.service(server).setParticipant(player.getUuid(), false);
            player.sendMessage(Text.literal(outcome == DeathPolicy.Outcome.PERMANENT
                    ? "Your character has died. You may spectate for the remainder of this run."
                    : "You are now a spectator. A game master can restore your participation."), false);
        } catch (IOException | RuntimeException error) {
            // Retain the outcome in memory during the operation hold, even if persistence failed.
            runtime.records = Map.copyOf(next);
            fail(server, error);
        }
    }

    private static void damaged(ServerPlayerEntity player, DamageSource source) {
        var server = player.getEntityWorld().getServer();
        Runtime runtime = WORLDS.get(server);
        var play = PlayRuntime.available(server);
        if (runtime == null || play == null || !player.isAlive() || SessionGameplay.frozen(server) || AuthoringRuntime.isAuthor(player)
                || !play.participants().contains(player.getUuid()) || player.isSpectator()
                || excluded(server, player.getUuid()) || Departures.departed(server, player.getUuid())) return;
        var attacker = DeathConditionMatcher.attacker(player, source, PlayRuntime.elapsedTicks(server));
        if (attacker == null) return;
        Deque<DeathConditionMatcher.RecentAttacker> history = runtime.recent.computeIfAbsent(player.getUuid(), ignored -> new ArrayDeque<>());
        // The entity registry and the finite attacker flags bound distinct signatures. Keep only the newest hit for each.
        history.removeIf(previous -> previous.sameKind(attacker));
        history.addLast(attacker);
    }

    private static void clearRecent(MinecraftServer server, UUID id) {
        Runtime runtime = WORLDS.get(server);
        if (runtime != null) runtime.recent.remove(id);
    }

    private static void pruneRecent(MinecraftServer server, Runtime runtime) {
        var campaign = ChronicleRuntime.available(server);
        if (campaign == null || campaign.state().phase() == io.github.chronicle.core.campaign.SessionPhase.INACTIVE
                || campaign.state().phase() == io.github.chronicle.core.campaign.SessionPhase.ENDED) {
            runtime.recent.clear();
            return;
        }
        long minimum = PlayRuntime.elapsedTicks(server) - MAX_RECENT_TICKS;
        runtime.recent.entrySet().removeIf(entry -> {
            Deque<DeathConditionMatcher.RecentAttacker> history = entry.getValue();
            while (!history.isEmpty() && history.peekFirst().atTicks() < minimum) history.removeFirst();
            return history.isEmpty();
        });
    }

    private static void enforce(ServerPlayerEntity player) {
        if (player == null || !player.isAlive()) return;
        var server = player.getEntityWorld().getServer();
        if (excluded(server, player.getUuid()) && !player.isSpectator()) player.changeGameMode(GameMode.SPECTATOR);
    }

    public static boolean canRestore(MinecraftServer server, UUID id) {
        var record = records(server).get(id);
        var play = PlayRuntime.available(server);
        var target = server.getPlayerManager().getPlayer(id);
        return record != null && record.outcome() == DeathPolicy.Outcome.SPECTATOR && !server.isHardcore()
                && play != null && play.participants().contains(id) && target != null && target.isAlive()
                && Departures.ready(server) && !Departures.departed(server, id) && RuntimeHolds.reason(server) == null;
    }

    public static void restore(ServerPlayerEntity actor, UUID id) throws IOException {
        var server = actor.getEntityWorld().getServer();
        if (!actor.getCommandSource().hasPermissionLevel(2) || !canRestore(server, id))
            throw new IllegalStateException("Only an online temporary spectator who remains a participant can be restored.");
        Runtime runtime = requireRuntime(server);
        var player = server.getPlayerManager().getPlayer(id);
        var record = runtime.records.get(id);
        GameMode mode = GameMode.valueOf(record.previousMode().toUpperCase(java.util.Locale.ROOT));
        if (player.isSpectator() && !player.changeGameMode(mode)) throw new IllegalStateException("Could not restore player mode.");
        var next = new HashMap<>(runtime.records);
        next.remove(id);
        try {
            server.getPlayerManager().saveAllPlayerData();
            runtime.store.saveOutcomes(next);
            runtime.records = Map.copyOf(next);
        } catch (IOException | RuntimeException error) {
            enforce(player); fail(server, error); throw error;
        }
        player.sendMessage(Text.literal("The game master has restored your participation."), false);
    }

    private static Runtime requireRuntime(MinecraftServer server) {
        Runtime runtime = WORLDS.get(server);
        if (runtime == null) throw new IllegalStateException("Death policy is unavailable. Inspect the server log.");
        return runtime;
    }

    private static void fail(MinecraftServer server, Exception error) {
        ChronicleCore.LOGGER.error("Death policy persistence failed", error);
        RuntimeHolds.hold(server, HOLD, "Death policy needs recovery. Inspect the death-policy and death-outcomes files and server log.");
    }

    private static final class Runtime {
        final DeathStore store;
        DeathPolicy policy;
        Map<UUID, DeathStore.Record> records;
        final Map<UUID, Deque<DeathConditionMatcher.RecentAttacker>> recent = new HashMap<>();
        Runtime(DeathStore store, DeathPolicy policy, Map<UUID, DeathStore.Record> records) {
            this.store = store; this.policy = policy; this.records = records;
        }
    }
}
