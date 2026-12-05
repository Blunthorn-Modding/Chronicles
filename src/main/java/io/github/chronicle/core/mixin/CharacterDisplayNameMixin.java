package io.github.chronicle.core.mixin;

import io.github.chronicle.core.server.Profiles;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(PlayerEntity.class)
public abstract class CharacterDisplayNameMixin {
    @ModifyArg(method = "getDisplayName", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/scoreboard/Team;decorateName(Lnet/minecraft/scoreboard/AbstractTeam;Lnet/minecraft/text/Text;)Lnet/minecraft/text/MutableText;"), index = 1)
    private Text chronicle$useCharacterName(Text fallback) {
        return Profiles.displayName((PlayerEntity) (Object) this, fallback);
    }
}
