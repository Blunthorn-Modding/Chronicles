package io.github.chronicle.core.mixin;

import io.github.chronicle.core.client.PronounRenderState;
import io.github.chronicle.core.server.Profiles;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.EntityAttachmentType;
import net.minecraft.entity.LivingEntity;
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
    @Inject(method = "render(Lnet/minecraft/client/network/AbstractClientPlayerEntity;FFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V", at = @At("HEAD"))
    private void chronicle$copyPronouns(AbstractClientPlayerEntity player, float yaw, float tickProgress,
                                        MatrixStack matrices, VertexConsumerProvider vertices, int light, CallbackInfo ci) {
        String pronouns = Profiles.clientPronouns(player.getUuid());
        ((PronounRenderState) player).chronicle$pronouns(pronouns);
        var client = MinecraftClient.getInstance();
        boolean visible = !pronouns.isEmpty() && ((LivingNameplateAccessor)(Object)this).chronicle$hasLabel(player);
        io.github.chronicle.core.client.testing.PronounNameplateSmoke.observe(player, pronouns, visible);
    }

    @Inject(method = "renderLabelIfPresent(Lnet/minecraft/client/network/AbstractClientPlayerEntity;Lnet/minecraft/text/Text;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;IF)V", at = @At("TAIL"))
    private void chronicle$renderPronouns(AbstractClientPlayerEntity player, Text displayName, MatrixStack matrices,
                                          VertexConsumerProvider vertices, int light, float tickProgress, CallbackInfo ci) {
        String pronouns = ((PronounRenderState) player).chronicle$pronouns();
        if (pronouns.isEmpty()) return;
        var client = MinecraftClient.getInstance();
        if (client.getEntityRenderDispatcher().getSquaredDistanceToCamera(player) > 4096.0) return;
        var labelPos = player.getAttachments().getPointNullable(EntityAttachmentType.NAME_TAG, 0, player.getYaw(tickProgress));
        if (labelPos == null) return;

        matrices.push();
        matrices.translate(labelPos.x, labelPos.y + 0.5, labelPos.z);
        matrices.multiply(client.getEntityRenderDispatcher().getRotation());
        matrices.scale(0.025f * chronicle$PRONOUN_SCALE, -0.025f * chronicle$PRONOUN_SCALE, 0.025f * chronicle$PRONOUN_SCALE);
        var matrix = matrices.peek().getPositionMatrix();
        Text label = Text.literal(pronouns).formatted(Formatting.GRAY);
        TextRenderer renderer = client.textRenderer;
        float x = -renderer.getWidth(label) / 2.0f;
        boolean seeThrough = !player.isSneaky();
        int background = (int) (client.options.getTextBackgroundOpacity(0.25f) * 255.0f) << 24;
        // Keep the baseline below the unchanged main name while reducing glyph size.
        float y = 10.0f / chronicle$PRONOUN_SCALE;
        renderer.draw(label, x, y, 0x20FFFFFF, false, matrix, vertices,
                seeThrough ? TextRenderer.TextLayerType.SEE_THROUGH : TextRenderer.TextLayerType.NORMAL,
                background, light);
        if (seeThrough) {
            renderer.draw(label, x, y, -1, false, matrix, vertices,
                    TextRenderer.TextLayerType.NORMAL, 0, light);
        }
        matrices.pop();
    }
}
