package io.github.chronicle.core.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import io.github.chronicle.core.server.Profiles;
import net.minecraft.client.gui.hud.PlayerListHud;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Replace only vanilla's account-name argument, before its team and spectator formatting. */
@Mixin(PlayerListHud.class)
public abstract class CharacterPlayerListNameMixin {
    @ModifyArg(method = "getPlayerName", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/scoreboard/Team;decorateName(Lnet/minecraft/scoreboard/AbstractTeam;Lnet/minecraft/text/Text;)Lnet/minecraft/text/MutableText;"), index = 1, require = 1, allow = 1)
    private Text chronicle$useCharacterName(Text fallback, @Local(argsOnly = true) PlayerListEntry entry) {
        return Profiles.clientDisplayName(entry.getProfile().getId(), fallback);
    }
}
