package io.github.chronicle.lastcouncil;

import io.github.chronicle.core.server.ScenarioContentRuntime;
import io.github.chronicle.lastcouncil.network.CouncilPayloads;
import io.github.chronicle.lastcouncil.server.CouncilRuntime;
import net.fabricmc.api.ModInitializer;

public final class LastCouncil implements ModInitializer {
    public static final String SCENARIO="last_council:scenario", MECHANICS="last_council:mechanics";
    @Override public void onInitialize(){
        ScenarioContentRuntime.registerScenario(SCENARIO,"The Last Council",MECHANICS);
        io.github.chronicle.lastcouncil.server.CouncilReplays.register();
        CouncilPayloads.register();
        io.github.chronicle.lastcouncil.network.RebellionPayloads.register();
        io.github.chronicle.lastcouncil.network.ForeignPayloads.register();
        io.github.chronicle.lastcouncil.network.ConflictPayloads.register();
        io.github.chronicle.lastcouncil.network.TreatyPayloads.register();
        io.github.chronicle.lastcouncil.network.ComplicationPayloads.register();
        io.github.chronicle.lastcouncil.network.BanquetPayloads.register();
        io.github.chronicle.lastcouncil.banquet.BanquetItems.register();
        io.github.chronicle.lastcouncil.network.CataloguePayloads.register();
        io.github.chronicle.lastcouncil.network.CatalogueEditorPayloads.register();
        io.github.chronicle.lastcouncil.network.HouseStartPayloads.register();
        io.github.chronicle.lastcouncil.network.PaperCopyPayloads.register();
        io.github.chronicle.lastcouncil.network.ProceedingsPayloads.register();
        io.github.chronicle.lastcouncil.network.ElectionPayloads.register();
        CouncilRuntime.register();
        io.github.chronicle.lastcouncil.server.CouncilCatalogueRuntime.register();
        io.github.chronicle.lastcouncil.server.CouncilContentEditorRuntime.register();
        io.github.chronicle.lastcouncil.server.HousePaperCopyRuntime.register();
        io.github.chronicle.lastcouncil.server.ForeignRuntime.register();
        io.github.chronicle.lastcouncil.server.RebellionRuntime.register();
        io.github.chronicle.lastcouncil.server.ProceedingsRuntime.register();
        io.github.chronicle.lastcouncil.server.ComplicationsRuntime.register();
        io.github.chronicle.lastcouncil.server.BanquetRuntime.register();
        io.github.chronicle.lastcouncil.server.BanquetTrial.register();
        io.github.chronicle.lastcouncil.server.PoliticalSourcesTrial.register();
        io.github.chronicle.lastcouncil.server.TreatyRuntime.register();
        io.github.chronicle.lastcouncil.server.ConflictRuntime.register();
        io.github.chronicle.lastcouncil.server.PoliticalSourcesRuntime.register();
        io.github.chronicle.lastcouncil.server.ElectionRuntime.register();
        if(io.github.chronicle.core.server.PackagedScenarios.defaultsFor(SCENARIO)) {
            io.github.chronicle.core.scenario.ScenarioEventTemplates.register(io.github.chronicle.lastcouncil.content.CouncilDefaults.meetingCall());
            for(var event:io.github.chronicle.lastcouncil.content.CouncilDefaults.complications())io.github.chronicle.core.scenario.ScenarioEventTemplates.register(event);
            io.github.chronicle.core.server.EventPoolCatalogRuntime.registerDefaults(java.util.List.of(io.github.chronicle.lastcouncil.content.CouncilDefaults.complicationPool()));
        }
    }
}
