package io.github.chronicle.core.server;

import io.github.chronicle.core.campaign.SessionGameplayPolicy;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.network.packet.s2c.play.BlockUpdateS2CPacket;
import net.minecraft.util.math.BlockPos;
import net.minecraft.item.ItemStack;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.block.CakeBlock;
import net.minecraft.block.CandleCakeBlock;

/** Shared server-authoritative gameplay boundary; no gamemode or operator bypass for survival. */
public final class SessionGameplay {
    private static Boolean clientSurvivalFrozen;
    private SessionGameplay() { }
    public static boolean frozen(MinecraftServer server) {
        if (!server.isOnThread()) throw new IllegalStateException("Session gameplay requires the server thread.");
        var service = ChronicleRuntime.available(server);
        return SessionGameplayPolicy.frozen(service == null ? null : service.state().phase(), RuntimeHolds.reason(server) != null);
    }
    /** Map work while frozen requires the explicit server-global Building Mode. */
    public static boolean canBuild(ServerPlayerEntity player) {
        var server = player.getServerWorld().getServer();
        if (!server.isOnThread()) throw new IllegalStateException("Session gameplay requires the server thread.");
        var service = ChronicleRuntime.available(server);
        return SessionGameplayPolicy.canBuild(service == null ? null : service.state().phase(),
                RuntimeHolds.reason(server) != null, SessionBuilding.enabled(server));
    }
    public static boolean simulationFrozen(MinecraftServer server) {
        if (!server.isOnThread()) throw new IllegalStateException("Session gameplay requires the server thread.");
        var service = ChronicleRuntime.available(server);
        return SessionGameplayPolicy.simulationFrozen(service == null ? null : service.state().phase(),
                RuntimeHolds.reason(server) != null, SessionBuilding.enabled(server));
    }
    /** Client-thread presentation snapshot; server players always use authoritative campaign state. */
    public static void clientSurvivalState(Boolean frozen) { clientSurvivalFrozen = frozen; }
    public static boolean frozen(PlayerEntity player) {
        if (player instanceof ServerPlayerEntity actor) return frozen(actor.getWorld().getServer());
        return player.getWorld().isClient() && (clientSurvivalFrozen != null
                ? clientSurvivalFrozen : player.getWorld().getTickManager().isFrozen());
    }
    public static boolean canUseItem(ServerPlayerEntity player, ItemStack stack) {
        return canBuild(player) && (!frozen(player) || stack.getUseAction() != net.minecraft.util.UseAction.EAT && stack.getUseAction() != net.minecraft.util.UseAction.DRINK);
    }
    public static boolean canUseBlock(ServerPlayerEntity player, ItemStack stack, BlockPos pos) {
        if (!canUseItem(player, stack)) return false;
        if (!frozen(player)) return true;
        var chunk = player.getServerWorld().getChunkManager().getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return false;
        var block = chunk.getBlockState(pos).getBlock();
        return !(block instanceof CakeBlock) && !(block instanceof CandleCakeBlock);
    }
    public static void correctInventory(ServerPlayerEntity player) {
        player.playerScreenHandler.syncState();
        if (player.currentScreenHandler != player.playerScreenHandler) player.currentScreenHandler.syncState();
    }
    /** Packet targets are untrusted: never acquire a chunk to reject a prediction. */
    public static void correctBlock(ServerPlayerEntity player, BlockPos pos) {
        var world = player.getServerWorld();
        var chunk = world.getChunkManager().getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk != null && !world.isOutOfHeightLimit(pos))
            player.networkHandler.sendPacket(new BlockUpdateS2CPacket(pos, chunk.getBlockState(pos)));
    }
}
