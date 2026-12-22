package io.github.chronicle.core.server;

import io.github.chronicle.core.authoring.AuthoringSite;
import io.github.chronicle.core.death.DeathPolicy;
import io.github.chronicle.core.menu.CoreMenuModel.Entry;
import io.github.chronicle.core.menu.CoreMenuModel.Picker;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Queries the live registries and map catalogue, so installed companion causes are included. */
final class DeathRuleCatalog {
    private record CauseLabel(String group, String label) { }
    private static final Map<String, CauseLabel> VANILLA_CAUSES = vanillaCauses();
    private static final List<String> CAUSE_GROUPS = List.of("Combat", "Projectiles", "Explosions", "Fire & heat",
            "Falling & impacts", "Environment", "Magic", "Other", "Mod damage");

    private DeathRuleCatalog() { }

    static Picker picker(MinecraftServer server, String selector, String query, int index) {
        var kind = DeathPolicy.Kind.valueOf(selector.substring("DEATH_".length()));
        String group = "", search = query;
        int separator = query.indexOf('\n');
        if (separator >= 0) {
            group = query.substring(0, separator);
            search = query.substring(separator + 1);
        }
        String selectedGroup = group;
        String needle = search.toLowerCase(Locale.ROOT).strip();
        var available = entries(server, kind, null).stream()
                .filter(entry -> selectedGroup.isEmpty() || entry.kind().equals(selectedGroup))
                .filter(entry -> (entry.id() + " " + entry.label() + " " + entry.kind() + " " + entry.description())
                        .toLowerCase(Locale.ROOT).contains(needle)).toList();
        int pages = Math.max(1, (available.size() + 11) / 12);
        int page = Math.min(index, pages - 1);
        return new Picker(selector, query, page, pages, available.subList(page * 12, Math.min(available.size(), (page + 1) * 12)));
    }

    static void validate(MinecraftServer server, DeathPolicy.Rule rule) {
        for (var condition : rule.conditions()) {
            var available = entries(server, condition.kind(), Set.copyOf(condition.values())).stream().map(Entry::id)
                    .collect(java.util.stream.Collectors.toSet());
            for (String value : condition.values()) {
                if (!available.contains(value)) throw new IllegalArgumentException("Unavailable " + condition.kind().label() + ": " + value);
            }
        }
    }

    static Map<String, String> labels(MinecraftServer server, List<DeathPolicy.Condition> conditions) {
        var desired = new java.util.EnumMap<DeathPolicy.Kind, Set<String>>(DeathPolicy.Kind.class);
        for (var condition : conditions) desired.computeIfAbsent(condition.kind(), ignored -> new java.util.HashSet<>()).addAll(condition.values());
        var result = new LinkedHashMap<String, String>();
        for (var entry : desired.entrySet()) {
            for (String value : entry.getValue()) result.put(entry.getKey().name() + ":" + value, shortText("Unavailable: " + value));
            for (var option : entries(server, entry.getKey(), entry.getValue())) result.put(entry.getKey().name() + ":" + option.id(), option.label());
        }
        return Map.copyOf(result);
    }

    private static List<Entry> entries(MinecraftServer server, DeathPolicy.Kind kind, Set<String> selected) {
        var result = new ArrayList<Entry>();
        switch (kind) {
            case CAUSE -> {
                for (Identifier id : server.getRegistryManager().getOrThrow(RegistryKeys.DAMAGE_TYPE).getIds()) {
                    if (!includes(selected, id.toString())) continue;
                    var known = VANILLA_CAUSES.get(id.toString());
                    String label = known != null ? known.label() : readable(id);
                    String group = known != null ? known.group() : id.getNamespace().equals("minecraft") ? "Other" : "Mod damage";
                    add(result, id.toString(), label, group, selected);
                }
                result.sort(Comparator.comparingInt((Entry entry) -> CAUSE_GROUPS.indexOf(entry.kind())).thenComparing(Entry::label));
                return result;
            }
            case ATTACKER, RECENT_ATTACKER -> {
                add(result, "player", "Another player", "General", selected);
                add(result, "mob", "Any mob", "General", selected);
                add(result, "owned_mob", "Player-owned mob", "General", selected);
                if (kind == DeathPolicy.Kind.ATTACKER) {
                    add(result, "self", "Self", "General", selected);
                    add(result, "none", "No responsible entity", "General", selected);
                }
                for (Identifier id : Registries.ENTITY_TYPE.getIds()) if (includes(selected, id.toString()))
                    add(result, id.toString(), Registries.ENTITY_TYPE.get(id).getName().getString(), "Entity type", selected);
            }
            case REGION -> {
                for (var site : AuthoringRuntime.get(server).service().state().sites().values()) {
                    if (site instanceof AuthoringSite.Region region) add(result, region.id(), region.id(), "Region", selected);
                }
            }
            case DIMENSION -> {
                for (var key : server.getWorldRegistryKeys()) add(result, key.getValue().toString(), readable(key.getValue()), "Dimension", selected);
            }
            case BIOME -> {
                for (var id : server.getRegistryManager().getOrThrow(RegistryKeys.BIOME).getIds())
                    add(result, id.toString(), readable(id), "Biome", selected);
            }
            case SURFACE -> {
                for (var id : Registries.BLOCK.getIds()) if (includes(selected, id.toString()))
                    add(result, id.toString(), Registries.BLOCK.get(id).getName().getString(), "Block", selected);
                Registries.BLOCK.streamTags().forEach(tag -> {
                    Identifier id = tag.getTag().id();
                    String label = id.equals(Identifier.of("chronicle_core", "permanent_death_sculk")) ? "Sculk (any variant)" : readable(id);
                    add(result, "#" + id, label, "Block tag", selected);
                });
            }
            case EFFECT -> {
                for (var id : Registries.STATUS_EFFECT.getIds()) if (includes(selected, id.toString()))
                    add(result, id.toString(), Registries.STATUS_EFFECT.get(id).getName().getString(), "Status effect", selected);
            }
            case ROLE -> {
                if (PlayerRoles.ready(server)) for (var role : PlayerRoles.definitions(server).values())
                    add(result, role.id(), role.name(), "Player role", selected);
            }
        }
        result.sort(Comparator.comparingInt((Entry entry) -> entry.kind().equals("General") ? 0 : 1)
                .thenComparing(Entry::kind).thenComparing(Entry::label, String.CASE_INSENSITIVE_ORDER).thenComparing(Entry::id));
        return result;
    }

    static String causeLabel(String id) {
        if (id.isEmpty()) return "Unknown";
        var known = VANILLA_CAUSES.get(id);
        if (known != null) return known.label();
        var identifier = Identifier.tryParse(id);
        return identifier == null ? id : readable(identifier);
    }

    private static boolean includes(Set<String> selected, String id) { return selected == null || selected.contains(id); }

    private static void add(List<Entry> result, String id, String label, String group, Set<String> selected) {
        if (id.length() <= 160 && includes(selected, id)) result.add(new Entry(id, shortText(label), id, group, id, 0));
    }

    private static String shortText(String value) { return value.substring(0, Math.min(value.length(), 160)); }

    private static String readable(Identifier id) {
        String text = id.getPath().replace('_', ' ').replace('/', ' ');
        return text.isEmpty() ? id.toString() : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private static Map<String, CauseLabel> vanillaCauses() {
        var map = new LinkedHashMap<String, CauseLabel>();
        group(map, "Combat", "player_attack", "Player attack", "mob_attack", "Mob attack", "mob_attack_no_aggro", "Passive mob attack",
                "mace_smash", "Mace attack", "thorns", "Thorns", "sonic_boom", "Sonic boom", "sting", "Sting");
        group(map, "Projectiles", "arrow", "Arrow", "trident", "Trident", "thrown", "Thrown item", "mob_projectile", "Mob projectile",
                "spit", "Spit", "fireball", "Fireball", "unattributed_fireball", "Unattributed fireball", "wither_skull", "Wither skull",
                "wind_charge", "Wind charge", "fireworks", "Fireworks");
        group(map, "Explosions", "explosion", "Explosion", "player_explosion", "Player-caused explosion", "bad_respawn_point", "Exploding bed or respawn anchor");
        group(map, "Fire & heat", "in_fire", "Contact with fire", "on_fire", "Burning", "campfire", "Campfire", "lava", "Lava", "hot_floor", "Hot block");
        group(map, "Falling & impacts", "fall", "Falling", "fly_into_wall", "Elytra collision", "falling_anvil", "Falling anvil", "falling_block", "Falling block",
                "falling_stalactite", "Falling stalactite", "stalagmite", "Pointed dripstone", "ender_pearl", "Ender pearl");
        group(map, "Environment", "drown", "Drowning", "in_wall", "Suffocation", "cramming", "Entity cramming", "freeze", "Freezing",
                "lightning_bolt", "Lightning", "starve", "Starvation", "dry_out", "Dehydration", "cactus", "Cactus", "sweet_berry_bush", "Sweet berry bush",
                "out_of_world", "Void", "outside_border", "World border");
        group(map, "Magic", "magic", "Magic damage", "indirect_magic", "Indirect magic damage", "wither", "Wither", "dragon_breath", "Dragon's breath");
        group(map, "Other", "generic", "Generic damage", "generic_kill", "Kill command");
        return Map.copyOf(map);
    }

    private static void group(Map<String, CauseLabel> map, String group, String... pairs) {
        for (int index = 0; index < pairs.length; index += 2) map.put("minecraft:" + pairs[index], new CauseLabel(group, pairs[index + 1]));
    }
}
