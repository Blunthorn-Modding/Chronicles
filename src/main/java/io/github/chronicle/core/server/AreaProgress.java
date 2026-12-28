package io.github.chronicle.core.server;

import net.minecraft.server.MinecraftServer;

/** Reuses the existing hold display, at most four updates per second plus phase changes. */
final class AreaProgress {
    private String previous = "";
    private int tick;
    void show(MinecraftServer server, String owner, String phase, int cursor, int total, int changed) {
        if (phase.equals(previous) && server.getTicks() - tick < 5) return;
        previous = phase; tick = server.getTicks();
        RuntimeHolds.hold(server, owner, phase + ": " + cursor + " / " + total + " positions; " + changed + " blocks changed in this attempt.");
    }
}
