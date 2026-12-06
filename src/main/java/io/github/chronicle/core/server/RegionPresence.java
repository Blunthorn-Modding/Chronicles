package io.github.chronicle.core.server;

import io.github.chronicle.core.authoring.AuthoringSite;
import io.github.chronicle.core.authoring.BlockPosition;
import net.minecraft.entity.Entity;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/** The position used for activities that count players inside an authored region. */
public final class RegionPresence {
    private static final Identifier SIT_SEAT = Identifier.of("sit", "entity_sit");

    private RegionPresence() { }

    public static boolean isSeat(Entity entity) {
        return entity != null && SIT_SEAT.equals(Registries.ENTITY_TYPE.getId(entity.getType()));
    }

    public static boolean inside(ServerPlayerEntity player, AuthoringSite.Region region) {
        if (!player.getEntityWorld().getRegistryKey().getValue().toString().equals(region.dimension())) return false;
        Vec3d seated = seatedPosition(player);
        if (seated == null) return region.contains(position(player.getBlockPos()));
        BlockPos head = BlockPos.ofFloored(seated);
        return region.contains(position(head)) || region.contains(position(head.down()));
    }

    private static BlockPosition position(BlockPos pos) {
        return new BlockPosition(pos.getX(), pos.getY(), pos.getZ());
    }

    static Vec3d seatedPosition(ServerPlayerEntity player) {
        Entity seat = player.getVehicle();
        if (!isSeat(seat) || seat.getEntityWorld() != player.getEntityWorld()) return null;
        // Sit puts its entity at the center of the chair block. Use the space above
        // that block so a region starting at standing height still includes the chair.
        return Vec3d.ofCenter(seat.getBlockPos().up());
    }
}
