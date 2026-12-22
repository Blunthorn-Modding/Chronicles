package io.github.chronicle.core.server;

import io.github.chronicle.core.authoring.AuthoringSite;
import io.github.chronicle.core.death.DeathPolicy;
import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.state.property.Properties;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Server-thread predicate adapter for persisted death-rule conditions. */
final class DeathConditionMatcher {
    private static final int TICKS_PER_SECOND = 20;

    private DeathConditionMatcher() { }

    static boolean matches(MinecraftServer server, ServerPlayerEntity player, DamageSource source,
                           Map<UUID, Deque<RecentAttacker>> recent, DeathPolicy.Condition condition) {
        return switch (condition.kind()) {
            case CAUSE -> contains(condition.values(), causeId(source));
            case ATTACKER -> anyAttacker(condition.values(), Attacker.from(player, source));
            case RECENT_ATTACKER -> recentAttacker(server, player, source, recent, condition);
            case REGION -> region(player, condition.values());
            case DIMENSION -> contains(condition.values(), player.getEntityWorld().getRegistryKey().getValue().toString());
            case BIOME -> biome(player, condition.values());
            case SURFACE -> surface(player, condition.values());
            case EFFECT -> effect(player, condition.values());
            case ROLE -> role(server, player, condition.values());
        };
    }

    static RecentAttacker attacker(ServerPlayerEntity victim, DamageSource source, long atTicks) {
        Attacker attacker = Attacker.from(victim, source);
        return attacker.recent() ? new RecentAttacker(atTicks, attacker.entityType(), attacker.player(), attacker.mob(), attacker.ownedMob()) : null;
    }

    private static boolean recentAttacker(MinecraftServer server, ServerPlayerEntity player, DamageSource source,
                                          Map<UUID, Deque<RecentAttacker>> histories, DeathPolicy.Condition condition) {
        long now = PlayRuntime.elapsedTicks(server);
        long minimum = now - (long) condition.recentSeconds() * TICKS_PER_SECOND;
        Attacker fatal = Attacker.from(player, source);
        if (fatal.recent() && anyAttacker(condition.values(), fatal)) return true;
        Deque<RecentAttacker> history = histories.get(player.getUuid());
        if (history == null) return false;
        // A short time window must not discard evidence needed by a later rule with a longer window.
        for (RecentAttacker attacker : history) if (attacker.atTicks() >= minimum && attacker.matches(condition.values())) return true;
        return false;
    }

    private static boolean region(ServerPlayerEntity player, List<String> values) {
        var sites = AuthoringRuntime.get(player.getEntityWorld().getServer()).service().state().sites();
        String dimension = player.getEntityWorld().getRegistryKey().getValue().toString();
        Box playerBounds = player.getBoundingBox();
        for (String id : values) {
            if (sites.get(id) instanceof AuthoringSite.Region region && region.dimension().equals(dimension)
                    && new Box(region.min().x(), region.min().y(), region.min().z(),
                    (double) region.max().x() + 1, (double) region.max().y() + 1, (double) region.max().z() + 1).intersects(playerBounds)) return true;
        }
        return false;
    }

    private static boolean biome(ServerPlayerEntity player, List<String> values) {
        return player.getEntityWorld().getBiome(player.getBlockPos()).getKey()
                .map(key -> contains(values, key.getValue().toString())).orElse(false);
    }

    private static boolean surface(ServerPlayerEntity player, List<String> values) {
        var bounds = player.getBoundingBox();
        var world = player.getEntityWorld();
        for (int x = (int) Math.floor(bounds.minX + 0.001); x <= (int) Math.floor(bounds.maxX - 0.001); x++) {
            for (int z = (int) Math.floor(bounds.minZ + 0.001); z <= (int) Math.floor(bounds.maxZ - 0.001); z++) {
                BlockPos support = new BlockPos(x, (int) Math.floor(bounds.minY - 0.05), z);
                if (!world.isChunkLoaded(support)) continue;
                if (matchesBlock(values, world.getBlockState(support))) return true;
                var feet = world.getBlockState(support.up());
                if (feet.contains(Properties.DOWN) && feet.get(Properties.DOWN) && matchesBlock(values, feet)) return true;
            }
        }
        return false;
    }

    private static boolean matchesBlock(List<String> values, net.minecraft.block.BlockState state) {
        for (String value : values) {
            if (value.startsWith("#")) {
                Identifier id = Identifier.tryParse(value.substring(1));
                if (id != null && state.isIn(TagKey.of(RegistryKeys.BLOCK, id))) return true;
            } else if (value.equals(Registries.BLOCK.getId(state.getBlock()).toString())) return true;
        }
        return false;
    }

    private static boolean effect(ServerPlayerEntity player, List<String> values) {
        return player.getStatusEffects().stream()
                .map(effect -> Registries.STATUS_EFFECT.getId(effect.getEffectType().value()).toString())
                .anyMatch(id -> contains(values, id));
    }

    private static boolean role(MinecraftServer server, ServerPlayerEntity player, List<String> values) {
        var role = PlayerRoles.roleFor(server, player.getUuid());
        return role != null && contains(values, role.id());
    }

    private static boolean anyAttacker(List<String> values, Attacker attacker) {
        for (String value : values) if (attacker.matches(value)) return true;
        return false;
    }

    static String causeId(DamageSource source) {
        return source.getTypeRegistryEntry().getKey().map(key -> key.getValue().toString()).orElse("");
    }

    private static boolean contains(List<String> values, String value) { return values.contains(value); }

    record RecentAttacker(long atTicks, String entityType, boolean player, boolean mob, boolean ownedMob) {
        boolean sameKind(RecentAttacker other) {
            return entityType.equals(other.entityType) && player == other.player && mob == other.mob && ownedMob == other.ownedMob;
        }
        boolean matches(List<String> values) {
            for (String value : values) {
                if (value.equals(entityType) || value.equals("player") && player || value.equals("mob") && mob
                        || value.equals("owned_mob") && ownedMob) return true;
            }
            return false;
        }
    }

    private record Attacker(String entityType, boolean player, boolean self, boolean mob, boolean ownedMob, boolean none) {
        static Attacker from(ServerPlayerEntity victim, DamageSource source) {
            Entity entity = source.getAttacker();
            if (entity == null) return new Attacker("", false, false, false, false, true);
            boolean isPlayer = entity instanceof ServerPlayerEntity && !entity.getUuid().equals(victim.getUuid());
            boolean isSelf = entity.getUuid().equals(victim.getUuid());
            boolean isMob = entity instanceof LivingEntity && !(entity instanceof ServerPlayerEntity);
            boolean owned = entity instanceof TameableEntity tameable && tameable.isTamed();
            return new Attacker(Registries.ENTITY_TYPE.getId(entity.getType()).toString(), isPlayer, isSelf, isMob, owned, false);
        }

        boolean matches(String value) {
            return value.equals(entityType) || value.equals("player") && player || value.equals("self") && self
                    || value.equals("mob") && mob || value.equals("owned_mob") && ownedMob || value.equals("none") && none;
        }

        boolean recent() { return !none && !self; }
    }
}
