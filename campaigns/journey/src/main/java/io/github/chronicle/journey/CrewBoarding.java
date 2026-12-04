package io.github.chronicle.journey;

import io.github.chronicle.core.areas.AreaBounds;
import io.github.chronicle.core.authoring.AuthoringSite;
import io.github.chronicle.core.server.Departures;
import io.github.chronicle.core.server.PlayRuntime;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.Box;

/** Projects the crew split from current participation and actual vessel occupancy. */
final class CrewBoarding {
    private static final int MAX_CREW = 32;
    private static final int MAX_SAVED_PLAYER_BYTES = 8 * 1024 * 1024;

    private CrewBoarding() {}

    static List<Entry> review(MinecraftServer server, AuthoringSite.Region region) {
        if (!server.isOnThread()) throw new IllegalStateException("Boarding review requires the server thread.");
        AreaBounds bounds = AreaBounds.from(region);
        var source = VesselInspection.loadedWorld(server, bounds);
        var state = Departures.state(server);
        if (state.concluded().isPresent()) throw new IllegalStateException("The campaign has concluded.");
        var crew = PlayRuntime.service(server).state().participants().stream().filter(id -> !state.isDeparted(id)).sorted().toList();
        if (crew.size() > MAX_CREW) throw new IllegalStateException("Boarding review supports up to 32 enrolled crew.");
        Set<UUID> eligible = Set.copyOf(PlayRuntime.eligibleIds(server));
        Map<UUID, ServerPlayerEntity> online = server.getPlayerManager().getPlayerList().stream()
                .collect(Collectors.toMap(ServerPlayerEntity::getUuid, Function.identity()));
        Box hull = new Box(bounds.min().x(), bounds.min().y(), bounds.min().z(),
                bounds.max().x() + 1.0, bounds.max().y() + 1.0, bounds.max().z() + 1.0);
        var entries = new ArrayList<Entry>();
        for (UUID id : crew) {
            var player = online.get(id);
            if (player == null) {
                entries.add(new Entry("Offline crew " + id, readOffline(server, id, bounds.dimension(), hull)));
            } else {
                boolean canTravel = eligible.contains(id) && !player.hasVehicle() && !player.hasPassengers();
                entries.add(new Entry(player.getName().getString(), onlinePosition(player.getEntityWorld() == source,
                        hull, player.getBoundingBox(), canTravel)));
            }
        }
        Set<UUID> enrolled = Set.copyOf(crew);
        online.values().stream().filter(player -> player.getEntityWorld() == source && !enrolled.contains(player.getUuid())
                        && player.getBoundingBox().intersects(hull)).sorted(java.util.Comparator.comparing(ServerPlayerEntity::getUuid))
                .forEach(player -> entries.add(new Entry(player.getName().getString(), Position.VISITOR_ABOARD)));
        return List.copyOf(entries);
    }

    static Position onlinePosition(boolean inSource, Box hull, Box body, boolean canTravel) {
        if (!inSource || !hull.intersects(body)) return Position.ASHORE;
        if (!canTravel || !hull.contains(body.minX, body.minY, body.minZ)
                || body.maxX > hull.maxX || body.maxY > hull.maxY || body.maxZ > hull.maxZ) return Position.CANNOT_BOARD;
        return Position.ABOARD;
    }

    private static Position readOffline(MinecraftServer server, UUID id, String dimension, Box hull) {
        var path = server.getSavePath(WorldSavePath.PLAYERDATA).resolve(id + ".dat");
        try {
            if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.size(path) > MAX_SAVED_PLAYER_BYTES) {
                return Position.UNKNOWN;
            }
            var saved = NbtIo.readCompressed(path, NbtSizeTracker.of(32L * 1024 * 1024));
            var world = saved.getString("Dimension").orElse("");
            var position = saved.getListOrEmpty("Pos");
            if (!AuthoringSite.NAMESPACED_ID.matcher(world).matches() || position.size() != 3) return Position.UNKNOWN;
            return offlinePosition(dimension.equals(world), hull, position.getDouble(0, Double.NaN),
                    position.getDouble(1, Double.NaN), position.getDouble(2, Double.NaN));
        } catch (IOException | RuntimeException invalid) {
            return Position.UNKNOWN;
        }
    }

    static Position offlinePosition(boolean inSource, Box hull, double x, double y, double z) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return Position.UNKNOWN;
        // Use a conservative player-sized envelope around the saved position until login can prove exact occupancy.
        var lastPosition = new Box(x - 1, y - 1, z - 1, x + 1, y + 3, z + 1);
        return inSource && hull.intersects(lastPosition) ? Position.OFFLINE_ABOARD : Position.ASHORE;
    }

    static List<String> summary(List<Entry> crew) {
        var lines = new ArrayList<String>();
        lines.add("Travels: " + names(crew, Position.ABOARD));
        lines.add("Stays ashore: " + names(crew, Position.ASHORE));
        if (crew.stream().noneMatch(entry -> entry.position() == Position.ABOARD)) lines.add("Boarding requires at least one eligible crew member aboard.");
        for (Entry entry : crew) {
            if (!entry.position().problem.isEmpty()) lines.add(entry.label() + ": " + entry.position().problem);
        }
        return List.copyOf(lines);
    }

    private static String names(List<Entry> crew, Position position) {
        String result = crew.stream().filter(entry -> entry.position() == position).map(Entry::label)
                .collect(Collectors.joining(", "));
        return result.isEmpty() ? "none" : result;
    }

    enum Position {
        ABOARD(""), ASHORE(""), CANNOT_BOARD("Step fully aboard on foot as an eligible crew member."),
        OFFLINE_ABOARD("Last saved aboard. Resolve their position before moving the vessel."),
        UNKNOWN("Last saved position is unavailable."), VISITOR_ABOARD("A visitor is inside the vessel footprint.");

        final String problem;

        Position(String problem) { this.problem = problem; }
    }

    record Entry(String label, Position position) {}
}
