package io.github.chronicle.core.mixin;

import io.github.chronicle.core.server.VillagerTradeRuntime;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(VillagerEntity.class)
abstract class VillagerTradePoolMixin {
    @Unique private String chronicle$tradeRefresh = "";

    @Inject(method = "fillRecipes", at = @At("HEAD"), cancellable = true)
    private void chronicle$roll(CallbackInfo ci) {
        if (VillagerTradeRuntime.fill((VillagerEntity)(Object)this)) ci.cancel();
    }

    @Inject(method = "interactMob", at = @At("HEAD"))
    private void chronicle$refresh(PlayerEntity player, Hand hand, CallbackInfoReturnable<ActionResult> ci) {
        if (!player.isSpectator()) chronicle$tradeRefresh = VillagerTradeRuntime.refresh((VillagerEntity)(Object)this, chronicle$tradeRefresh);
    }

    @Inject(method = "writeCustomDataToNbt", at = @At("TAIL"))
    private void chronicle$writeRefresh(NbtCompound nbt, CallbackInfo ci) {
        if (!chronicle$tradeRefresh.isEmpty()) nbt.putString("chronicle_trade_refresh", chronicle$tradeRefresh);
    }

    @Inject(method = "readCustomDataFromNbt", at = @At("TAIL"))
    private void chronicle$readRefresh(NbtCompound nbt, CallbackInfo ci) {
        String value = nbt.getString("chronicle_trade_refresh");
        chronicle$tradeRefresh = value.length() == 36 ? value : "";
    }
}
