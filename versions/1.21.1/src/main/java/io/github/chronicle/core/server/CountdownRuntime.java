package io.github.chronicle.core.server;

import io.github.chronicle.core.ChronicleCore;
import io.github.chronicle.core.network.CountdownPayloads;
import io.github.chronicle.core.network.CountdownPayloads.Request;
import io.github.chronicle.core.network.CountdownPayloads.View;
import io.github.chronicle.core.play.PublicCountdown;
import io.github.chronicle.core.play.PublicCountdownStore;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.boss.BossBar;
import net.minecraft.entity.boss.ServerBossBar;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.WorldSavePath;
import java.io.IOException;
import java.util.*;
import java.util.function.Predicate;

/** World-local public timer. Scenario modules may extend manager authority on the server. */
public final class CountdownRuntime {
    private static final Map<MinecraftServer, Runtime> WORLDS = new IdentityHashMap<>();
    private static final List<Predicate<ServerPlayerEntity>> MANAGERS = new ArrayList<>();

    private CountdownRuntime() { }

    public static void allowManager(Predicate<ServerPlayerEntity> authority) {
        MANAGERS.add(Objects.requireNonNull(authority));
    }

    public static void register() {
        CountdownPayloads.register();
        CampaignRuntimeLifecycle.onLoad(CountdownRuntime::load);
        CampaignRuntimeLifecycle.onClose(CountdownRuntime::close);
        ServerTickEvents.END_SERVER_TICK.register(CountdownRuntime::tick);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            Runtime runtime = WORLDS.get(server);
            if (runtime != null) runtime.bar.addPlayer(handler.player);
        });
        ServerDisconnects.register((handler, server) -> {
            Runtime runtime = WORLDS.get(server);
            if (runtime != null) {
                runtime.bar.removePlayer(handler.player);
                runtime.sent.remove(handler.player.getUuid());
            }
        });
        net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, player, alive) -> {
            Runtime runtime = WORLDS.get(player.getServerWorld().getServer());
            if (runtime != null) {
                runtime.bar.removePlayer(oldPlayer);
                runtime.bar.addPlayer(player);
                runtime.sent.remove(player.getUuid());
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(Request.ID,
                (request, context) -> context.server().execute(() -> handle(context.player(), request)));
    }

    private static boolean manager(ServerPlayerEntity player) {
        return player.getCommandSource().hasPermissionLevel(2)
                || MANAGERS.stream().anyMatch(authority -> authority.test(player));
    }

    private static void load(MinecraftServer server) {
        Runtime runtime = new Runtime(new PublicCountdownStore(server.getSavePath(WorldSavePath.ROOT)
                .resolve("chronicle/public-countdown.bin")));
        WORLDS.put(server, runtime);
        try {
            runtime.countdown = runtime.store.load();
            runtime.lastClock = PlayRuntime.service(server).elapsedTicks();
            if (runtime.countdown != null && runtime.countdown.remaining(runtime.lastClock) == 0)
                runtime.finishedTicks = 100;
        } catch (IOException | RuntimeException error) {
            fail(runtime, error);
        }
        for (var player : server.getPlayerManager().getPlayerList()) runtime.bar.addPlayer(player);
    }

    private static void close(MinecraftServer server) {
        Runtime runtime = WORLDS.remove(server);
        if (runtime != null) runtime.bar.clearPlayers();
    }

    private static void handle(ServerPlayerEntity player, Request request) {
        MinecraftServer server = player.getServerWorld().getServer();
        Runtime runtime = WORLDS.get(server);
        if (runtime == null) return;
        String error = "";
        try {
            if (!manager(player)) throw new IllegalStateException("Only a game master can manage the countdown.");
            CampaignReplays.requireNoReplay(server);
            if (runtime.failed || PlayRuntime.available(server) == null)
                throw new IllegalStateException("The countdown service is unavailable.");
            if (!runtime.revision.equals(request.revision()))
                throw new IllegalStateException("The countdown changed. Reopen its controls.");
            if (request.request().equals(CountdownPayloads.NONE))
                throw new IllegalArgumentException("Invalid countdown request.");
            PublicCountdown next = request.stop() ? null : new PublicCountdown(request.label(), request.seconds(),
                    PlayRuntime.elapsedTicks(server));
            if (next != null) PlayRuntime.checkpointElapsedTicks(server);
            runtime.store.save(next);
            runtime.countdown = next;
            runtime.revision = UUID.randomUUID();
            runtime.finishedTicks = 0;
            runtime.update(server);
        } catch (IOException failure) {
            fail(runtime, failure);
            error = "Countdown could not be saved. Check the server log.";
        } catch (IllegalArgumentException | IllegalStateException failure) {
            error = failure.getMessage();
        }
        send(player, runtime.view(player, request.request(), error));
    }

    private static void tick(MinecraftServer server) {
        Runtime runtime = WORLDS.get(server);
        if (runtime == null) return;
        try {
            runtime.update(server);
        } catch (RuntimeException error) {
            fail(runtime, error);
        }
        for (var player : server.getPlayerManager().getPlayerList()) {
            View view = runtime.view(player, CountdownPayloads.NONE, "");
            if (!view.equals(runtime.sent.get(player.getUuid())) && send(player, view))
                runtime.sent.put(player.getUuid(), view);
        }
    }

    private static boolean send(ServerPlayerEntity player, View view) {
        if (!ServerPlayNetworking.canSend(player, View.ID)) return false;
        ServerPlayNetworking.send(player, view);
        return true;
    }

    private static void fail(Runtime runtime, Exception error) {
        runtime.failed = true;
        runtime.bar.setVisible(false);
        ChronicleCore.LOGGER.error("Public countdown disabled; saved data preserved.", error);
    }

    private static final class Runtime {
        final PublicCountdownStore store;
        final ServerBossBar bar = new ServerBossBar(Text.literal("Countdown"), BossBar.Color.YELLOW, BossBar.Style.PROGRESS);
        final Map<UUID, View> sent = new HashMap<>();
        PublicCountdown countdown;
        UUID revision = UUID.randomUUID();
        boolean failed, paused;
        long lastClock;
        int remaining, finishedTicks;

        Runtime(PublicCountdownStore store) { this.store = store; bar.setVisible(false); }

        void update(MinecraftServer server) {
            if (failed || PlayRuntime.available(server) == null) {
                bar.setVisible(false);
                return;
            }
            long clock = PlayRuntime.elapsedTicks(server);
            paused = clock == lastClock;
            lastClock = clock;
            if (countdown == null) {
                remaining = 0;
                bar.setVisible(false);
                return;
            }
            remaining = countdown.remaining(clock);
            if (remaining == 0) finishedTicks = Math.min(100, finishedTicks + 1);
            bar.setName(Text.literal(countdown.label() + "  " + PublicCountdown.time(remaining)
                    + (remaining > 0 && paused ? " (Paused)" : "")));
            bar.setPercent((float) remaining / countdown.seconds());
            bar.setVisible(remaining > 0 || finishedTicks < 100);
        }

        View view(ServerPlayerEntity player, UUID response, String error) {
            boolean available = !failed && PlayRuntime.available(player.getServerWorld().getServer()) != null;
            return new View(revision, available, manager(player), countdown == null ? "" : countdown.label(),
                    countdown == null ? 0 : countdown.seconds(), remaining, paused, response, error == null ? "" : error);
        }
    }
}
