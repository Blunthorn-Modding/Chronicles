package io.github.chronicle.core.play;

import io.github.chronicle.core.persistence.AtomicDataFile;
import java.io.*;
import java.nio.file.Path;

/** The current countdown, including its original play-clock position, belongs to one campaign run. */
public final class PublicCountdownStore {
    private final AtomicDataFile file;

    public PublicCountdownStore(Path path) { file = new AtomicDataFile(path, 1024); }

    public PublicCountdown load() throws IOException {
        byte[] bytes = file.load();
        if (bytes == null) return null;
        try (var input = new DataInputStream(new ByteArrayInputStream(bytes))) {
            if (input.readInt() != 1) throw new IOException("Unknown countdown format.");
            PublicCountdown result = input.readBoolean()
                    ? new PublicCountdown(input.readUTF(), input.readInt(), input.readLong()) : null;
            if (input.read() != -1) throw new IOException("Unexpected countdown data.");
            return result;
        }
    }

    public void save(PublicCountdown countdown) throws IOException {
        var buffer = new ByteArrayOutputStream();
        try (var output = new DataOutputStream(buffer)) {
            output.writeInt(1);
            output.writeBoolean(countdown != null);
            if (countdown != null) {
                output.writeUTF(countdown.label());
                output.writeInt(countdown.seconds());
                output.writeLong(countdown.startedAt());
            }
        }
        file.save(buffer.toByteArray());
    }
}
