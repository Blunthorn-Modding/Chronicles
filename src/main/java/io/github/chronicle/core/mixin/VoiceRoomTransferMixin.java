package io.github.chronicle.core.mixin;

import io.github.chronicle.core.server.VoiceRooms;
import io.github.chronicle.core.server.RegionPresence;
import net.minecraft.entity.Entity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.world.TeleportTarget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayerEntity.class)
public abstract class VoiceRoomTransferMixin {
    @Inject(method = "startRiding", at = @At("HEAD"))
    private void chronicle$invalidateVoiceBeforeMount(Entity vehicle, boolean force, boolean emitEvent,
                                                       CallbackInfoReturnable<Boolean> ci) {
        if (RegionPresence.isSeat(vehicle)) VoiceRooms.beforeTransfer((ServerPlayerEntity) (Object) this);
    }

    @Inject(method = "startRiding", at = @At("RETURN"))
    private void chronicle$publishVoiceAfterMount(Entity vehicle, boolean force, boolean emitEvent,
                                                 CallbackInfoReturnable<Boolean> ci) {
        if (RegionPresence.isSeat(vehicle)) VoiceRooms.afterTransfer((ServerPlayerEntity) (Object) this);
    }

    @Inject(method = "dismountVehicle", at = @At("HEAD"))
    private void chronicle$invalidateVoiceBeforeDismount(CallbackInfo ci) {
        VoiceRooms.beforeTransfer((ServerPlayerEntity) (Object) this);
    }

    @Inject(method = "dismountVehicle", at = @At("RETURN"))
    private void chronicle$publishVoiceAfterDismount(CallbackInfo ci) {
        VoiceRooms.afterTransfer((ServerPlayerEntity) (Object) this);
    }

    @Inject(method = "teleportTo", at = @At("HEAD"))
    private void chronicle$invalidateVoiceBeforeTransfer(TeleportTarget target, CallbackInfoReturnable<ServerPlayerEntity> ci) {
        VoiceRooms.beforeTransfer((ServerPlayerEntity) (Object) this);
    }
    @Inject(method = "teleportTo", at = @At("RETURN"))
    private void chronicle$publishVoiceAfterTransfer(TeleportTarget target, CallbackInfoReturnable<ServerPlayerEntity> ci) {
        VoiceRooms.afterTransfer((ServerPlayerEntity) (Object) this);
    }
}
