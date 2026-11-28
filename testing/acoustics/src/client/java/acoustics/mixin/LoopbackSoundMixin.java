package acoustics.mixin;

import acoustics.LoopbackCapture;
import de.maxhenkel.voicechat.voice.client.SoundManager;
import de.maxhenkel.voicechat.voice.client.speaker.SpeakerException;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = SoundManager.class, remap = false)
public abstract class LoopbackSoundMixin {
    @Inject(method = "create(Ljava/lang/String;)Lde/maxhenkel/voicechat/voice/client/SoundManager;", at = @At("HEAD"), cancellable = true)
    private static void acoustics$create(String name, CallbackInfoReturnable<SoundManager> cir) throws SpeakerException {
        if (LoopbackCapture.enabled()) cir.setReturnValue(LoopbackCapture.createManager(name));
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void acoustics$close(CallbackInfo ci) {
        LoopbackCapture.beforeClose((SoundManager) (Object) this);
    }
}
