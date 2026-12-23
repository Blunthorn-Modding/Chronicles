package io.github.chronicle.core.mixin;

import io.github.chronicle.core.server.RegionAccess;
import net.minecraft.entity.Entity;
import net.minecraft.network.ClientConnection;
import net.minecraft.server.PlayerManager;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.world.TeleportTarget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerManager.class)
public abstract class RegionAccessPlayerManagerMixin {
    @Inject(method = "onPlayerConnect", at = @At("HEAD"), cancellable = true)
    private void chronicle$guardLogin(ClientConnection connection, ServerPlayerEntity player, ConnectedClientData data, CallbackInfo callback) {
        try {
            var exit = RegionAccess.admissionExit(player, player.getServerWorld(), player.getPos());
            if (exit != null) player.refreshPositionAndAngles(exit.x(), exit.y(), exit.z(), exit.yaw(), exit.pitch());
        } catch (IllegalStateException refusal) {
            connection.disconnect(chronicle$unsafeArrival());
            callback.cancel();
        }
    }

    // 1.21.1 removes the old player before resolving its destination. Prepare and
    // validate that destination at HEAD, before any player-list or world mutation.
    @org.spongepowered.asm.mixin.Unique
    private final java.util.Map<ServerPlayerEntity, TeleportTarget> chronicle$respawns = new java.util.IdentityHashMap<>();

    @Inject(method = "respawnPlayer", at = @At("HEAD"), cancellable = true)
    private void chronicle$prepareRespawn(ServerPlayerEntity player, boolean alive, Entity.RemovalReason reason,
                                           CallbackInfoReturnable<ServerPlayerEntity> callback) {
        try {
            var vanilla = player.getRespawnTarget(alive, TeleportTarget.NO_OP);
            chronicle$respawns.put(player, RegionAccess.guardRespawn(player, vanilla));
        } catch (IllegalStateException refusal) {
            chronicle$respawns.remove(player);
            player.networkHandler.disconnect(chronicle$unsafeArrival());
            callback.setReturnValue(player);
        }
    }

    @Redirect(method = "respawnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/network/ServerPlayerEntity;getRespawnTarget(ZLnet/minecraft/world/TeleportTarget$PostDimensionTransition;)Lnet/minecraft/world/TeleportTarget;"))
    private TeleportTarget chronicle$preparedRespawnTarget(ServerPlayerEntity player, boolean consumeAnchor, TeleportTarget.PostDimensionTransition transition) {
        var target = chronicle$respawns.remove(player);
        if (target == null) throw new IllegalStateException("Respawn destination was not prepared.");
        return target;
    }

    @Inject(method = "respawnPlayer", at = @At("RETURN"))
    private void chronicle$finishRespawn(ServerPlayerEntity player, boolean alive, Entity.RemovalReason reason,
                                         CallbackInfoReturnable<ServerPlayerEntity> callback) {
        chronicle$respawns.remove(player);
    }

    private static Text chronicle$unsafeArrival() {
        return Text.literal("The guarded Region has no safe, loaded outside Point. Ask an operator to check Region access.");
    }
}
