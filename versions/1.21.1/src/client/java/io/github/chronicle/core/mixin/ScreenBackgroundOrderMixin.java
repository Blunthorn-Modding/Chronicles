package io.github.chronicle.core.mixin;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Preserve the newer background-before-content contract for Chronicle's shared screens. */
@Mixin(Screen.class)
abstract class ScreenBackgroundOrderMixin {
    @Unique private static boolean chronicle$screen(Screen screen) {
        return screen.getClass().getName().startsWith("io.github.chronicle.");
    }

    @Inject(method = "renderWithTooltip", at = @At("HEAD"), require = 1, allow = 1)
    private void chronicle$backgroundBeforeContent(DrawContext context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        Screen screen = (Screen)(Object)this;
        if (chronicle$screen(screen)) screen.renderBackground(context, mouseX, mouseY, delta);
    }

    @Redirect(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screen/Screen;renderBackground(Lnet/minecraft/client/gui/DrawContext;IIF)V"), require = 1, allow = 1)
    private void chronicle$avoidLateBackground(Screen screen, DrawContext context, int mouseX, int mouseY, float delta) {
        if (!chronicle$screen(screen)) screen.renderBackground(context, mouseX, mouseY, delta);
    }
}
