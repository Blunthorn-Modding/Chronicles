package io.github.chronicle.core.server;

import io.github.chronicle.core.menu.CoreMenuModel.Fact;
import net.minecraft.server.MinecraftServer;
import java.util.*;
import java.util.function.Function;

/** Read-only, opt-in companion preparation diagnostics. Never gates session start. */
public final class SetupChecks {
    public enum Severity { INFO, WARNING, ERROR }
    public record Finding(String label, String message, Severity severity) {
        public Finding {
            Objects.requireNonNull(severity);
            if (label == null || label.isBlank() || label.length() > 80 || message == null || message.length() > 512)
                throw new IllegalArgumentException("Invalid setup finding");
        }
    }
    public record Result(List<Finding> findings) {
        public Result { findings = List.copyOf(findings); }
        public boolean ready() { return findings.stream().noneMatch(f -> f.severity() == Severity.ERROR); }
        public List<Fact> facts() { return findings.stream().map(f -> new Fact(f.label(), f.severity() + ": " + f.message())).toList(); }
    }
    public static final class Registry {
        private record Provider(String label, Function<MinecraftServer, List<Finding>> check) { }
        private final Map<String, Provider> providers = new LinkedHashMap<>();
        private boolean frozen;
        public void register(String id, String label, Function<MinecraftServer, List<Finding>> check) {
            if (frozen) throw new IllegalStateException("Setup checks are frozen");
            if (id == null || !id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+") || label == null || label.isBlank() || label.length() > 40)
                throw new IllegalArgumentException("Invalid setup provider");
            if (providers.size() >= 8) throw new IllegalStateException("At most eight setup providers are supported");
            if (providers.putIfAbsent(id, new Provider(label, Objects.requireNonNull(check))) != null)
                throw new IllegalArgumentException("Duplicate setup provider: " + id);
        }
        public void freeze() { frozen = true; }
        public Result check(MinecraftServer server) {
            var findings = new ArrayList<Finding>();
            for (var provider : providers.values()) {
                try {
                    var supplied = List.copyOf(provider.check().apply(server));
                    if (supplied.size() > 8) throw new IllegalStateException("Setup provider exceeds eight findings");
                    for (var f : supplied) findings.add(new Finding(shortText(provider.label() + " / " + f.label(), 80), f.message(), f.severity()));
                } catch (RuntimeException error) {
                    findings.add(new Finding(provider.label(), shortText("Unavailable: " + Objects.requireNonNullElse(error.getMessage(), "setup authority unavailable"), 512), Severity.ERROR));
                }
            }
            return new Result(findings);
        }
    }
    private static final Registry CHECKS = new Registry();
    private SetupChecks() { }
    public static void register(String id, String label, Function<MinecraftServer, List<Finding>> check) { CHECKS.register(id, label, check); }
    public static void freeze() { CHECKS.freeze(); }
    public static Result check(MinecraftServer server) {
        if (!server.isOnThread()) throw new IllegalStateException("Setup checks require the server thread");
        return CHECKS.check(server);
    }
    private static String shortText(String value, int max) { return value.substring(0, Math.min(value.length(), max)); }
}
