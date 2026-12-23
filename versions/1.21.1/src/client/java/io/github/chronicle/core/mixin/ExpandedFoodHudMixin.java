package io.github.chronicle.core.mixin;

import io.github.chronicle.core.client.hud.FoodHud;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InGameHud.class)
public abstract class ExpandedFoodHudMixin {
    @Inject(method = "renderFood", at = @At("HEAD"), cancellable = true)
    private void chronicle$renderExpandedFood(DrawContext context, PlayerEntity player, int top, int right, CallbackInfo ci) {
        if (FoodHud.renderReplacement(context, player)) ci.cancel();
    }

    @ModifyVariable(method = "renderStatusBars", at = @At(value = "CONSTANT", args = "stringValue=air"), index = 15)
    private int chronicle$moveAirAboveExpandedFood(int top) {
        var player = MinecraftClient.getInstance().player;
        return player == null ? top : top - FoodHud.additionalStatusHeight(player);
    }
}
