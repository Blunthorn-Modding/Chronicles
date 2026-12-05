package io.github.chronicle.core.campaign;

import io.github.chronicle.core.persistence.AtomicDataFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Comparator;
import java.util.UUID;

/** Publishes an archived run and prepared replacement under the normal Minecraft save lock. */
public final class ReplayReset {
    private static final String LIVE = "chronicle";
    private static final String PENDING = "chronicle-replay.pending";
    private static final String RUN_ID = "replay-id";

    private ReplayReset() { }

    @FunctionalInterface
    public interface Prepare {
        void write(Path previous, Path next, UUID id) throws IOException;
    }

    public static UUID schedule(Path world) throws IOException {
        AtomicDataFile intent = new AtomicDataFile(world.resolve(PENDING), 80);
        if (intent.load() != null) throw new IOException("A replay is already scheduled. Restart this world.");
        UUID id = UUID.randomUUID();
        intent.save(encode(id));
        return id;
    }

    public static UUID pending(Path world) throws IOException { return readId(world.resolve(PENDING)); }

    public static UUID current(Path world) throws IOException { return readId(world.resolve(LIVE).resolve(RUN_ID)); }

    /** The caller holds the world lock and must run this before stores can open the active tree. */
    public static UUID apply(Path world, Prepare prepare) throws IOException {
        world = world.toAbsolutePath().normalize();
        UUID id = pending(world);
        if (id == null) return null;
        Path live = world.resolve(LIVE);
        Path root = world.resolve("chronicle-replays");
        directory(root, true);
        Path replay = root.resolve(id.toString());
        directory(replay, true);
        Path archived = replay.resolve("previous-run");
        Path ready = replay.resolve("next-run");
        boolean archiveExists = directory(archived, false);
        boolean liveExists = directory(live, false);
        boolean prepared = directory(ready, false);

        if (archiveExists && liveExists) {
            if (prepared || !id.equals(readId(live.resolve(RUN_ID)))) {
                throw new IOException("Replay archive and live data disagree. Preserve both directories.");
            }
        } else {
            if (archiveExists == liveExists) throw new IOException("Original Chronicle data is missing.");
            if (prepared && !id.equals(readId(ready.resolve(RUN_ID)))) {
                throw new IOException("Prepared Chronicle data does not match the replay.");
            }
            if (!prepared) {
                if (archiveExists) throw new IOException("Prepared replay data is missing. Preserve the archive.");
                Path staging = replay.resolve("preparing");
                if (directory(staging, false)) {
                    // A prior process may have stopped before publishing the prepared directory.
                    try (var entries = Files.walk(staging)) {
                        for (Path path : entries.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
                    }
                }
                Files.createDirectory(staging);
                prepare.write(live, staging, id);
                AtomicDataFile marker = new AtomicDataFile(staging.resolve(RUN_ID), 80);
                marker.load();
                marker.save(encode(id));
                Files.move(staging, ready, StandardCopyOption.ATOMIC_MOVE);
            }
            if (!archiveExists) Files.move(live, archived, StandardCopyOption.ATOMIC_MOVE);
            Files.move(ready, live, StandardCopyOption.ATOMIC_MOVE);
        }
        Files.delete(world.resolve(PENDING));
        return id;
    }

    public static void carry(Path previous, Path next, String relative) throws IOException {
        Path source = previous.resolve(relative).normalize();
        if (!source.startsWith(previous) || source.equals(previous)) throw new IOException("Invalid replay authoring path.");
        for (Path parent = source.getParent(); !parent.equals(previous); parent = parent.getParent()) {
            directory(parent, false);
        }
        if (!Files.exists(source, LinkOption.NOFOLLOW_LINKS)) return;
        try (var paths = Files.walk(source)) {
            for (Path path : (Iterable<Path>) paths::iterator) {
                Path target = next.resolve(previous.relativize(path));
                if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) Files.createDirectories(target);
                else if (Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                    Files.createDirectories(target.getParent());
                    Files.copy(path, target);
                } else throw new IOException("Replay authoring data contains a link or non-file: " + path);
            }
        }
    }

    private static boolean directory(Path path, boolean create) throws IOException {
        if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) return true;
        if (Files.exists(path, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Expected a replay directory: " + path);
        if (create) Files.createDirectory(path);
        return create;
    }

    private static UUID readId(Path path) throws IOException {
        byte[] bytes = new AtomicDataFile(path, 80).load();
        if (bytes == null) return null;
        try {
            UUID id = UUID.fromString(new String(bytes, StandardCharsets.US_ASCII).strip());
            if (Arrays.equals(encode(id), bytes)) return id;
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid replay identity: " + path, invalid);
        }
        throw new IOException("Invalid replay identity: " + path);
    }

    private static byte[] encode(UUID id) { return (id + "\n").getBytes(StandardCharsets.US_ASCII); }
}
