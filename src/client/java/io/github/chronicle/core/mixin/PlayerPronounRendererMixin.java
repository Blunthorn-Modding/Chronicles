package io.github.chronicle.core.mixin;

import io.github.chronicle.core.client.PronounRenderState;
import io.github.chronicle.core.server.Profiles;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.PlayerLikeEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerEntityRenderer.class)
public abstract class PlayerPronounRendererMixin {
    @Unique private static final float chronicle$PRONOUN_SCALE = 30f / 70f;
    @Inject(method = "updateRenderState(Lnet/minecraft/entity/PlayerLikeEntity;Lnet/minecraft/client/render/entity/state/PlayerEntityRenderState;F)V", at = @At("TAIL"))
    private void chronicle$copyPronouns(PlayerLikeEntity player, PlayerEntityRenderState state, float tickProgress, CallbackInfo ci) {
        ((PronounRenderState) state).chronicle$pronouns(player instanceof PlayerEntity ? Profiles.clientPronouns(player.getUuid()) : "");
    }

    @Inject(method = "renderLabelIfPresent(Lnet/minecraft/client/render/entity/state/PlayerEntityRenderState;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;Lnet/minecraft/client/render/state/CameraRenderState;)V", at = @At("TAIL"))
    private void chronicle$renderPronouns(PlayerEntityRenderState state, MatrixStack matrices,
                                         OrderedRenderCommandQueue queue, CameraRenderState camera, CallbackInfo ci) {
        String pronouns = ((PronounRenderState) state).chronicle$pronouns();
        // Vanilla decides visibility (teams, invisibility, HUD and distance).
        // Keep its name/score labels intact and put this line below that stack.
        boolean visible = state.displayName != null && state.nameLabelPos != null && !pronouns.isEmpty();
        io.github.chronicle.core.client.testing.PronounNameplateSmoke.observe(state, pronouns, visible);
        if (!visible) return;
        var anchor = state.nameLabelPos.add(0, -9 * 1.15 * 0.025, 0);
        matrices.push();
        try {
            // Anchor first so shrinking the text cannot move it into the main name.
            // submitLabel adds its own half-block offset; cancel that after anchoring.
            matrices.translate(anchor.x, anchor.y + 0.5, anchor.z);
            matrices.scale(chronicle$PRONOUN_SCALE, chronicle$PRONOUN_SCALE, chronicle$PRONOUN_SCALE);
            queue.submitLabel(matrices, new net.minecraft.util.math.Vec3d(0, -0.5, 0),
                    state.extraEars ? Math.round(-10f / chronicle$PRONOUN_SCALE) : 0,
                    Text.literal(pronouns).formatted(Formatting.GRAY), !state.sneaking, state.light, state.squaredDistanceToCamera, camera);
        } finally {
            matrices.pop();
        }
    }
}
