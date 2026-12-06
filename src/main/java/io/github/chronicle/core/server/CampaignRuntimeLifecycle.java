package io.github.chronicle.core.server;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.io.IOException;

/** Hooks for Chronicle services whose authorities belong to one campaign run. */
public final class CampaignRuntimeLifecycle {
    private static final List<Consumer<MinecraftServer>> LOAD = new ArrayList<>();
    private static final List<Consumer<MinecraftServer>> CHECKPOINT = new ArrayList<>();
    private static final List<Consumer<MinecraftServer>> CLOSE = new ArrayList<>();
    private static final List<StartCheck> FIRST_START = new ArrayList<>();

    @FunctionalInterface
    public interface StartCheck {
        void verify(MinecraftServer server) throws IOException;
    }

    public static void beforeFirstStart(StartCheck check) { FIRST_START.add(check); }

    static void verifyFirstStart(MinecraftServer server) throws IOException {
        for (var check : FIRST_START) check.verify(server);
    }

    private CampaignRuntimeLifecycle() { }

    public static void onLoad(Consumer<MinecraftServer> loader) {
        LOAD.add(loader);
        ServerLifecycleEvents.SERVER_STARTED.register(loader::accept);
    }

    public static void onCheckpoint(Consumer<MinecraftServer> checkpoint) {
        CHECKPOINT.add(checkpoint);
        ServerLifecycleEvents.SERVER_STOPPING.register(checkpoint::accept);
    }

    public static void onClose(Consumer<MinecraftServer> closer) {
        CLOSE.add(closer);
        ServerLifecycleEvents.SERVER_STOPPED.register(closer::accept);
    }

    static void checkpoint(MinecraftServer server) { CHECKPOINT.forEach(action -> action.accept(server)); }
    static void close(MinecraftServer server) { CLOSE.forEach(action -> action.accept(server)); }
    static void load(MinecraftServer server) { LOAD.forEach(action -> action.accept(server)); }
}
