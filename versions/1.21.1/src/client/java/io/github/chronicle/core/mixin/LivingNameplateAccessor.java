package io.github.chronicle.core.mixin;

import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Player renderers inherit the vanilla nameplate gate from this class in 1.21.1. */
@Mixin(LivingEntityRenderer.class)
public interface LivingNameplateAccessor {
    @Invoker("hasLabel") boolean chronicle$hasLabel(LivingEntity player);
}
