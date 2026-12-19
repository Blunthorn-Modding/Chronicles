package io.github.chronicle.core.mixin;

import io.github.chronicle.core.client.PronounRenderState;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(PlayerEntityRenderState.class)
public abstract class PlayerPronounStateMixin implements PronounRenderState {
    @Unique private String chronicle$pronouns = "";
    @Override public String chronicle$pronouns() { return chronicle$pronouns; }
    @Override public void chronicle$pronouns(String value) { chronicle$pronouns = value; }
}
