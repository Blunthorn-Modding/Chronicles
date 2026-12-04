package io.github.chronicle.journey;

import com.mojang.brigadier.arguments.StringArgumentType;
import io.github.chronicle.core.authoring.AuthoringSite;
import io.github.chronicle.core.menu.CoreMenuModel.Fact;
import io.github.chronicle.core.persistence.AtomicDataFile;
import io.github.chronicle.core.server.AuthoringRuntime;
import io.github.chronicle.core.server.CampaignRuntimeLifecycle;
import io.github.chronicle.core.server.GameSetupTools;
import io.github.chronicle.core.server.PackagedScenarios;
import java.io.IOException;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.command.CommandSource;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.WorldSavePath;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

public final class Journey implements ModInitializer {
    private static final String SCENARIO = "chronicle_journey:scenario";
    private static final Logger LOGGER = LoggerFactory.getLogger("chronicle_journey");
    private static final Map<MinecraftServer, Setup> SETUPS = new IdentityHashMap<>();

    @Override
    public void onInitialize() {
        if (PackagedScenarios.selected().filter(SCENARIO::equals).isEmpty()) return;
        CampaignRuntimeLifecycle.onLoad(Journey::load);
        CampaignRuntimeLifecycle.onClose(SETUPS::remove);
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            var region = argument("region", StringArgumentType.string()).executes(context -> inspect(
                    context.getSource(), StringArgumentType.getString(context, "route"),
                    StringArgumentType.getString(context, "region")));
            var route = argument("route", StringArgumentType.string()).suggests((context, builder) -> {
                Setup setup = SETUPS.get(context.getSource().getServer());
                var routes = setup == null || setup.config() == null ? List.<JourneyConfig.Route>of() : setup.config().routes();
                return CommandSource.suggestMatching(routes.stream().map(JourneyConfig.Route::id)
                        .map(StringArgumentType::escapeIfRequired), builder);
            }).then(region);
            dispatcher.register(literal("chronicle").then(literal("journey")
                    .requires(source -> source.hasPermissionLevel(2)).then(literal("inspect").then(route))));
        });
        GameSetupTools.register(new GameSetupTools.Tool("chronicle_journey:expedition", "Journey expedition",
                "Review configured routes, landing Points and loaded destination worlds.", List.of(),
                Journey::status, (source, verb) -> { throw new IllegalArgumentException("Unknown Journey action."); }));
    }

    private static int inspect(ServerCommandSource source, String route, String region) {
        MinecraftServer server = source.getServer();
        Setup setup = SETUPS.get(server);
        if (setup == null || setup.config() == null) {
            source.sendError(Text.literal(setup == null ? "Journey configuration has not been loaded." : setup.problem()));
            return 0;
        }
        try {
            var sites = AuthoringRuntime.get(server).service().state().sites();
            var inspection = VesselInspection.inspect(server, setup.config(), sites, route, region);
            source.sendFeedback(() -> Text.literal(inspection.summary()), false);
            return 1;
        } catch (IllegalArgumentException | IllegalStateException failure) {
            source.sendError(Text.literal(failure.getMessage()));
            return 0;
        }
    }

    private static void load(MinecraftServer server) {
        var path = server.getSavePath(WorldSavePath.ROOT).resolve("chronicle/journey.json");
        try {
            byte[] data = new AtomicDataFile(path, JourneyConfig.MAX_BYTES).load();
            if (data == null) {
                SETUPS.put(server, new Setup(null, "Add chronicle/journey.json to the campaign save while the server is stopped."));
                return;
            }
            JourneyConfig config = JourneyConfig.decode(data);
            SETUPS.put(server, new Setup(config, ""));
            LOGGER.info("Loaded Journey configuration with {} destinations and {} routes", config.destinations().size(), config.routes().size());
        } catch (IOException | IllegalArgumentException failure) {
            LOGGER.error("Unable to load Journey configuration at {}", path, failure);
            SETUPS.put(server, new Setup(null, "Journey configuration is invalid. Check the server log and correct chronicle/journey.json while stopped."));
        }
    }

    private static GameSetupTools.Status status(ServerCommandSource source) {
        if (!source.hasPermissionLevel(2)) throw new IllegalStateException("Operator permission is required.");
        MinecraftServer server = source.getServer();
        Setup setup = SETUPS.get(server);
        if (setup == null) return status("Setup", "Journey configuration has not been loaded.");
        if (setup.config() == null) return status("Setup", setup.problem());

        var config = setup.config();
        var facts = new ArrayList<Fact>();
        facts.add(new Fact("Route network", config.destinations().size() + " destinations, " + config.routes().size() + " directed routes"));
        facts.add(new Fact("Vessel inspection", "/chronicle journey inspect <route> <region>"));
        List<String> invalidItems = config.routes().stream().flatMap(route -> route.costs().keySet().stream()).distinct()
                .filter(id -> id.equals("minecraft:air") || !Registries.ITEM.containsId(Identifier.of(id))).toList();
        if (!invalidItems.isEmpty()) {
            String sample = invalidItems.stream().limit(8).collect(Collectors.joining(", "));
            facts.add(new Fact("Unknown cost items", invalidItems.size() + " invalid item IDs: " + sample));
        }
        try {
            var sites = AuthoringRuntime.get(server).service().state().sites();
            for (var destination : config.destinations().values()) {
                var worldKey = RegistryKey.of(RegistryKeys.WORLD, Identifier.of(destination.dimension()));
                String world = server.getWorld(worldKey) == null ? "World unavailable" : "World available";
                String point = landingStatus(destination, sites.get(destination.landingPoint()));
                facts.add(new Fact(destination.label(), destination.id() + " — " + world + ". " + point));
            }
        } catch (IllegalStateException unavailable) {
            facts.add(new Fact("Landing Points", "Core authoring is unavailable. Check the server log."));
        }
        return new GameSetupTools.Status(0, facts, Map.of());
    }

    static String landingStatus(JourneyConfig.Destination destination, AuthoringSite site) {
        if (!(site instanceof AuthoringSite.Location point)) return "Missing landing Point: " + destination.landingPoint();
        if (!point.dimension().equals(destination.dimension())) return "Landing Point belongs to another world.";
        if (point.revision() != destination.pointRevision()) return "Landing Point changed. Review it and update the configured revision.";
        return "Landing Point matches its configured revision.";
    }

    private static GameSetupTools.Status status(String label, String message) {
        return new GameSetupTools.Status(0, List.of(new Fact(label, message)), Map.of());
    }

    private record Setup(JourneyConfig config, String problem) {}
}
