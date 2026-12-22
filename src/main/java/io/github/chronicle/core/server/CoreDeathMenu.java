package io.github.chronicle.core.server;

import io.github.chronicle.core.death.DeathPolicy;
import io.github.chronicle.core.menu.CoreMenuFilters;
import io.github.chronicle.core.menu.CoreMenuModel.*;
import io.github.chronicle.core.menu.DeathEditorForm;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Ordinary Core menu selection and the server-authoritative death policy operations. */
final class CoreDeathMenu {
    private CoreDeathMenu() { }

    static List<Entry> entries(MinecraftServer server, String filter) {
        var result = new ArrayList<Entry>();
        if (CoreMenuFilters.DEATH_PLAYERS.equals(filter)) {
            DeathRuntime.records(server).entrySet().stream()
                    .sorted(Comparator.comparing((Map.Entry<UUID, io.github.chronicle.core.death.DeathStore.Record> entry) -> entry.getValue().name())
                            .thenComparing(Map.Entry::getKey))
                    .forEach(entry -> result.add(new Entry("death:" + entry.getKey(), entry.getValue().name() + " · " + entry.getValue().outcome().label(),
                            entry.getValue().outcome().label(), "DEATH", "", 0)));
            return List.copyOf(result);
        }
        result.add(new Entry("default", "Default death outcome", "Applies when no conditional rule matches.", "DEATH", "", 0));
        var rules = DeathRuntime.policy(server).rules();
        for (int index = 0; index < rules.size(); index++) {
            var rule = rules.get(index);
            result.add(new Entry(key(rule.id()), (index + 1) + ". " + rule.name() + " · " + rule.outcome().label(),
                    rule.name() + " — " + rule.outcome().label() + ". First matching rule wins.", "DEATH", rule.id().toString(), 0));
        }
        return List.copyOf(result);
    }

    static String key(UUID id) { return "rule:" + id; }

    static Detail detail(ServerPlayerEntity actor, String id, String filter) {
        var server = actor.getEntityWorld().getServer();
        var policy = DeathRuntime.policy(server);
        String title = "Death", description = "The first matching death rule determines the outcome.";
        var controls = new ArrayList<Control>();
        var facts = new ArrayList<Fact>();
        boolean edit = DeathRuntime.ready(server) && AuthoringRuntime.isAuthor(actor) && AuthoringRuntime.editable(server)
                && RuntimeHolds.reason(server) == null;
        String reason = edit ? "" : "Pause or stop play and enable Editing.";
        if (!DeathRuntime.ready(server)) description = "Death policy is unavailable. Inspect the server log.";

        if (CoreMenuFilters.DEATH_PLAYERS.equals(filter)) {
            title = "Affected players";
            description = "Players with recorded spectator or permanent death outcomes.";
            if (id.startsWith("death:")) {
                UUID uuid = UUID.fromString(id.substring(6));
                var record = DeathRuntime.records(server).get(uuid);
                if (record != null) {
                    title = record.name();
                    description = record.outcome() == DeathPolicy.Outcome.PERMANENT
                            ? "This character may spectate for the remainder of the run."
                            : "This player can resume participation when restored.";
                    facts.add(new Fact("Outcome", record.outcome().label()));
                    facts.add(new Fact("Rule", record.ruleName().isBlank() ? "Unknown (earlier death record)" : record.ruleName()));
                    facts.add(new Fact("Cause", DeathRuleCatalog.causeLabel(record.causeId())));
                    if (record.outcome() == DeathPolicy.Outcome.SPECTATOR) {
                        boolean restore = DeathRuntime.canRestore(server, uuid);
                        controls.add(new Control(Action.DEATH_RESTORE, "Restore participation…", restore,
                                restore ? "" : "The player must be online, alive and still enrolled.", true, ""));
                    }
                }
            }
        } else {
            controls.add(new Control(Action.DEATH_RULE_NEW, "+ Add rule", edit && policy.rules().size() < 128,
                    policy.rules().size() >= 128 ? "The maximum number of rules has been reached." : reason, false, ""));
            if (id.equals("default")) {
                title = "Default death outcome";
                description = "Applies when no conditional rule matches. Current: " + policy.fallback().label() + ".";
                for (var value : DeathPolicy.Outcome.values()) controls.add(new Control(Action.DEATH_POLICY_SET, value.label(),
                        edit && policy.fallback() != value, policy.fallback() == value ? "" : reason, false, value.name()));
            } else if (id.startsWith("rule:")) {
                int index = index(policy, id);
                var rule = policy.rules().get(index);
                title = rule.name();
                description = "First matching rule wins.";
                facts.add(new Fact("Outcome", rule.outcome().label()));
                facts.add(new Fact("Match", rule.match() == DeathPolicy.Match.ALL ? "All conditions must match" : "Any condition may match"));
                var labels = DeathRuleCatalog.labels(server, rule.conditions());
                for (int conditionIndex = 0; conditionIndex < rule.conditions().size(); conditionIndex++) {
                    var condition = rule.conditions().get(conditionIndex);
                    var names = condition.values().stream().map(value -> labels.get(condition.kind().name() + ":" + value)).toList();
                    String value = String.join(" or ", names.subList(0, Math.min(names.size(), 6)))
                            + (names.size() > 6 ? " and " + (names.size() - 6) + " more" : "")
                            + (condition.kind() == DeathPolicy.Kind.RECENT_ATTACKER ? " within " + condition.recentSeconds()
                            + (condition.recentSeconds() == 1 ? " second" : " seconds") : "");
                    facts.add(new Fact("Condition " + (conditionIndex + 1), condition.kind().label() + " — " + value));
                }
                facts.add(new Fact("Priority", (index + 1) + " of " + policy.rules().size()));
                controls.add(new Control(Action.DEATH_RULE_EDIT, "Edit rule…", edit, reason, false, ""));
                controls.add(new Control(Action.DEATH_RULE_MOVE, "Move up", edit && index > 0, index == 0 ? "" : reason, false, "UP"));
                controls.add(new Control(Action.DEATH_RULE_MOVE, "Move down", edit && index + 1 < policy.rules().size(), index + 1 == policy.rules().size() ? "" : reason, false, "DOWN"));
                controls.add(new Control(Action.DEATH_RULE_DELETE, "Delete rule…", edit, reason, true, ""));
            }
        }
        facts.add(new Fact("Vanilla hardcore", server.isHardcore() ? "Enabled; vanilla permanent death still applies" : "Disabled"));
        return new Detail(id, title, description, facts, controls, null, null, null);
    }

    static void setDefault(ServerPlayerEntity actor, String argument) throws IOException {
        var p = DeathRuntime.policy(actor.getEntityWorld().getServer());
        DeathRuntime.configure(actor, new DeathPolicy(DeathPolicy.Outcome.valueOf(argument), p.rules()));
    }

    static DeathEditorForm create(MinecraftServer server) {
        if (DeathRuntime.policy(server).rules().size() >= 128) throw new IllegalStateException("The maximum number of death rules has been reached.");
        return new DeathEditorForm(UUID.randomUUID(), "", DeathPolicy.Outcome.PERMANENT, DeathPolicy.Match.ALL, List.of(), true, Map.of());
    }

    static DeathEditorForm edit(MinecraftServer server, String id) {
        var p = DeathRuntime.policy(server);
        var rule = p.rules().get(index(p, id));
        return new DeathEditorForm(rule.id(), rule.name(), rule.outcome(), rule.match(), rule.conditions(), false,
                DeathRuleCatalog.labels(server, rule.conditions()));
    }

    static void save(ServerPlayerEntity actor, DeathEditorForm expected, DeathPolicy.Rule rule) throws IOException {
        var server = actor.getEntityWorld().getServer();
        if (expected == null || !expected.id().equals(rule.id())) throw new IllegalStateException("Open this death rule for editing first.");
        DeathRuleCatalog.validate(server, rule);
        var policy = DeathRuntime.policy(server);
        var rules = new ArrayList<>(policy.rules());
        if (expected.creating()) {
            rules.add(rule);
        } else {
            int position = index(policy, key(expected.id()));
            rules.set(position, rule);
        }
        DeathRuntime.configure(actor, new DeathPolicy(policy.fallback(), rules));
    }

    static int index(DeathPolicy policy, String id) {
        for (int index = 0; index < policy.rules().size(); index++) if (key(policy.rules().get(index).id()).equals(id)) return index;
        throw new IllegalArgumentException("Choose an existing death rule.");
    }

    static void move(ServerPlayerEntity actor, String id, String direction) throws IOException {
        var policy = DeathRuntime.policy(actor.getEntityWorld().getServer());
        int index = index(policy, id);
        var rules = new ArrayList<>(policy.rules());
        int destination = index + switch (direction) {
            case "UP" -> -1;
            case "DOWN" -> 1;
            default -> throw new IllegalArgumentException("Choose a priority direction.");
        };
        if (destination < 0 || destination >= rules.size()) throw new IllegalArgumentException("The rule is already at that end of the list.");
        java.util.Collections.swap(rules, index, destination);
        DeathRuntime.configure(actor, new DeathPolicy(policy.fallback(), rules));
    }

    static void delete(ServerPlayerEntity actor, String id) throws IOException {
        var policy = DeathRuntime.policy(actor.getEntityWorld().getServer());
        var rules = new ArrayList<>(policy.rules());
        rules.remove(index(policy, id));
        DeathRuntime.configure(actor, new DeathPolicy(policy.fallback(), rules));
    }
}
