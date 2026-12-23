package io.github.chronicle.core.mixin;

import io.github.chronicle.core.server.SessionGameplay;
import net.minecraft.entity.player.HungerManager;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Peaceful replenishment bypasses HungerManager.update and must share the same boundary. */
@Mixin(PlayerEntity.class)
abstract class PausedPeacefulHungerMixin {
    @Redirect(method="tickMovement", at=@At(value="INVOKE", target="Lnet/minecraft/entity/player/HungerManager;setSaturationLevel(F)V"), require=1)
    private void chronicle$peacefulSaturation(HungerManager hunger, float saturation) {
        if (!SessionGameplay.frozen((PlayerEntity)(Object)this)) hunger.setSaturationLevel(saturation);
    }

    @Redirect(method="tickMovement", at=@At(value="INVOKE", target="Lnet/minecraft/entity/player/HungerManager;setFoodLevel(I)V"), require=1)
    private void chronicle$peacefulFood(HungerManager hunger, int food) {
        if (!SessionGameplay.frozen((PlayerEntity)(Object)this)) hunger.setFoodLevel(food);
    }
}
