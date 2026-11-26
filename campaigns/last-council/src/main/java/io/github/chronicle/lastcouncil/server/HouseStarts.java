package io.github.chronicle.lastcouncil.server;

import com.google.gson.JsonObject;
import com.mojang.brigadier.arguments.StringArgumentType;
import io.github.chronicle.core.ChronicleCore;
import io.github.chronicle.core.authoring.AuthoringSite;
import io.github.chronicle.core.books.BookConfig;
import io.github.chronicle.core.persistence.AtomicDataFile;
import io.github.chronicle.core.server.AuthoringRuntime;
import io.github.chronicle.core.server.Departures;
import io.github.chronicle.core.server.RuntimeHolds;
import io.github.chronicle.core.server.SpawnAuthoring;
import io.github.chronicle.core.spawn.SpawnBinding;
import io.github.chronicle.lastcouncil.network.CatalogueEditorPayloads.HouseStart;
import io.github.chronicle.lastcouncil.network.HouseStartPayloads.*;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.command.CommandSource;
import net.minecraft.command.argument.IdentifierArgumentType;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.WorldSavePath;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

/** Map-owned House starting points and explicitly requested group movement. */
final class HouseStarts {
    static final String FILE = "last-council/house-starts.json";
    private static final String PURPOSE = "last_council:house_start";
    private static final int MAX_BINDINGS = 256;

    private HouseStarts() { }

    static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> {
            var house = argument("house", IdentifierArgumentType.identifier())
                    .suggests((context, suggestions) -> CommandSource.suggestMatching(
                            CouncilRuntime.houses(context.getSource().getServer()).keySet(), suggestions));
            var point = argument("point", StringArgumentType.string())
                    .suggests((context, suggestions) -> CommandSource.suggestMatching(
                            AuthoringRuntime.get(context.getSource().getServer()).service().state().sites().values().stream()
                                    .filter(AuthoringSite.Location.class::isInstance)
                                    .map(site -> StringArgumentType.escapeIfRequired(site.id())), suggestions))
                    .executes(context -> run(context.getSource(), () -> bind(context.getSource(),
                            IdentifierArgumentType.getIdentifier(context, "house").toString(),
                            StringArgumentType.getString(context, "point"))));
            dispatcher.register(literal("chronicle").then(literal("council").then(literal("houses")
                    .requires(source -> CouncilRuntime.active())
                    .then(literal("list").executes(context -> run(context.getSource(), () -> list(context.getSource()))))
                    .then(literal("set").requires(source -> source.hasPermissionLevel(2)).then(house.then(point)))
                    .then(literal("clear").requires(source -> source.hasPermissionLevel(2))
                            .then(argument("house", IdentifierArgumentType.identifier())
                                    .executes(context -> run(context.getSource(), () -> bind(context.getSource(),
                                            IdentifierArgumentType.getIdentifier(context, "house").toString(), null)))))
                    .then(literal("teleport").executes(context -> run(context.getSource(), () -> teleport(context.getSource())))))));
        });
        ServerPlayNetworking.registerGlobalReceiver(Request.ID, (request, context) ->
                context.server().execute(() -> handle(context.player(), request)));
    }

    private static boolean canMove(ServerCommandSource source) {
        return CouncilRuntime.active() && (source.hasPermissionLevel(2) || source.getPlayer() != null
                && CouncilRuntime.isChancellor(source.getServer(), source.getPlayer().getUuid()));
    }

    private static String bind(ServerCommandSource source, String house, String pointId) throws IOException {
        var server = source.getServer();
        if (!canEdit(source.getPlayer())) throw new IllegalStateException("Pause play and enable Editing to change House starting points.");
        var startsFile = file(server);
        var starts = load(startsFile);
        return bind(server, startsFile, starts, house, pointId, 0);
    }

    private static boolean canEdit(ServerPlayerEntity player) {
        if (player == null || !CouncilRuntime.active() || !player.getCommandSource().hasPermissionLevel(2)) return false;
        var server = player.getEntityWorld().getServer();
        return AuthoringRuntime.isAuthor(player) && AuthoringRuntime.editable(server) && RuntimeHolds.reason(server) == null;
    }

    private static String bind(MinecraftServer server, AtomicDataFile file, Map<String, SpawnBinding> starts,
                               String house, String pointId, long expectedRevision) throws IOException {
        if (pointId == null) {
            if (starts.remove(house) == null) throw new IllegalArgumentException("This House has no starting Point.");
            save(file, starts);
            return "Cleared the starting Point for " + house + ".";
        }
        var definition = CouncilRuntime.houses(server).get(house);
        if (definition == null) throw new IllegalArgumentException("Choose a House from the current catalogue.");
        var site = AuthoringRuntime.get(server).service().state().sites().get(pointId);
        if (!(site instanceof AuthoringSite.Location point)) throw new IllegalArgumentException("Choose a saved Point from Locations.");
        if (expectedRevision != 0 && point.revision() != expectedRevision)
            throw new IllegalStateException("The Point changed. Open Starting point again.");
        starts.put(house, new SpawnBinding(PURPOSE, point.id(), point.revision()));
        save(file, starts);
        return definition.title() + " starts at " + point.id() + ".";
    }

    static HouseStart summary(ServerPlayerEntity player, String house) {
        var server = player.getEntityWorld().getServer();
        try {
            Point current = reference(load(file(server)).get(house));
            var site = AuthoringRuntime.get(server).service().state().sites().get(current.id());
            boolean stale = !current.id().isEmpty()
                    && (!(site instanceof AuthoringSite.Location) || site.revision() != current.revision());
            return new HouseStart(house, current.id(), stale, canEdit(player), false);
        } catch (IOException | IllegalStateException unavailable) {
            return new HouseStart(house, "", false, false, true);
        }
    }

    private static Point reference(SpawnBinding binding) {
        return binding == null ? Point.NONE : new Point(binding.locationId(), binding.locationRevision());
    }

    private static void handle(ServerPlayerEntity player, Request request) {
        var server = player.getEntityWorld().getServer();
        if (!CouncilRuntime.active() || server.getPlayerManager().getPlayer(player.getUuid()) != player
                || !player.getCommandSource().hasPermissionLevel(2) || !ServerPlayNetworking.canSend(player, Reply.ID)) return;
        Point current = Point.NONE;
        List<Point> options = List.of();
        String message = "";
        try {
            if (!canEdit(player)) throw new IllegalStateException("Pause play and enable Editing to change House starting points.");
            if (!CouncilRuntime.houses(server).containsKey(request.house()))
                throw new IllegalArgumentException("Choose a House from the current catalogue.");
            var startsFile = file(server);
            var starts = load(startsFile);
            current = reference(starts.get(request.house()));
            Point target = request.selection();
            if (target == null) {
                options = AuthoringRuntime.get(server).service().state().sites().values().stream()
                        .filter(AuthoringSite.Location.class::isInstance)
                        .sorted(Comparator.comparing(AuthoringSite::id))
                        .map(site -> new Point(site.id(), site.revision())).toList();
            } else {
                if (!current.equals(request.expected()))
                    throw new IllegalStateException("This House’s starting point changed. Choose again.");
                if (!target.equals(Point.NONE) && target.revision() < 1)
                    throw new IllegalArgumentException("Choose a saved Point from Locations.");
                message = bind(server, startsFile, starts, request.house(),
                        target.equals(Point.NONE) ? null : target.id(), target.revision());
            }
        } catch (IllegalArgumentException | IllegalStateException | IOException failure) {
            if (failure instanceof IOException) ChronicleCore.LOGGER.warn("House start editor could not read or write its saved data", failure);
            message = failure instanceof IOException ? "House starting points could not be read or saved." : failure.getMessage();
        }
        ServerPlayNetworking.send(player, new Reply(request.id(), current, options, message));
    }

    private static String list(ServerCommandSource source) throws IOException {
        var server = source.getServer();
        var starts = load(file(server));
        var sites = AuthoringRuntime.get(server).service().state().sites();
        for (var house : CouncilRuntime.houses(server).values().stream().sorted(Comparator.comparing(h -> h.title())).toList()) {
            var binding = starts.get(house.id());
            String label = "Choose a Point";
            if (binding != null) {
                var site = sites.get(binding.locationId());
                label = binding.locationId() + (site instanceof AuthoringSite.Location && site.revision() == binding.locationRevision()
                        ? "" : " (needs rebinding)");
            }
            String message = house.title() + " (" + house.id() + ") · " + label;
            source.sendFeedback(() -> Text.literal(message), false);
        }
        return "Set starting points in Editing. Run /chronicle council houses teleport when ready.";
    }

    private static String teleport(ServerCommandSource source) throws IOException {
        var server = source.getServer();
        if (RuntimeHolds.reason(server) != null || !ProceedingsRuntime.effectsReady(server)
                || ProceedingsRuntime.ballotOpen(server) || !Departures.ready(server) || Departures.concluded(server)) {
            throw new IllegalStateException("Resolve the operation hold, open ballot or campaign conclusion before teleporting.");
        }
        var starts = load(file(server));
        var roster = CouncilRuntime.rawRoster(server).assignments();
        Map<ServerPlayerEntity, AuthoringSite.Location> moves = new LinkedHashMap<>();
        for (var player : server.getPlayerManager().getPlayerList()) {
            var assignment = roster.get(player.getUuid());
            if (assignment == null || !player.isAlive() || player.isSpectator() || Departures.departed(server, player.getUuid())) continue;
            var binding = starts.get(assignment.houseId());
            if (binding == null) throw new IllegalStateException("Set a starting Point for " + assignment.houseId() + " before teleporting.");
            try {
                moves.put(player, SpawnAuthoring.safePinnedDestination(server, binding));
            } catch (IllegalArgumentException | IllegalStateException invalid) {
                throw new IllegalStateException(assignment.houseId() + " · " + invalid.getMessage(), invalid);
            }
        }
        if (moves.isEmpty()) throw new IllegalStateException("There are no online House representatives to teleport.");
        int moved = 0;
        for (var entry : moves.entrySet()) {
            try {
                SpawnAuthoring.moveToPolicy(entry.getKey(), entry.getValue());
                moved++;
            } catch (IllegalStateException failure) {
                throw new IllegalStateException("Moved " + moved + " of " + moves.size() + " representatives. Minecraft rejected the move for "
                        + entry.getKey().getName().getString() + ".", failure);
            }
        }
        return "Teleported " + moved + " House representative(s) to their starting Points.";
    }

    private static AtomicDataFile file(MinecraftServer server) {
        return new AtomicDataFile(server.getSavePath(WorldSavePath.ROOT).resolve("chronicle").resolve(FILE), 64 * 1024);
    }

    static Map<String, SpawnBinding> load(AtomicDataFile file) throws IOException {
        byte[] bytes = file.load();
        Map<String, SpawnBinding> result = new TreeMap<>();
        if (bytes == null) return result;
        try {
            var root = BookConfig.strictObject(new String(bytes, StandardCharsets.UTF_8));
            if (!root.keySet().equals(Set.of("schema", "starts")) || !root.get("schema").toString().equals("1"))
                throw new IllegalArgumentException("Invalid House starts schema.");
            var entries = root.getAsJsonObject("starts");
            if (entries.size() > MAX_BINDINGS) throw new IllegalArgumentException("Too many House starts.");
            entries.entrySet().forEach(entry -> {
                String house = entry.getKey();
                var position = entry.getValue().getAsJsonObject();
                if (house.length() > 128 || !Identifier.of(house).toString().equals(house)
                        || !position.keySet().equals(Set.of("point", "revision"))
                        || !position.getAsJsonPrimitive("point").isString() || !position.getAsJsonPrimitive("revision").isNumber()) {
                    throw new IllegalArgumentException("Invalid House start entry.");
                }
                result.put(house, new SpawnBinding(PURPOSE, position.get("point").getAsString(),
                        Long.parseLong(position.get("revision").getAsString())));
            });
        } catch (RuntimeException failure) {
            throw new IOException("House starting Points are unreadable. Check " + FILE + ".", failure);
        }
        return result;
    }

    static void save(AtomicDataFile file, Map<String, SpawnBinding> bindings) throws IOException {
        if (bindings.size() > MAX_BINDINGS) throw new IllegalArgumentException("Clear unused House starts before adding more.");
        var starts = new JsonObject();
        bindings.forEach((house, binding) -> {
            var position = new JsonObject();
            position.addProperty("point", binding.locationId());
            position.addProperty("revision", binding.locationRevision());
            starts.add(house, position);
        });
        var root = new JsonObject();
        root.addProperty("schema", 1);
        root.add("starts", starts);
        file.save((root + "\n").getBytes(StandardCharsets.UTF_8));
    }

    private static int run(ServerCommandSource source, Action action) {
        if (!canMove(source)) {
            source.sendError(Text.literal("Only an operator or the appointed Chancellor can use House starts."));
            return 0;
        }
        try {
            String result = action.run();
            source.sendFeedback(() -> Text.literal(result), false);
            return 1;
        } catch (IllegalArgumentException | IllegalStateException | IOException failure) {
            if (failure instanceof IOException) ChronicleCore.LOGGER.warn("House starts command could not read or write its saved data", failure);
            source.sendError(Text.literal(failure.getMessage()));
            return 0;
        }
    }

    @FunctionalInterface
    private interface Action { String run() throws IOException; }
}
