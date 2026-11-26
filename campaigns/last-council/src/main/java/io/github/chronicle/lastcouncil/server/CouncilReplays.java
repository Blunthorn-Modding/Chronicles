package io.github.chronicle.lastcouncil.server;

import io.github.chronicle.core.server.CampaignReplays;
import io.github.chronicle.core.campaign.ReplayReset;
import io.github.chronicle.lastcouncil.banquet.BanquetStore;
import io.github.chronicle.lastcouncil.council.ProceedingsState;
import io.github.chronicle.lastcouncil.council.ProceedingsStore;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The Council carries over its lecterns and voting Region. Political records belong to the archived run. */
public final class CouncilReplays {
    private CouncilReplays() { }

    public static void register() {
        CampaignReplays.enable(new CampaignReplays.Plan(CouncilRuntime::active, ProceedingsRuntime::effectsReady,
                CouncilReplays::prepare, server -> server.getPlayerManager().getPlayerList().forEach(CouncilRuntime::sendCapability)));
    }

    static Set<UUID> prepare(Path previous, Path next) throws IOException {
        var path = "last-council/proceedings.json";
        ProceedingsState state = new ProceedingsStore(previous.resolve(path)).load();
        if (state.pending() != null) throw new IOException("Finish recovering the Council ballot before applying the replay.");
        var replacement = new ProceedingsStore(next.resolve(path));
        replacement.load();
        replacement.save(new ProceedingsState(0, 0, ProceedingsState.Phase.BETWEEN,
                state.votingRegion(), state.lecterns(), Map.of(), Map.of(), null, null, Map.of()));
        ReplayReset.carry(previous, next, "last-council/treaty-lecterns.json");
        ReplayReset.carry(previous, next, HouseStarts.FILE);
        return new BanquetStore(previous.resolve("last-council/banquet.json")).load().eliminated();
    }
}
