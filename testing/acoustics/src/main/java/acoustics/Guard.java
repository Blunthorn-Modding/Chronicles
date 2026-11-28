package acoustics;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.*;

public final class Guard {
    public static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    public static Path root() {
        String value = System.getenv("ACOUSTICS_TEST_ROOT");
        if (value == null) throw new IllegalStateException("Explicit acoustic test root required");
        Path root = Path.of(value).toAbsolutePath().normalize();
        if (!Files.isRegularFile(root.resolve(".acoustics-fixture"))) throw new IllegalStateException("Acoustic fixture marker missing");
        return root;
    }
    public static synchronized void write(String name, Object object) {
        try { Files.writeString(root().resolve(name), JSON.toJson(object)); }
        catch (Exception e) { throw new RuntimeException(e); }
    }
}
