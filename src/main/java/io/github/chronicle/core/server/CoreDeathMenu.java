package io.github.chronicle.core.server;

import io.github.chronicle.core.death.DeathPolicy;
import io.github.chronicle.core.menu.CoreMenuModel.*;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Uses the ordinary Core navigation, selection and detail controls. */
final class CoreDeathMenu {
    private CoreDeathMenu() { }

    static List<Entry> entries(net.minecraft.server.MinecraftServer server) {
        var result = new ArrayList<Entry>();
        result.add(new Entry("default", "Default death outcome", "Applies when no conditional rule matches.", "DEATH", "", 0));
        result.add(new Entry("sculk", "Death on sculk", "Override the default when a character dies on sculk.", "DEATH", "", 0));
        result.add(new Entry("player", "Killed by another player", "Includes player-owned projectiles.", "DEATH", "", 0));
        result.add(new Entry("respawn", "Respawn location", "Choose how returning characters spawn.", "DEATH", "", 0));
        DeathRuntime.records(server).entrySet().stream().sorted(java.util.Map.Entry.comparingByKey()).forEach(entry ->
                result.add(new Entry("death:" + entry.getKey(), entry.getValue().name(), entry.getValue().outcome().label(), "DEATH", "", 0)));
        return List.copyOf(result);
    }

    static Detail detail(ServerPlayerEntity actor, String id) {
        var server = actor.getEntityWorld().getServer();
        var policy = DeathRuntime.policy(server);
        String title = "Death & Respawn";
        String description = "Choose the default outcome, conditional rules and respawn locations. At overlapping rules the more restrictive outcome applies.";
        var controls = new ArrayList<Control>();
        var facts = new ArrayList<Fact>();
        boolean edit = DeathRuntime.ready(server) && AuthoringRuntime.isAuthor(actor) && AuthoringRuntime.editable(server)
                && RuntimeHolds.reason(server) == null;
        String reason = edit ? "" : "Pause or stop play and enable Editing.";
        if (id.startsWith("death:")) {
            UUID uuid = UUID.fromString(id.substring(6));
            var record = DeathRuntime.records(server).get(uuid);
            if (record != null) {
                title = record.name();
                description = record.outcome() == DeathPolicy.Outcome.PERMANENT
                        ? "Permanent death. This character can spectate for the remainder of the run."
                        : "Spectating after death. Restore participation when the player is ready.";
                boolean restore = DeathRuntime.canRestore(server, uuid);
                if (record.outcome() == DeathPolicy.Outcome.SPECTATOR)
                    controls.add(new Control(Action.DEATH_RESTORE, "Restore participation", restore,
                            restore ? "" : "The player must be online, alive and still enrolled.", true, ""));
            }
        } else if (id.equals("respawn")) {
            title = "Respawn location";
            description = "Current: " + (policy.respawn() == DeathPolicy.Respawn.PLAYER_OR_ROLE ? "Player / role destinations" : "Vanilla respawn")
                    + ". Player / role destinations use existing settings under Players and Player Roles, with vanilla as fallback.";
            for (var value : DeathPolicy.Respawn.values()) {
                boolean enabled = edit && value != policy.respawn();
                controls.add(new Control(Action.DEATH_POLICY_SET, value == DeathPolicy.Respawn.VANILLA ? "Vanilla respawn" : "Player / role destinations",
                        enabled, value == policy.respawn() ? "" : reason, false, value.name()));
            }
        } else if (List.of("default", "sculk", "player").contains(id)) {
            var selected = switch (id) {
                case "sculk" -> policy.onSculk();
                case "player" -> policy.killedByPlayer();
                default -> policy.fallback();
            };
            title = switch (id) {
                case "sculk" -> "Death on sculk";
                case "player" -> "Killed by another player";
                default -> "Default death outcome";
            };
            description = "Current: " + (selected == null ? "Use default" : selected.label())
                    + ". Respawn continues play. Spectator can be restored by a game master. Permanent death ends participation until a new run.";
            if (!id.equals("default")) controls.add(new Control(Action.DEATH_POLICY_SET, "Use default", edit && selected != null,
                    selected == null ? "" : reason, false, "DEFAULT"));
            for (var value : DeathPolicy.Outcome.values()) controls.add(new Control(Action.DEATH_POLICY_SET, value.label(),
                    edit && selected != value, selected == value ? "" : reason, false, value.name()));
        }
        facts.add(new Fact("Vanilla hardcore", server.isHardcore() ? "Enabled; vanilla permanent death still applies" : "Disabled"));
        return new Detail(id, title, description, facts, controls, null, null, null);
    }

    static String set(ServerPlayerEntity actor, String id, String argument) throws java.io.IOException {
        var p = DeathRuntime.policy(actor.getEntityWorld().getServer());
        DeathPolicy next;
        if (id.equals("respawn")) next = new DeathPolicy(p.fallback(), p.onSculk(), p.killedByPlayer(), DeathPolicy.Respawn.valueOf(argument));
        else {
            var value = argument.equals("DEFAULT") ? null : DeathPolicy.Outcome.valueOf(argument);
            next = switch (id) {
                case "default" -> new DeathPolicy(value, p.onSculk(), p.killedByPlayer(), p.respawn());
                case "sculk" -> new DeathPolicy(p.fallback(), value, p.killedByPlayer(), p.respawn());
                case "player" -> new DeathPolicy(p.fallback(), p.onSculk(), value, p.respawn());
                default -> throw new IllegalArgumentException("Choose a death outcome rule.");
            };
        }
        DeathRuntime.configure(actor, next);
        return "Death policy saved.";
    }
}
